/*
 * Copyright (c) 2026, AoceanP <https://github.com/AoceanP>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.immersiveworld;

import java.awt.Rectangle;
import java.awt.Shape;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

/**
 * WHAT: Knows which walls and objects stand between the camera and a spot, so effects behind them aren't drawn.
 * FUNCTION:
 * 1. collect() runs once a frame: for every wall and game object within OCCLUDER_RADIUS tiles of you, it keeps the
 *    shape the object covers on screen, its bounding box and how far it is from the camera.
 * 2. hides() says whether a spot in the world is covered: its screen point falls inside a kept shape whose object
 *    is nearer the camera, by more than DEPTH_MARGIN, than the spot.
 * WHY: The overlay paints on top of the finished scene, so without this, snow, dust and footprints show through
 * walls and buildings. Comparing how far each is from the camera keeps effects in front of a wall visible.
 * PRE: Client thread, while rendering.
 * POST: Remembers this frame's occluders.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class Occlusion
{
	/** How far out walls and objects are looked at, in tiles: a little past where ambience and scenery appear. */
	static final int OCCLUDER_RADIUS = 8;
	/** How much nearer the camera an object must be to hide a spot, in local units (half a tile). */
	static final double DEPTH_MARGIN = Ground.TILE_SIZE / 2.0;

	/**
	 * WHAT: One wall or object's screen shape and distance.
	 * FUNCTION: Holds the shape, its bounding box (a quick first check) and its distance from the camera.
	 * WHY: Shapes are worked out once a frame and tested against many effects.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	private static final class Occluder
	{
		final Shape shape;
		final Rectangle box;
		final double depth;

		/**
		 * WHAT: Makes an occluder.
		 * FUNCTION: Stores the shape, its bounds and the depth.
		 * WHY: Built by keep().
		 * PRE: shape isn't null.
		 * POST: Ready to test.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Occluder(Shape shape, double depth)
		{
			this.shape = shape;
			this.box = shape.getBounds();
			this.depth = depth;
		}
	}

	private final Client client;
	/** This frame's occluders. */
	private final List<Occluder> occluders = new ArrayList<>();
	/** The camera's position this frame, in local units. */
	private double cameraX;
	private double cameraY;

	/**
	 * WHAT: Makes the occlusion check.
	 * FUNCTION: Stores the client.
	 * WHY: Made by the overlay.
	 * PRE: client isn't null.
	 * POST: No occluders yet.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	Occlusion(Client client)
	{
		this.client = client;
	}

	/**
	 * WHAT: Gathers this frame's walls and objects around a spot.
	 * FUNCTION: Reads the camera position, then walks the tiles within OCCLUDER_RADIUS of (sceneX, sceneY) on the
	 * plane, keeping each wall's two shapes and each game object's shape (once, from its own tile) with its
	 * distance from the camera.
	 * WHY: Once a frame is enough; every effect is then tested against the same list.
	 * PRE: Client thread, while rendering; view isn't null.
	 * POST: The occluders are replaced.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void collect(WorldView view, int plane, int sceneX, int sceneY)
	{
		occluders.clear();
		cameraX = client.getCameraX();
		cameraY = client.getCameraY();
		Scene scene = view.getScene();
		Tile[][][] tiles = scene == null ? null : scene.getTiles();
		if (tiles == null || plane < 0 || plane >= tiles.length)
		{
			return;
		}
		Tile[][] level = tiles[plane];
		for (int x = sceneX - OCCLUDER_RADIUS; x <= sceneX + OCCLUDER_RADIUS; x++)
		{
			for (int y = sceneY - OCCLUDER_RADIUS; y <= sceneY + OCCLUDER_RADIUS; y++)
			{
				if (x >= 0 && y >= 0 && x < level.length && y < level[x].length && level[x][y] != null)
				{
					collectTile(level[x][y]);
				}
			}
		}
	}

	/**
	 * WHAT: Keeps one tile's wall and game objects.
	 * FUNCTION: Adds the wall's two shapes and each game object's shape, skipping people standing there, objects
	 * with no location, objects that don't start on this tile (so a big object is kept once) and shapes that are off
	 * screen.
	 * WHY: Walls and buildings are what effects show through.
	 * PRE: Client thread, while rendering; tile isn't null.
	 * POST: Occluders may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void collectTile(Tile tile)
	{
		WallObject wall = tile.getWallObject();
		if (wall != null)
		{
			LocalPoint at = wall.getLocalLocation();
			if (at != null)
			{
				double depth = depthOf(at);
				keep(wall.getConvexHull(), depth);
				keep(wall.getConvexHull2(), depth);
			}
		}
		GameObject[] objects = tile.getGameObjects();
		if (objects == null)
		{
			return;
		}
		for (GameObject object : objects)
		{
			if (object != null && object.getLocalLocation() != null && !(object.getRenderable() instanceof Actor)
				&& tile.getSceneLocation().equals(object.getSceneMinLocation()))
			{
				keep(object.getConvexHull(), depthOf(object.getLocalLocation()));
			}
		}
	}

	/**
	 * WHAT: Keeps one shape, if there is one.
	 * FUNCTION: Adds an Occluder unless the shape is null.
	 * WHY: Shapes are null for objects off screen or without a model.
	 * PRE: None.
	 * POST: An occluder may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void keep(Shape shape, double depth)
	{
		if (shape != null)
		{
			occluders.add(new Occluder(shape, depth));
		}
	}

	/**
	 * WHAT: How far a spot is from the camera, across the ground.
	 * FUNCTION: The flat distance from the camera to the spot.
	 * WHY: Walls stand upright, so the flat distance is enough to say which is in front.
	 * PRE: Called after collect() this frame; at isn't null.
	 * POST: Nothing changes.
	 * RETURN: the distance in local units
	 * THROWS: Nothing.
	 */
	private double depthOf(LocalPoint at)
	{
		return depthOf(at.getX(), at.getY());
	}

	/**
	 * WHAT: How far (x, y) is from the camera, across the ground.
	 * FUNCTION: Math.hypot of the offsets from the camera.
	 * WHY: Shared by objects and effects.
	 * PRE: Called after collect() this frame.
	 * POST: Nothing changes.
	 * RETURN: the distance in local units
	 * THROWS: Nothing.
	 */
	private double depthOf(double x, double y)
	{
		return Math.hypot(x - cameraX, y - cameraY);
	}

	/**
	 * WHAT: Whether an effect at (x, y), drawn at a screen point, is behind a wall or object.
	 * FUNCTION: Looks for an occluder whose box and shape hold the screen point and which is nearer the camera.
	 * WHY: Effects behind walls shouldn't show through them.
	 * PRE: Called after collect() this frame. (x, y) are local units; (screenX, screenY) is where it's drawn.
	 * POST: Nothing changes.
	 * RETURN: true when it's hidden
	 * THROWS: Nothing.
	 */
	boolean hides(double x, double y, double screenX, double screenY)
	{
		double depth = depthOf(x, y);
		for (Occluder occluder : occluders)
		{
			if (isBehind(depth, occluder.depth) && occluder.box.contains(screenX, screenY)
				&& occluder.shape.contains(screenX, screenY))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * WHAT: Whether something is behind an occluder.
	 * FUNCTION: It is when the occluder is nearer the camera by more than DEPTH_MARGIN.
	 * WHY: The margin keeps effects right beside a wall, on your side of it, from flickering out.
	 * PRE: Both are distances from the camera, in local units.
	 * POST: Nothing changes.
	 * RETURN: true when it's behind
	 * THROWS: Nothing.
	 */
	static boolean isBehind(double depth, double occluderDepth)
	{
		return occluderDepth < depth - DEPTH_MARGIN;
	}

	/**
	 * WHAT: Forgets this frame's occluders.
	 * FUNCTION: Clears the list.
	 * WHY: Nothing is hidden when there's nothing to draw against.
	 * PRE: Client thread.
	 * POST: No occluders.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void clear()
	{
		occluders.clear();
	}
}
