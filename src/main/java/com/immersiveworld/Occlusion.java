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
import net.runelite.api.Constants;
import net.runelite.api.GameObject;
import net.runelite.api.Perspective;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WallObject;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.VarbitID;

/**
 * WHAT: Knows which walls, objects and raised ground stand between the camera and a spot, so effects
 * behind them aren't drawn.
 * FUNCTION:
 * 1. collect() runs once a frame. Within a little past the scenery's reach of you, it keeps the shape on screen
 *    and the distance from the camera of:
 *    - every wall, game object and floor tile on the floors above yours while the game is drawing them, and
 *      every wall and game object on yours, so roofs and the tops of tall buildings count;
 *    - every tile of raised ground on your floor (cliffs, mounds, docks and other bridges);
 *    - every wall, object and deck tile on the boats nearby, your own included.
 * 2. hides() says whether a spot in the world is covered: its screen point falls inside a kept shape that is
 *    nearer the camera than the spot by more than its margin (DEPTH_MARGIN for walls and objects, GROUND_MARGIN
 *    for ground and decks).
 * WHY: The overlay paints on top of the finished scene, so without this, snow, dust and footprints show through
 * walls, roofs, cliffs and boats. Comparing how far each is from the camera keeps effects in front visible.
 * PRE: Client thread, while rendering.
 * POST: Remembers this frame's occluders.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class Occlusion
{
	/** The least far out walls, objects and ground are looked at, in tiles. */
	static final int OCCLUDER_RADIUS = 8;
	/** How many tiles past the scenery's reach they are looked at, so the furthest effects can still be hidden. */
	static final int OCCLUDER_SPARE = 1;
	/** How much nearer the camera a wall or object must be to hide a spot, in local units (half a tile). */
	static final double DEPTH_MARGIN = Ground.TILE_SIZE / 2.0;
	/**
	 * How much nearer the camera ground or a deck tile must be to hide a spot, in local units (a whole tile), so
	 * the tile a spot lies on never hides it.
	 */
	static final double GROUND_MARGIN = Ground.TILE_SIZE;
	/**
	 * How far a tile's highest corner must stand above the lowest corner around it to count as raised, in local
	 * units (half a tile), so gentle slopes are skipped.
	 */
	static final int GROUND_RISE = Ground.TILE_SIZE / 2;
	/** How many corners out, each way, raised() looks for lower ground. */
	private static final int GROUND_AROUND = 1;

	/**
	 * WHAT: One wall, object or tile's screen shape, distance and margin.
	 * FUNCTION: Holds the shape, its bounding box (a quick first check), its distance from the camera and how much
	 * nearer than a spot it must be to hide it.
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
		final double margin;

		/**
		 * WHAT: Makes an occluder.
		 * FUNCTION: Stores the shape, its bounds, the depth and the margin.
		 * WHY: Built by keep().
		 * PRE: shape isn't null.
		 * POST: Ready to test.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Occluder(Shape shape, double depth, double margin)
		{
			this.shape = shape;
			this.box = shape.getBounds();
			this.depth = depth;
			this.margin = margin;
		}
	}

	private final Client client;
	/** This frame's occluders. */
	private final List<Occluder> occluders = new ArrayList<>();
	/** The camera's position this frame, in local units. */
	private double cameraX;
	private double cameraY;
	/** The canvas this frame; a shape that misses it can't hide anything that is drawn. */
	private final Rectangle canvas = new Rectangle();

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
	 * WHAT: Gathers this frame's walls, objects, raised ground and boats around a spot.
	 * FUNCTION: Reads the camera position and canvas, works out the radius (reach, the scenery's reach in tiles,
	 * plus OCCLUDER_SPARE, and at least OCCLUDER_RADIUS) and the highest floor the game is drawing, then keeps
	 * the walls and objects on each floor from yours up to that one, the floor tiles above yours, the raised
	 * ground on yours, and the boats nearby.
	 * WHY: Once a frame is enough; every effect is then tested against the same list.
	 * PRE: Client thread, while rendering; view is the top-level view and isn't null.
	 * POST: The occluders are replaced.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void collect(WorldView view, int plane, int sceneX, int sceneY, int reach)
	{
		occluders.clear();
		cameraX = client.getCameraX();
		cameraY = client.getCameraY();
		canvas.setBounds(0, 0, client.getCanvasWidth(), client.getCanvasHeight());
		Scene scene = view.getScene();
		Tile[][][] tiles = scene == null ? null : scene.getTiles();
		if (tiles == null || plane < 0 || plane >= tiles.length)
		{
			return;
		}
		int radius = Math.max(OCCLUDER_RADIUS, reach + OCCLUDER_SPARE);
		int cameraTileX = (int) Math.floor(cameraX / Ground.TILE_SIZE);
		int cameraTileY = (int) Math.floor(cameraY / Ground.TILE_SIZE);
		boolean roofsHidden = client.getVarbitValue(VarbitID.OPTION_HIDE_ROOFTOPS) != 0
			|| scene.getRoofRemovalMode() != 0;
		int top = roofsHidden ? plane
			: topLevel(view.getTileSettings(), plane, tiles.length, sceneX, sceneY, cameraTileX, cameraTileY);
		for (int level = plane; level <= top; level++)
		{
			collectLevel(tiles[level], level, level > plane, sceneX, sceneY, radius);
		}
		collectGround(view, scene, plane, sceneX, sceneY, radius);
		collectBoats(view, sceneX, sceneY, radius);
	}

	/**
	 * WHAT: The highest floor the game is drawing while roofs are shown.
	 * FUNCTION: Your floor when you or the camera stand on a tile under a roof (the game hides the floors above
	 * then), otherwise the top floor. collect() skips this and uses your floor when the Hide roofs option or a
	 * roof removal plugin is on.
	 * WHY: Roofs and upper floors should hide effects only while they're on screen.
	 * PRE: plane is within levels; settings may be null.
	 * POST: Nothing changes.
	 * RETURN: the floor, from plane to levels - 1
	 * THROWS: Nothing.
	 */
	static int topLevel(byte[][][] settings, int plane, int levels, int x, int y, int cameraTileX, int cameraTileY)
	{
		if (underRoof(settings, plane, x, y) || underRoof(settings, plane, cameraTileX, cameraTileY))
		{
			return plane;
		}
		return levels - 1;
	}

	/**
	 * WHAT: Whether the game marks a tile as under a roof.
	 * FUNCTION: Checks Constants.TILE_FLAG_UNDER_ROOF in the tile's settings, if the tile is in the scene.
	 * WHY: Shared by topLevel() and Ambience, whose indoor dust stays on roofed tiles.
	 * PRE: None; settings may be null.
	 * POST: Nothing changes.
	 * RETURN: true when it's under a roof; false when it isn't or is outside the scene
	 * THROWS: Nothing.
	 */
	static boolean underRoof(byte[][][] settings, int plane, int x, int y)
	{
		return settings != null && plane >= 0 && plane < settings.length && x >= 0 && x < settings[plane].length
			&& y >= 0 && y < settings[plane][x].length && (settings[plane][x][y] & Constants.TILE_FLAG_UNDER_ROOF) != 0;
	}

	/**
	 * WHAT: Keeps the walls and objects on one floor within the radius, and its floor tiles when it's above yours.
	 * FUNCTION: Walks the tiles within radius of (sceneX, sceneY), passes each to collectTile(), and on a floor
	 * above yours also keeps each floored tile through keepTile().
	 * WHY: The same walk serves every floor drawn; flat roofs and upper floors are floor tiles, not objects.
	 * PRE: Client thread, while rendering; level isn't null.
	 * POST: Occluders may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void collectLevel(Tile[][] level, int floor, boolean above, int sceneX, int sceneY, int radius)
	{
		for (int x = Math.max(0, sceneX - radius); x <= sceneX + radius && x < level.length; x++)
		{
			for (int y = Math.max(0, sceneY - radius); y <= sceneY + radius && y < level[x].length; y++)
			{
				Tile tile = level[x][y];
				if (tile != null)
				{
					collectTile(tile, null);
					if (above && hasFloor(tile))
					{
						keepTile(tile, floor, null);
					}
				}
			}
		}
	}

	/**
	 * WHAT: Keeps one tile's wall and game objects.
	 * FUNCTION: Adds the wall's two shapes and each game object's shape, skipping people standing there, objects
	 * with no location and objects that don't start on this tile (so a big object is kept once); keep() drops
	 * shapes off the canvas. On a boat, distances are measured from where the boat puts them on the main map.
	 * WHY: Walls, buildings and boats are what effects show through.
	 * PRE: Client thread, while rendering; tile isn't null; boat is null for the main map.
	 * POST: Occluders may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void collectTile(Tile tile, WorldEntity boat)
	{
		WallObject wall = tile.getWallObject();
		if (wall != null && wall.getLocalLocation() != null)
		{
			double depth = depthOf(wall.getLocalLocation(), boat);
			keep(wall.getConvexHull(), depth, DEPTH_MARGIN);
			keep(wall.getConvexHull2(), depth, DEPTH_MARGIN);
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
				keep(object.getConvexHull(), depthOf(object.getLocalLocation(), boat), DEPTH_MARGIN);
			}
		}
	}

	/**
	 * WHAT: Keeps the raised ground on your floor within the radius.
	 * FUNCTION: Keeps each tile with a floor that is a bridge (docks and the like) or that raised() says stands
	 * above the ground around it.
	 * WHY: Cliffs, mounds and docks hide what's behind them; flat ground never can, so it's skipped to save work.
	 * PRE: Client thread, while rendering; plane is within the scene.
	 * POST: Occluders may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void collectGround(WorldView view, Scene scene, int plane, int sceneX, int sceneY, int radius)
	{
		int[][][] heights = scene.getTileHeights();
		byte[][][] settings = view.getTileSettings();
		Tile[][] level = scene.getTiles()[plane];
		if (heights == null || plane >= heights.length)
		{
			return;
		}
		for (int x = Math.max(0, sceneX - radius); x <= sceneX + radius && x < level.length; x++)
		{
			for (int y = Math.max(0, sceneY - radius); y <= sceneY + radius && y < level[x].length; y++)
			{
				Tile tile = level[x][y];
				if (tile != null && hasFloor(tile)
					&& ((plane == 0 && isBridge(settings, x, y)) || raised(heights[plane], x, y)))
				{
					keepTile(tile, plane, null);
				}
			}
		}
	}

	/**
	 * WHAT: Keeps the walls, objects and deck tiles of the boats near you.
	 * FUNCTION: For each boat on the main map that is showing and within the radius (widened by half the boat's
	 * size, so a long boat counts while its middle is out of reach), walks every tile of its own world view from
	 * its floor up, keeping walls and objects through collectTile() and floored tiles as decks.
	 * WHY: Each boat is its own little world, so the main map's tiles don't include it.
	 * PRE: Client thread, while rendering; view is the top-level view.
	 * POST: Occluders may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void collectBoats(WorldView view, int sceneX, int sceneY, int radius)
	{
		for (WorldEntity boat : view.worldEntities())
		{
			WorldView deck = boat == null || boat.isHiddenForOverlap() ? null : boat.getWorldView();
			LocalPoint at = deck == null ? null : boat.getLocalLocation();
			Scene scene = at == null ? null : deck.getScene();
			Tile[][][] tiles = scene == null ? null : scene.getTiles();
			int near = tiles == null ? 0 : radius + Math.max(deck.getSizeX(), deck.getSizeY()) / 2;
			if (tiles == null || Math.abs(at.getSceneX() - sceneX) > near || Math.abs(at.getSceneY() - sceneY) > near)
			{
				continue;
			}
			for (int level = Math.max(0, deck.getPlane()); level < tiles.length; level++)
			{
				collectDeck(tiles[level], level, boat);
			}
		}
	}

	/**
	 * WHAT: Keeps one floor of a boat.
	 * FUNCTION: Passes every tile to collectTile() and keeps each floored tile as a deck.
	 * WHY: Keeps collectBoats() short.
	 * PRE: Client thread, while rendering; boat isn't null.
	 * POST: Occluders may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void collectDeck(Tile[][] level, int plane, WorldEntity boat)
	{
		if (level == null)
		{
			return;
		}
		for (Tile[] column : level)
		{
			for (Tile tile : column)
			{
				if (tile != null)
				{
					collectTile(tile, boat);
					if (hasFloor(tile))
					{
						keepTile(tile, plane, boat);
					}
				}
			}
		}
	}

	/**
	 * WHAT: Whether a tile has a floor drawn on it.
	 * FUNCTION: It does when it has a flat paint or a shaped model.
	 * WHY: Holes and empty tiles hide nothing.
	 * PRE: tile isn't null.
	 * POST: Nothing changes.
	 * RETURN: true when it has a floor
	 * THROWS: Nothing.
	 */
	private static boolean hasFloor(Tile tile)
	{
		return tile.getSceneTilePaint() != null || tile.getSceneTileModel() != null;
	}

	/**
	 * WHAT: Whether the game marks a tile as a bridge.
	 * FUNCTION: Checks Constants.TILE_FLAG_BRIDGE on the floor above, as the game does.
	 * WHY: Docks and bridges are raised over water or ground, so they always count.
	 * PRE: None; settings may be null.
	 * POST: Nothing changes.
	 * RETURN: true when it's a bridge
	 * THROWS: Nothing.
	 */
	static boolean isBridge(byte[][][] settings, int x, int y)
	{
		return settings != null && settings.length > 1 && x >= 0 && x < settings[1].length && y >= 0
			&& y < settings[1][x].length && (settings[1][x][y] & Constants.TILE_FLAG_BRIDGE) != 0;
	}

	/**
	 * WHAT: Whether a tile stands above the ground around it.
	 * FUNCTION: Compares the tile's highest corner with the lowest corner up to GROUND_AROUND corners out; the game
	 * counts heights downwards, so a bigger number is lower.
	 * WHY: Only ground that rises can hide what's behind it.
	 * PRE: heights holds one floor's corner heights; may be any size.
	 * POST: Nothing changes.
	 * RETURN: true when it rises more than GROUND_RISE; false near the scene edge
	 * THROWS: Nothing.
	 */
	static boolean raised(int[][] heights, int x, int y)
	{
		int low = x - GROUND_AROUND;
		int high = x + 1 + GROUND_AROUND;
		if (low < 0 || y - GROUND_AROUND < 0 || high >= heights.length)
		{
			return false;
		}
		int top = Integer.MAX_VALUE;
		int bottom = Integer.MIN_VALUE;
		for (int cx = low; cx <= high; cx++)
		{
			if (y + 1 + GROUND_AROUND >= heights[cx].length)
			{
				return false;
			}
			for (int cy = y - GROUND_AROUND; cy <= y + 1 + GROUND_AROUND; cy++)
			{
				bottom = Math.max(bottom, heights[cx][cy]);
				if ((cx == x || cx == x + 1) && (cy == y || cy == y + 1))
				{
					top = Math.min(top, heights[cx][cy]);
				}
			}
		}
		return bottom - top > GROUND_RISE;
	}

	/**
	 * WHAT: Keeps one tile's floor as ground.
	 * FUNCTION: Projects the tile's outline at its own height and keeps it with GROUND_MARGIN.
	 * WHY: Shared by raised ground and boat decks.
	 * PRE: Client thread, while rendering; tile isn't null; boat is null for the main map.
	 * POST: An occluder may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void keepTile(Tile tile, int plane, WorldEntity boat)
	{
		LocalPoint at = tile.getLocalLocation();
		if (at != null)
		{
			keep(Perspective.getCanvasTileAreaPoly(client, at, 1, 1, plane, 0), depthOf(at, boat), GROUND_MARGIN);
		}
	}

	/**
	 * WHAT: Keeps one shape, if there is one.
	 * FUNCTION: Adds an Occluder unless the shape is null or misses the canvas.
	 * WHY: Shapes are null for things behind the camera or without a model, and a shape off the canvas can't
	 * cover anything drawn; dropping it keeps hides() quick.
	 * PRE: None.
	 * POST: An occluder may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void keep(Shape shape, double depth, double margin)
	{
		if (shape != null && shape.intersects(canvas))
		{
			occluders.add(new Occluder(shape, depth, margin));
		}
	}

	/**
	 * WHAT: How far a spot is from the camera, across the ground.
	 * FUNCTION: On a boat, moves the spot to where the boat puts it on the main map first, then takes the flat
	 * distance from the camera. A spot from another world view counts as endlessly far, so it hides nothing.
	 * WHY: Walls stand upright, so the flat distance is enough to say which is in front.
	 * PRE: Called after collect() this frame; at isn't null; boat is null for the main map, or has a world view.
	 * POST: Nothing changes.
	 * RETURN: the distance in local units
	 * THROWS: Nothing; transformToMainWorld() throws for a spot from another world view, so that's checked first.
	 */
	private double depthOf(LocalPoint at, WorldEntity boat)
	{
		if (boat == null)
		{
			return depthOf(at.getX(), at.getY());
		}
		if (at.getWorldView() != boat.getWorldView().getId())
		{
			return Double.MAX_VALUE;
		}
		LocalPoint main = boat.transformToMainWorld(at);
		return depthOf(main.getX(), main.getY());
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
	 * WHAT: Whether an effect at (x, y), drawn at a screen point, is behind a wall, object or raised ground.
	 * FUNCTION: Looks for an occluder whose box and shape hold the screen point and which is nearer the camera
	 * by more than its margin.
	 * WHY: Effects behind walls, roofs, cliffs and boats shouldn't show through them.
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
			if (isBehind(depth, occluder.depth, occluder.margin) && occluder.box.contains(screenX, screenY)
				&& occluder.shape.contains(screenX, screenY))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * WHAT: Whether something is behind a wall or object.
	 * FUNCTION: isBehind() with DEPTH_MARGIN.
	 * WHY: The margin keeps effects right beside a wall, on your side of it, from flickering out.
	 * PRE: Both are distances from the camera, in local units.
	 * POST: Nothing changes.
	 * RETURN: true when it's behind
	 * THROWS: Nothing.
	 */
	static boolean isBehind(double depth, double occluderDepth)
	{
		return isBehind(depth, occluderDepth, DEPTH_MARGIN);
	}

	/**
	 * WHAT: Whether something is behind an occluder, with a given margin.
	 * FUNCTION: It is when the occluder is nearer the camera by more than margin.
	 * WHY: Ground needs a wider margin than walls, so the tile under a spot never hides it.
	 * PRE: Both are distances from the camera, in local units; margin is 0 or more.
	 * POST: Nothing changes.
	 * RETURN: true when it's behind
	 * THROWS: Nothing.
	 */
	static boolean isBehind(double depth, double occluderDepth, double margin)
	{
		return occluderDepth < depth - margin;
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
