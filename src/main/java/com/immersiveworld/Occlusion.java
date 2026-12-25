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

import com.immersiveworld.hd.Seen;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.SceneTileModel;
import net.runelite.api.SceneTilePaint;
import net.runelite.api.Tile;
import net.runelite.api.WallObject;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.model.Jarvis;

/**
 * WHAT: Knows which walls, objects and raised ground stand between the camera and a spot, so effects
 * behind them aren't drawn.
 * FUNCTION:
 * 1. collect() runs once a frame. Within a little past the scenery's reach of you (or the rain's while it rains, up
 *    to MAX_OCCLUDER_RADIUS), it keeps the shape on screen
 *    and the distance from the camera of (past the scenery's reach, in FAR_SLICES slices, gathered in turn):
 *    - every wall, wall decoration, game object and floor tile on the floors above yours while the game is
 *      drawing them, and every wall, wall decoration and game object on yours, so roofs and the tops of
 *      tall buildings count;
 *    - every piece laid over a floor the game doesn't draw, such as the planks of a dock or a ship's deck;
 *    - everything standing under a dock or other bridge, such as the walls of a flooded cave;
 *    - every tile of raised ground on your floor (cliffs, mounds and bridges with a drawn floor);
 *    - every wall, object and deck tile on the boats nearby, your own included.
 *    On the main map each also keeps where its real shape comes from: the model of a wall, wall decoration or
 *    object, or the corner heights of a floor tile.
 * 2. hides() says whether a spot in the world is covered: its screen point falls inside a kept shape, and the
 *    real surface under that point is nearer the camera than the spot by more than MESH_MARGIN (LAID_MARGIN for
 *    pieces laid over a floor, which you walk on; GROUND_MARGIN for floor tiles, whose two triangles can sit a
 *    little off the game's smoothed ground height). Boats and huge models, which have no real shape here, use one
 *    distance for the whole thing and a margin instead (DEPTH_MARGIN for walls and objects, GROUND_MARGIN for
 *    decks and laid pieces).
 * 3. paint() outlines what was kept, for the Show occluders debug view.
 * WHY: The overlay paints on top of the finished scene, so without this, snow, dust and footprints show through
 * walls, roofs, cliffs and boats. One distance per object let effects leak past tree canopies, pillars, roofs and
 * walls on a tile's edge; the surface under each point is what the camera really sees.
 * PRE: Client thread, while rendering.
 * POST: Remembers this frame's occluders, and far ones from the last few frames.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class Occlusion
{
	/** How many frames it takes to go round everything far away once. */
	static final int FAR_SLICES = 8;
	/** The pass that gathers what's near you, which is done every frame; the others are the slices. */
	private static final int NEAR_PASS = -1;
	/** The least far out walls, objects and ground are looked at, in tiles. */
	static final int OCCLUDER_RADIUS = 8;
	/** How many tiles past the scenery's reach they are looked at, so the furthest effects can still be hidden. */
	static final int OCCLUDER_SPARE = 1;
	/**
	 * The most tiles each way walls and objects are gathered: the rain's furthest reach plus OCCLUDER_SPARE. Scenery
	 * past it (Particle range above about 320%) isn't hidden, which keeps the work each frame bounded.
	 */
	static final int MAX_OCCLUDER_RADIUS = Weather.MAX_RAIN_TILES + OCCLUDER_SPARE;
	/** Past the scenery's own reach only walls and objects at least this tall are kept, in local units. */
	static final int TALL_HEIGHT = 200;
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
	/** The south-west tile of a boat's deck, where walking its whole deck starts. */
	private static final int DECK_CORNER = 0;
	/** How many corners out, each way, raised() looks for lower ground. */
	private static final int GROUND_AROUND = 1;
	/**
	 * How much nearer the camera a model's surface must be than a spot to hide it, in local units (a quarter of a
	 * tile), so a spot lying on a surface isn't hidden by that surface.
	 */
	static final double MESH_MARGIN = Ground.TILE_SIZE / 4.0;
	/**
	 * How much nearer the camera a piece laid over a floor must be than a spot to hide it, in local units (half a
	 * tile): more than planks are thick, so footprints on a dock stay, and less than docks and decks stand above
	 * the water, so glints under them go.
	 */
	static final double LAID_MARGIN = Ground.TILE_SIZE / 2.0;
	/** The margin that nothing can beat, for a shape that may only hide things by its real surface. */
	private static final double NEVER_MARGIN = Double.POSITIVE_INFINITY;
	/**
	 * Models with more faces than this use the single distance instead, to keep each frame quick: testing one effect
	 * against a mesh costs about 10 nanoseconds a face.
	 */
	static final int MAX_MESH_FACES = 3000;
	/** The colour the game gives a face it doesn't draw. */
	static final int HIDDEN_FACE_COLOUR = -2;
	/** A face's transparency when it can't be seen at all. */
	private static final int INVISIBLE_FACE = 255;
	/** Keeps only the low eight bits of a byte, so it reads as 0 to 255. */
	private static final int BYTE_MASK = 0xFF;
	/** Where the game puts a vertex it can't project, such as one behind the camera. */
	static final int OFF_SCREEN = Integer.MIN_VALUE;
	/** How far outside a triangle a point may be and still count as inside it, so seams between faces don't leak. */
	private static final double EDGE_SLACK = 1e-6;
	/** The least distance a vertex is taken to be from the camera, so weighting by it never divides by zero. */
	private static final double NEAREST_VERTEX = 1;
	/** A floor tile as a model: its four corners across, in local units from its south-west corner. */
	private static final float[] TILE_ACROSS_X =
	{
		0, Ground.TILE_SIZE, 0, Ground.TILE_SIZE
	};
	/** A floor tile as a model: its four corners north, in local units from its south-west corner. */
	private static final float[] TILE_ACROSS_Y =
	{
		0, 0, Ground.TILE_SIZE, Ground.TILE_SIZE
	};
	/** A floor tile's two triangles: the first corner of each. */
	private static final int[] TILE_FIRST =
	{
		0, 1
	};
	/** A floor tile's two triangles: the second corner of each. */
	private static final int[] TILE_SECOND =
	{
		1, 3
	};
	/** A floor tile's two triangles: the third corner of each. */
	private static final int[] TILE_THIRD =
	{
		2, 2
	};
	/** How many corners a floor tile has. */
	private static final int TILE_CORNERS = 4;
	/** How opaque the Show occluders outlines are, out of 255. */
	private static final int OUTLINE_ALPHA = 160;
	/** How far up the alpha sits in a packed colour. */
	private static final int ALPHA_SHIFT = 24;
	/** Outline colour for occluders tested by their real shape in the Show occluders view. */
	private static final Color MESH_OUTLINE = new Color(0x4DD0E1 | OUTLINE_ALPHA << ALPHA_SHIFT, true);
	/** Outline colour for occluders tested by one distance (boats, huge models). */
	private static final Color FLAT_OUTLINE = new Color(0xFFB74D | OUTLINE_ALPHA << ALPHA_SHIFT, true);

	/**
	 * WHAT: Where to find one occluder's real shape: a model and how it's placed, or a floor tile's corner heights.
	 * FUNCTION: Holds the renderable (null for a tile), the tile's corner heights (null for a model), the spot,
	 * height and turn the game draws it at, and how much nearer than a spot its surface must be to hide it.
	 * WHY: Projecting every model each frame would double the work, so the shape is only built when an effect
	 * falls inside the occluder's outline.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	private static final class Source
	{
		final Renderable renderable;
		final float[] cornerHeights;
		final int x;
		final int y;
		final int z;
		final int orientation;
		final double margin;

		/**
		 * WHAT: Makes a source.
		 * FUNCTION: Stores what it's given.
		 * WHY: Built by keepModel(), keepLaid(), outlineOf() and keepTile().
		 * PRE: Exactly one of renderable and cornerHeights isn't null; cornerHeights holds TILE_CORNERS heights;
		 * margin is in local units.
		 * POST: Ready to build.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Source(Renderable renderable, float[] cornerHeights, int x, int y, int z, int orientation, double margin)
		{
			this.renderable = renderable;
			this.cornerHeights = cornerHeights;
			this.x = x;
			this.y = y;
			this.z = z;
			this.orientation = orientation;
			this.margin = margin;
		}
	}

	/**
	 * WHAT: One model's triangles this frame, on screen and in the world.
	 * FUNCTION: Holds each vertex's screen point and its offset from the camera, and each face's three corners and
	 * whether it's drawn. covers() says whether a drawn face over a screen point is nearer than a distance.
	 * WHY: Big things (tree canopies, pillars, roofs, cliffs) and walls on a tile's edge are near the camera in one
	 * part and far in another, so one distance for the whole thing let effects show through. The real surface
	 * under the point says closely what is in front.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	static final class Mesh
	{
		private final int[] screenX;
		private final int[] screenY;
		private final double[] offsetX;
		private final double[] offsetY;
		private final double[] offsetZ;
		private final double[] distance;
		private final int[] first;
		private final int[] second;
		private final int[] third;
		private final boolean[] drawn;
		private final int faces;

		/**
		 * WHAT: Makes a mesh.
		 * FUNCTION: Stores the arrays and works out each vertex's distance from the camera.
		 * WHY: Built by Occlusion.build(), and by tests with hand-made triangles.
		 * PRE: The vertex arrays are the same length; the face arrays and drawn hold at least faces entries; every
		 * corner index is a vertex; a screen point of OFF_SCREEN means the vertex isn't on screen.
		 * POST: Ready to test.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Mesh(int[] screenX, int[] screenY, double[] offsetX, double[] offsetY, double[] offsetZ, int[] first,
			int[] second, int[] third, boolean[] drawn, int faces)
		{
			this.screenX = screenX;
			this.screenY = screenY;
			this.offsetX = offsetX;
			this.offsetY = offsetY;
			this.offsetZ = offsetZ;
			this.first = first;
			this.second = second;
			this.third = third;
			this.drawn = drawn;
			this.faces = faces;
			distance = new double[offsetX.length];
			for (int i = 0; i < distance.length; i++)
			{
				distance[i] = Math.max(NEAREST_VERTEX, length(offsetX[i], offsetY[i], offsetZ[i]));
			}
		}

		/**
		 * WHAT: Whether a drawn face over a screen point is nearer the camera than a distance.
		 * FUNCTION: For each drawn face with all three corners on screen, works out the point's weights in the
		 * triangle; when it's inside, weights each corner by its weight over its distance (so the far corners of a
		 * big face count less, approximately as they do on screen), finds the surface point under the screen point
		 * and returns true as soon as one is nearer than limit.
		 * WHY: That surface point is what the camera sees there, so anything further away is behind it.
		 * PRE: limit is a distance in local units.
		 * POST: Nothing changes.
		 * RETURN: true when a face in front covers the point
		 * THROWS: Nothing.
		 */
		boolean covers(double pointX, double pointY, double limit)
		{
			for (int f = 0; f < faces; f++)
			{
				int a = first[f];
				int b = second[f];
				int c = third[f];
				if (!drawn[f] || screenX[a] == OFF_SCREEN || screenX[b] == OFF_SCREEN || screenX[c] == OFF_SCREEN)
				{
					continue;
				}
				double ax = screenX[a];
				double ay = screenY[a];
				double bx = screenX[b];
				double by = screenY[b];
				double cx = screenX[c];
				double cy = screenY[c];
				double det = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy);
				if (det == 0)
				{
					continue;
				}
				double wa = ((by - cy) * (pointX - cx) + (cx - bx) * (pointY - cy)) / det;
				double wb = ((cy - ay) * (pointX - cx) + (ax - cx) * (pointY - cy)) / det;
				double wc = 1 - wa - wb;
				if (wa < -EDGE_SLACK || wb < -EDGE_SLACK || wc < -EDGE_SLACK)
				{
					continue;
				}
				double ia = Math.max(0, wa) / distance[a];
				double ib = Math.max(0, wb) / distance[b];
				double ic = Math.max(0, wc) / distance[c];
				double sum = ia + ib + ic;
				double x = (ia * offsetX[a] + ib * offsetX[b] + ic * offsetX[c]) / sum;
				double y = (ia * offsetY[a] + ib * offsetY[b] + ic * offsetY[c]) / sum;
				double z = (ia * offsetZ[a] + ib * offsetZ[b] + ic * offsetZ[c]) / sum;
				if (length(x, y, z) < limit)
				{
					return true;
				}
			}
			return false;
		}
	}

	/**
	 * WHAT: One wall, object or tile's screen shape, distance and margin, and where to find its real shape.
	 * FUNCTION: Holds the shape, its bounding box (a quick first check), its distance from the camera, how much
	 * nearer than a spot it must be to hide it, and its source; the mesh is built from the source the first time
	 * it's needed this frame.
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
		final Source source;
		Mesh mesh;
		boolean built;

		/**
		 * WHAT: Makes an occluder.
		 * FUNCTION: Stores the shape, its bounds, the depth, the margin and the source.
		 * WHY: Built by keep().
		 * PRE: shape isn't null; source is null when only the depth should be used.
		 * POST: Ready to test.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Occluder(Shape shape, double depth, double margin, Source source)
		{
			this.shape = shape;
			this.box = shape.getBounds();
			this.depth = depth;
			this.margin = margin;
			this.source = source;
		}
	}

	/**
	 * One slice of what's far away, with the camera it was gathered with. It's checked with that camera until it's
	 * gathered again, as old places on screen let rain through walls while the camera turned.
	 */
	private final class Slice
	{
		final List<Occluder> occluders = new ArrayList<>();
		final GameEye eye = new GameEye(client, Occlusion.this);
		/** Whether the camera hasn't moved since. */
		boolean still;
	}

	private final Client client;
	/** This frame's occluders. */
	private final List<Occluder> occluders = new ArrayList<>();
	/** What's far away, by which slice of columns it stands in; one slice is gathered anew each frame. */
	private final List<Slice> far = new ArrayList<>();
	/** Where keep() puts things. */
	private List<Occluder> into = occluders;
	/** The slice gathered last. */
	private int slice;
	/** Your floor, the highest one drawn, the near reach and the corner of the map they were gathered with. */
	private List<Integer> farPlace = List.of();
	/** How far out they reached last frame. When that grows they're gathered again; when it shrinks they still do. */
	private int farReach;
	/** This frame's camera, and the one distances are taken from: an older one while a far slice is checked. */
	private final GameEye now;
	private GameEye camera;
	/** Where a spot and a model's corner show to that camera. */
	private final Seen seen = new Seen();
	private final Seen corner = new Seen();
	/** The canvas this frame; a shape that misses it can't hide anything that is drawn. */
	private final Rectangle canvas = new Rectangle();
	/** The view and floor this frame, for the ground height under an effect. */
	private WorldView view;
	private int plane;
	/**
	 * This frame's corner heights, [floor][x][y] by scene tile, for raised ground and floor tiles' real shape; null
	 * when there are none. They come from the view: the scene's own array is the extended one, 40 tiles bigger on
	 * every side.
	 */
	private int[][][] heights;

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
		now = new GameEye(client, this);
		camera = now;
	}

	/**
	 * WHAT: Gathers this frame's walls, objects, raised ground and boats around a spot.
	 * FUNCTION: Reads the camera position and canvas, works out the radius (reach, the scenery's or rain's reach in
	 * tiles, plus OCCLUDER_SPARE, at least OCCLUDER_RADIUS and at most MAX_OCCLUDER_RADIUS) and the highest floor
	 * the game is drawing, then keeps the walls and objects on each floor from yours up to that one, the floor tiles
	 * above yours, the raised ground on yours, and the boats nearby. Higher floors are walked too, for the tiles the
	 * game still draws there (see collectLevel()). Past near tiles, low walls and objects are left out, and only one
	 * of FAR_SLICES slices is gathered, unless others are outdated.
	 * WHY: Once a frame is enough; every effect is then tested against the same list. Rain covers about ten times the
	 * ground the scenery does, and gathering all of that every frame took longer than drawing the rain (World #8).
	 * PRE: Client thread, while rendering; view is the top-level view and isn't null.
	 * POST: The near occluders and at least one slice of the far ones are replaced.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void collect(WorldView view, int plane, int sceneX, int sceneY, int reach, int near)
	{
		occluders.clear();
		camera = now;
		now.aim(view, plane, sceneX * Ground.TILE_SIZE, sceneY * Ground.TILE_SIZE);
		canvas.setBounds(0, 0, client.getCanvasWidth(), client.getCanvasHeight());
		this.view = view;
		this.plane = plane;
		Scene scene = view.getScene();
		heights = view.getTileHeights();
		Tile[][][] tiles = scene == null ? null : scene.getTiles();
		if (tiles == null || plane < 0 || plane >= tiles.length)
		{
			far.clear();
			return;
		}
		int radius = Math.min(MAX_OCCLUDER_RADIUS, Math.max(OCCLUDER_RADIUS, reach + OCCLUDER_SPARE));
		int close = Math.min(radius, Math.max(OCCLUDER_RADIUS, near + OCCLUDER_SPARE));
		int cameraTileX = (int) Math.floor(now.cameraX / Ground.TILE_SIZE);
		int cameraTileY = (int) Math.floor(now.cameraY / Ground.TILE_SIZE);
		boolean roofsHidden = client.getVarbitValue(VarbitID.OPTION_HIDE_ROOFTOPS) != 0
			|| scene.getRoofRemovalMode() != 0;
		int top = roofsHidden ? plane
			: topLevel(view.getTileSettings(), plane, tiles.length, sceneX, sceneY, cameraTileX, cameraTileY);
		into = occluders;
		collectPass(tiles, scene, top, sceneX, sceneY, radius, close, NEAR_PASS);
		collectBoats(view, sceneX, sceneY, radius);
		collectFar(tiles, scene, top, sceneX, sceneY, radius, close);
	}

	/** Gathers the next slice of what's far away, and every one that's outdated: see farPlace and GameEye. */
	private void collectFar(Tile[][][] tiles, Scene scene, int top, int sceneX, int sceneY, int radius, int close)
	{
		if (radius <= close)
		{
			far.clear();
			return;
		}
		List<Integer> place = List.of(plane, top, close, view.getBaseX(), view.getBaseY());
		if (!place.equals(farPlace) || radius > farReach)
		{
			far.clear();
			farPlace = place;
		}
		farReach = radius;
		while (far.size() < FAR_SLICES)
		{
			far.add(new Slice());
		}
		slice = (slice + 1) % FAR_SLICES;
		// What's a little off screen counts too, as it may be on screen before its slice's next turn.
		int spareX = canvas.width / 2;
		int spareY = canvas.height / 2;
		canvas.grow(spareX, spareY);
		for (int i = 0; i < FAR_SLICES; i++)
		{
			Slice part = far.get(i);
			if (i == slice || part.eye.isOutdated(now))
			{
				into = part.occluders;
				into.clear();
				part.eye.aim(view, plane, sceneX * Ground.TILE_SIZE, sceneY * Ground.TILE_SIZE);
				collectPass(tiles, scene, top, sceneX, sceneY, radius, close, i);
			}
			part.still = part.eye.matches(now);
		}
		canvas.grow(-spareX, -spareY);
		into = occluders;
	}

	/** Gathers every floor's near things, or one slice of its far ones. */
	private void collectPass(Tile[][][] tiles, Scene scene, int top, int sceneX, int sceneY, int radius, int close,
		int part)
	{
		for (int level = plane; level < tiles.length; level++)
		{
			collectLevel(tiles[level], view.getTileSettings(), level, top, level > plane, sceneX, sceneY, radius,
				close, part);
		}
		collectGround(view, scene, plane, sceneX, sceneY, radius, close, part);
	}

	/** The first column of a pass from this one on. The near pass has every column, and a slice each FAR_SLICES-th. */
	private static int firstColumn(int from, int part)
	{
		return part == NEAR_PASS ? from : from + Math.floorMod(part - from, FAR_SLICES);
	}

	/** Whether a tile is as near as its pass asks. Those at close are in both, so none is missed when you step. */
	private static boolean inPass(int x, int y, int sceneX, int sceneY, int close, int part)
	{
		int away = Math.max(Math.abs(x - sceneX), Math.abs(y - sceneY));
		return part == NEAR_PASS ? away <= close : away >= close;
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
	 * FUNCTION: Walks its pass: the tiles within close of (sceneX, sceneY), or a slice's columns from there out to
	 * radius. Each tile the game is drawing (isDrawn()) goes to collectTile() and keepLaid(), with the tile under it
	 * when it's a bridge, and on a floor above yours each floored one is also kept through keepTile(). A slice's tiles
	 * go to collectTall() instead, and only their floors are kept as well.
	 * WHY: The same walk serves every floor drawn; flat roofs and upper floors are floor tiles, not objects. Under a
	 * bridge the game moves the deck down a floor and hangs the real ground, with its walls and objects, below it, so
	 * the walls of flooded caves and the hulls of moored ships are only found there.
	 * PRE: Client thread, while rendering; level isn't null; top is the highest floor the game is drawing; settings
	 * may be null; part is NEAR_PASS or a slice.
	 * POST: Occluders may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void collectLevel(Tile[][] level, byte[][][] settings, int floor, int top, boolean above, int sceneX,
		int sceneY, int radius, int close, int part)
	{
		int reach = part == NEAR_PASS ? close : radius;
		int fromX = Math.max(0, sceneX - reach);
		int fromY = Math.max(0, sceneY - reach);
		int step = part == NEAR_PASS ? 1 : FAR_SLICES;
		for (int x = firstColumn(fromX, part); x <= sceneX + reach && x < level.length; x += step)
		{
			for (int y = fromY; y <= sceneY + reach && y < level[x].length; y++)
			{
				Tile tile = level[x][y];
				if (tile != null && inPass(x, y, sceneX, sceneY, close, part)
					&& isDrawn(settings, floor, tile.getRenderLevel(), top, x, y))
				{
					if (part != NEAR_PASS)
					{
						collectTall(tile, fromX, fromY, sceneX, sceneY, close);
						if (above && hasFloor(tile))
						{
							keepTile(tile, floor, null);
						}
						continue;
					}
					collectTile(tile, null, false, fromX, fromY);
					keepLaid(tile, above || rises(settings, floor, x, y));
					Tile under = tile.getBridge();
					if (under != null)
					{
						collectTile(under, null, true, fromX, fromY);
						keepLaid(under, true);
					}
					if (above && hasFloor(tile))
					{
						keepTile(tile, floor, null);
					}
				}
			}
		}
	}

	/**
	 * WHAT: Keeps what's tall on a tile far from you.
	 * FUNCTION: As collectTile(), but only a wall or object isTall() counts, and decorations are skipped. An object
	 * that also covers a tile within close of you counts whatever its height.
	 * WHY: Far away only houses and trees hide enough rain to notice.
	 * PRE: Client thread, while rendering; tile isn't null; (fromX, fromY) is the walk's south-west tile, and
	 * (sceneX, sceneY) yours.
	 * POST: Occluders may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void collectTall(Tile tile, int fromX, int fromY, int sceneX, int sceneY, int close)
	{
		WallObject wall = tile.getWallObject();
		if (wall != null && wall.getLocalLocation() != null && isTall(wall.getRenderable1()))
		{
			keepModel(wall.getConvexHull(), depthOf(wall.getLocalLocation(), null), false, null, wall.getRenderable1(),
				wall.getX(), wall.getY(), wall.getZ(), 0);
		}
		if (wall != null && wall.getLocalLocation() != null && isTall(wall.getRenderable2()))
		{
			keepModel(wall.getConvexHull2(), depthOf(wall.getLocalLocation(), null), false, null,
				wall.getRenderable2(), wall.getX(), wall.getY(), wall.getZ(), 0);
		}
		GameObject[] objects = tile.getGameObjects();
		if (objects == null)
		{
			return;
		}
		Point here = tile.getSceneLocation();
		for (GameObject object : objects)
		{
			Point min = object == null ? null : object.getSceneMinLocation();
			if (min != null && object.getLocalLocation() != null && !(object.getRenderable() instanceof Actor)
				&& (isTall(object.getRenderable()) || isNear(min, object.getSceneMaxLocation(), sceneX, sceneY, close))
				&& firstTile(here.getX(), here.getY(), min.getX(), min.getY(), fromX, fromY))
			{
				keepModel(object.getConvexHull(), depthOf(object.getLocalLocation(), null), false, null,
					object.getRenderable(), object.getX(), object.getY(), object.getZ(), object.getModelOrientation());
			}
		}
	}

	/**
	 * WHAT: Whether any of an object's tiles is near you.
	 * FUNCTION: Finds its tile nearest to (sceneX, sceneY) and measures to that.
	 * WHY: A wide object is kept by its south-west tile, which can be far away while the rest is beside you.
	 * PRE: min isn't null; max may be, for an object of one tile.
	 * POST: Nothing changes.
	 * RETURN: true when one is within close tiles
	 * THROWS: Nothing.
	 */
	static boolean isNear(Point min, Point max, int sceneX, int sceneY, int close)
	{
		Point end = max == null ? min : max;
		int x = Math.max(min.getX(), Math.min(end.getX(), sceneX));
		int y = Math.max(min.getY(), Math.min(end.getY(), sceneY));
		return Math.max(Math.abs(x - sceneX), Math.abs(y - sceneY)) <= close;
	}

	/**
	 * WHAT: Whether a wall or object is tall enough to hide rain far away.
	 * FUNCTION: Compares the height it reports with TALL_HEIGHT.
	 * WHY: See collectTall().
	 * PRE: Client thread; model may be null.
	 * POST: Nothing changes.
	 * RETURN: true when it is
	 * THROWS: Nothing.
	 */
	private static boolean isTall(Renderable model)
	{
		return model != null && model.getModelHeight() >= TALL_HEIGHT;
	}

	/**
	 * WHAT: Keeps one tile's wall, wall decoration and game objects.
	 * FUNCTION: Adds the wall's two shapes, the decoration's two shapes and each game object's shape, skipping
	 * people standing there, objects with no location and objects that aren't firstTile() here (so a big object
	 * is kept once, even when its south-west corner is outside the walk); keep() drops shapes off the canvas. On
	 * the main map each keeps its model, placed as the game draws it (walls and decorations unturned, decorations
	 * moved by their offsets, objects turned by their model orientation). A wall under a bridge gets its shapes from
	 * outlineOf(). On a boat, distances are measured from where the boat puts them on the main map.
	 * WHY: Walls, banners, buildings, docks and boats are what effects show through. RuneLite works out a wall's
	 * hull at the height of the floor you'd stand on there. On a bridge that's the deck, which is too high for a
	 * wall under it.
	 * PRE: Client thread, while rendering; tile isn't null; boat is null for the main map; under is true for a tile
	 * hanging under a bridge; (fromX, fromY) is the walk's south-west tile.
	 * POST: Occluders may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void collectTile(Tile tile, WorldEntity boat, boolean under, int fromX, int fromY)
	{
		WallObject wall = tile.getWallObject();
		if (wall != null && wall.getLocalLocation() != null)
		{
			double depth = depthOf(wall.getLocalLocation(), boat);
			Shape front = under ? outlineOf(wall, wall.getRenderable1()) : wall.getConvexHull();
			Shape side = under ? outlineOf(wall, wall.getRenderable2()) : wall.getConvexHull2();
			keepModel(front, depth, under, boat, wall.getRenderable1(), wall.getX(), wall.getY(), wall.getZ(), 0);
			keepModel(side, depth, under, boat, wall.getRenderable2(), wall.getX(), wall.getY(), wall.getZ(), 0);
		}
		DecorativeObject decoration = tile.getDecorativeObject();
		if (decoration != null && decoration.getLocalLocation() != null)
		{
			double depth = depthOf(decoration.getLocalLocation(), boat);
			keepModel(decoration.getConvexHull(), depth, under, boat, decoration.getRenderable(),
				decoration.getX() + decoration.getXOffset(), decoration.getY() + decoration.getYOffset(),
				decoration.getZ(), 0);
			keepModel(decoration.getConvexHull2(), depth, under, boat, decoration.getRenderable2(),
				decoration.getX() + decoration.getXOffset2(), decoration.getY() + decoration.getYOffset2(),
				decoration.getZ(), 0);
		}
		GameObject[] objects = tile.getGameObjects();
		if (objects == null)
		{
			return;
		}
		Point here = tile.getSceneLocation();
		for (GameObject object : objects)
		{
			Point min = object == null ? null : object.getSceneMinLocation();
			if (min != null && object.getLocalLocation() != null && !(object.getRenderable() instanceof Actor)
				&& firstTile(here.getX(), here.getY(), min.getX(), min.getY(), fromX, fromY))
			{
				keepModel(object.getConvexHull(), depthOf(object.getLocalLocation(), boat), under, boat,
					object.getRenderable(), object.getX(), object.getY(), object.getZ(), object.getModelOrientation());
			}
		}
	}

	/**
	 * WHAT: Keeps one wall, decoration or object, with its model on the main map.
	 * FUNCTION: On the main map, keeps the shape with a Source for the renderable at (x, y), height z and turned by
	 * orientation; on a boat, or with no renderable, keeps the shape with the depth alone. Under a bridge the depth
	 * alone never hides anything.
	 * WHY: The boat's own world view moves its models, so their real shape can't be placed on the main map here. The
	 * depth doesn't know about height, so a huge model under a bridge would hide what's on the bridge.
	 * PRE: Client thread, while rendering; boat is null for the main map; under is true for a tile under a bridge.
	 * POST: An occluder may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void keepModel(Shape shape, double depth, boolean under, WorldEntity boat, Renderable renderable, int x,
		int y, int z, int orientation)
	{
		Source source = boat == null && renderable != null
			? new Source(renderable, null, x, y, z, orientation, MESH_MARGIN) : null;
		keep(shape, depth, under ? NEVER_MARGIN : DEPTH_MARGIN, source);
	}

	/**
	 * WHAT: Keeps the piece laid over a tile's floor, when the game doesn't draw the floor itself.
	 * FUNCTION: On a tile with a ground object and no drawn floor (hasFloor()), keeps the object's shape with a
	 * Source for its model and LAID_MARGIN, or with GROUND_MARGIN and its depth alone when the model is too big for a
	 * mesh. On flat ground, only a piece that stands taller than LAID_MARGIN is kept.
	 * WHY: Docks, ship decks and hull sides are ground objects over a floor that's never drawn, so without this
	 * glints on the water behind and under them show through. Over a drawn floor they're flowers and pebbles, which
	 * hide nothing worth the work. Neither do flat pieces on flat ground, and some places have thousands of them.
	 * PRE: Client thread, while rendering; tile isn't null and is on the main map; rises is true when the tile stands
	 * above what's around or under it.
	 * POST: An occluder may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void keepLaid(Tile tile, boolean rises)
	{
		GroundObject laid = tile.getGroundObject();
		if (laid == null || laid.getLocalLocation() == null || hasFloor(tile))
		{
			return;
		}
		Renderable renderable = laid.getRenderable();
		if (!rises && (renderable == null || renderable.getModelHeight() <= LAID_MARGIN))
		{
			return;
		}
		Source source = renderable == null ? null
			: new Source(renderable, null, laid.getX(), laid.getY(), laid.getZ(), 0, LAID_MARGIN);
		keep(laid.getConvexHull(), depthOf(laid.getLocalLocation(), null), GROUND_MARGIN, source);
	}

	/**
	 * WHAT: The outline on screen of one half of a wall, at the wall's own height.
	 * FUNCTION: Projects the model where the game draws it, as RuneLite does for other walls, and wraps a convex hull
	 * around the corners.
	 * WHY: See collectTile(): RuneLite's own hull is too high for a wall under a bridge.
	 * PRE: Client thread, while rendering, after collect() set the view; wall isn't null; renderable may be null.
	 * POST: Nothing changes.
	 * RETURN: the outline, or null with no model, a model too big or fewer than three corners before the camera
	 * THROWS: Nothing.
	 */
	private Shape outlineOf(WallObject wall, Renderable renderable)
	{
		Model model = modelOf(renderable);
		if (model == null)
		{
			return null;
		}
		int count = model.getVerticesCount();
		int[] screenX = new int[count];
		int[] screenY = new int[count];
		Perspective.modelToCanvas(client, view, count, wall.getX(), wall.getY(), wall.getZ(), 0, model.getVerticesX(),
			model.getVerticesZ(), model.getVerticesY(), screenX, screenY);
		return Jarvis.convexHull(screenX, screenY);
	}

	/**
	 * WHAT: The model something shows now, if a mesh can be made of it.
	 * FUNCTION: The renderable itself when it's a model, otherwise what it gives; none past MAX_MESH_FACES faces.
	 * WHY: Shared by build() and outlineOf().
	 * PRE: Client thread; renderable may be null.
	 * POST: Nothing changes.
	 * RETURN: the model, or null when there's none or it's too big
	 * THROWS: Nothing.
	 */
	private static Model modelOf(Renderable renderable)
	{
		Model model = renderable == null || renderable instanceof Model ? (Model) renderable : renderable.getModel();
		return model == null || model.getFaceCount() > MAX_MESH_FACES ? null : model;
	}

	/**
	 * WHAT: Whether a tile on a floor stands above what's around or under it.
	 * FUNCTION: It does when it's a bridge on the ground floor, or when raised() says so.
	 * WHY: Flat ground can't hide anything, so its tiles and the pieces laid on it are skipped to save work.
	 * PRE: collect() set heights, which may be null; settings may be null; (x, y) is a scene tile.
	 * POST: Nothing changes.
	 * RETURN: true when it rises
	 * THROWS: Nothing.
	 */
	private boolean rises(byte[][][] settings, int floor, int x, int y)
	{
		return heights != null && floor < heights.length
			&& ((floor == 0 && isBridge(settings, x, y)) || raised(heights[floor], x, y));
	}

	/**
	 * WHAT: Keeps the raised ground on your floor, near you or in one slice of what's far.
	 * FUNCTION: Keeps each tile with a floor that rises(): a bridge (docks and the like), or one that stands above the
	 * ground around it.
	 * WHY: Cliffs, mounds and docks hide what's behind them; flat ground never can, so it's skipped to save work.
	 * PRE: Client thread, while rendering; plane is within the scene.
	 * POST: Occluders may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void collectGround(WorldView view, Scene scene, int plane, int sceneX, int sceneY, int radius,
		int close, int part)
	{
		byte[][][] settings = view.getTileSettings();
		Tile[][] level = scene.getTiles()[plane];
		int reach = part == NEAR_PASS ? close : radius;
		int step = part == NEAR_PASS ? 1 : FAR_SLICES;
		for (int x = firstColumn(Math.max(0, sceneX - reach), part); x <= sceneX + reach && x < level.length; x += step)
		{
			for (int y = Math.max(0, sceneY - reach); y <= sceneY + reach && y < level[x].length; y++)
			{
				Tile tile = level[x][y];
				if (tile != null && inPass(x, y, sceneX, sceneY, close, part) && hasFloor(tile)
					&& rises(settings, plane, x, y))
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
					// A boat's whole deck is walked, so its walk starts at the deck's corner.
					collectTile(tile, boat, false, DECK_CORNER, DECK_CORNER);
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
	 * FUNCTION: It does when its flat paint is drawn (paintDrawn()), or its shaped model has a drawn face
	 * (modelDrawn()).
	 * WHY: Holes, empty tiles and tiles the game leaves undrawn (the black void at a cave's edge, which gave the
	 * Chasm of Fire its invisible walls) hide nothing.
	 * PRE: tile isn't null.
	 * POST: Nothing changes.
	 * RETURN: true when it has a floor
	 * THROWS: Nothing.
	 */
	private static boolean hasFloor(Tile tile)
	{
		SceneTilePaint paint = tile.getSceneTilePaint();
		SceneTileModel model = tile.getSceneTileModel();
		return (paint != null && paintDrawn(paint.getNeColor()))
			|| (model != null && modelDrawn(model.getTriangleColorA()));
	}

	/**
	 * WHAT: Whether a flat floor tile is drawn, from its north-east corner colour.
	 * FUNCTION: It isn't when that colour is Surface.HIDDEN_COLOUR, the game's mark for "don't draw".
	 * WHY: The game skips such tiles entirely, so they can't hide anything.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when it's drawn
	 * THROWS: Nothing.
	 */
	static boolean paintDrawn(int northEastColour)
	{
		return northEastColour != Surface.HIDDEN_COLOUR;
	}

	/**
	 * WHAT: Whether a shaped floor tile has any face drawn, from each face's first colour.
	 * FUNCTION: True when any colour isn't Surface.HIDDEN_COLOUR; a missing list counts as drawn.
	 * WHY: A shaped tile whose faces are all hidden is a hole, like an undrawn flat tile.
	 * PRE: None; colours may be null.
	 * POST: Nothing changes.
	 * RETURN: true when at least one face is drawn
	 * THROWS: Nothing.
	 */
	static boolean modelDrawn(int[] colours)
	{
		if (colours == null)
		{
			return true;
		}
		for (int colour : colours)
		{
			if (colour != Surface.HIDDEN_COLOUR)
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * WHAT: Whether the game draws a tile on a given floor.
	 * FUNCTION: It does when the floor is at or below top, or when the game flags the tile visible from below
	 * (Constants.TILE_FLAG_VIS_BELOW in the settings of the floor its heights come from, renderLevel). The game
	 * draws such tiles of upper floors even under a roof, such as the Grand Exchange's arches.
	 * WHY: Under a roof, floors above yours were skipped whole, so the parts still on screen let effects through.
	 * PRE: None; settings may be null; (x, y) is a scene tile.
	 * POST: Nothing changes.
	 * RETURN: true when it's drawn
	 * THROWS: Nothing.
	 */
	static boolean isDrawn(byte[][][] settings, int floor, int renderLevel, int top, int x, int y)
	{
		return floor <= top || (settings != null && renderLevel >= 0 && renderLevel < settings.length && x >= 0
			&& x < settings[renderLevel].length && y >= 0 && y < settings[renderLevel][x].length
			&& (settings[renderLevel][x][y] & Constants.TILE_FLAG_VIS_BELOW) != 0);
	}

	/**
	 * WHAT: Whether a tile is the one a big object is kept from.
	 * FUNCTION: The object's south-west tile, moved inside the walk when it lies west or south of (fromX, fromY).
	 * WHY: Each object is kept once. Keeping it only from its own south-west tile dropped big objects whose corner
	 * was outside the walk though they stood right beside you: the Grand Exchange, longships, long cave walls.
	 * PRE: All values are scene tiles.
	 * POST: Nothing changes.
	 * RETURN: true when (x, y) is that tile
	 * THROWS: Nothing.
	 */
	static boolean firstTile(int x, int y, int minX, int minY, int fromX, int fromY)
	{
		return x == Math.max(minX, fromX) && y == Math.max(minY, fromY);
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
	 * FUNCTION: Projects the tile's outline at its own height and keeps it with GROUND_MARGIN; on the main map it
	 * also keeps the tile's four corner heights, so its real slope is tested.
	 * WHY: Shared by upper floors, raised ground and boat decks.
	 * PRE: Client thread, while rendering; tile isn't null; boat is null for the main map.
	 * POST: An occluder may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void keepTile(Tile tile, int floor, WorldEntity boat)
	{
		LocalPoint at = tile.getLocalLocation();
		if (at == null)
		{
			return;
		}
		int x = tile.getSceneLocation().getX();
		int y = tile.getSceneLocation().getY();
		float[] corners = boat == null ? tileCorners(heights, view.getTileSettings(), floor, x, y) : null;
		Source source = corners == null ? null
			: new Source(null, corners, x * Ground.TILE_SIZE, y * Ground.TILE_SIZE, 0, 0, GROUND_MARGIN);
		keep(Perspective.getCanvasTileAreaPoly(client, at, 1, 1, floor, 0), depthOf(at, boat), GROUND_MARGIN,
			source);
	}

	/**
	 * WHAT: A floor tile's four corner heights, as the game draws its surface.
	 * FUNCTION: Reads the corners from the floor above when the tile is in a bridge column (as the game draws a
	 * bridge's deck), otherwise from floor itself, in the order south-west, south-east, north-west, north-east.
	 * WHY: The mesh must sit where the tile is on screen, decks included.
	 * PRE: None; heights and settings may be null; (x, y) is a scene tile.
	 * POST: Nothing changes.
	 * RETURN: the four heights, or null when there are no heights or the tile's corners are outside them
	 * THROWS: Nothing.
	 */
	static float[] tileCorners(int[][][] heights, byte[][][] settings, int floor, int x, int y)
	{
		int surface = floor < Constants.MAX_Z - 1 && isBridge(settings, x, y) ? floor + 1 : floor;
		if (heights == null || x < 0 || y < 0 || surface >= heights.length || x + 1 >= heights[surface].length
			|| y + 1 >= heights[surface][x + 1].length)
		{
			return null;
		}
		int[][] level = heights[surface];
		return new float[]
		{
			level[x][y], level[x + 1][y], level[x][y + 1], level[x + 1][y + 1]
		};
	}

	/**
	 * WHAT: Keeps one shape, if there is one.
	 * FUNCTION: Adds an Occluder unless the shape is null or its bounds miss the canvas.
	 * WHY: Shapes are null for things behind the camera or without a model, and a shape off the canvas can't
	 * cover anything drawn; dropping it keeps hides() quick. The bounds are tested, not the shape: object hulls
	 * are RuneLite SimplePolygons, whose intersects() only sees shapes crossing the rectangle's edges (and a line
	 * at x equal to its height), so it dropped nearly every object fully on screen.
	 * PRE: source is null when only the depth should be used.
	 * POST: An occluder may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void keep(Shape shape, double depth, double margin, Source source)
	{
		if (onCanvas(shape, canvas))
		{
			into.add(new Occluder(shape, depth, margin, source));
		}
	}

	/**
	 * WHAT: Whether a shape can be seen on the canvas.
	 * FUNCTION: True when the shape isn't null and its bounding box meets the screen area.
	 * WHY: Split from keep() so tests can check it with a RuneLite SimplePolygon.
	 * PRE: area isn't null.
	 * POST: Nothing changes.
	 * RETURN: true when it's on the canvas
	 * THROWS: NullPointerException if area is null.
	 */
	static boolean onCanvas(Shape shape, Rectangle area)
	{
		Checks.notNull(area, "area");
		return shape != null && shape.getBounds().intersects(area);
	}

	/**
	 * WHAT: An occluder's mesh, built the first time it's asked for this frame.
	 * FUNCTION: Builds it from the source once, remembering a failure as null.
	 * WHY: Most occluders never have an effect inside their outline, so most are never built.
	 * PRE: Client thread, while rendering, after collect() this frame.
	 * POST: The occluder remembers its mesh.
	 * RETURN: the mesh, or null when only the depth can be used
	 * THROWS: Nothing.
	 */
	private Mesh meshOf(Occluder occluder)
	{
		if (!occluder.built)
		{
			occluder.built = true;
			occluder.mesh = occluder.source == null ? null : build(occluder.source);
		}
		return occluder.mesh;
	}

	/**
	 * WHAT: Builds a mesh from a model or a floor tile.
	 * FUNCTION:
	 * 1. Takes the model's vertices and faces (its Y is height, so it's passed as the third axis), or the tile's
	 *    four corners and two triangles. A model with more than MAX_MESH_FACES faces gives up.
	 * 2. Projects the vertices with Perspective.modelToCanvas(), as the game draws them. An older slice's are placed
	 *    with the camera it was gathered with.
	 * 3. Turns and moves each vertex the same way and keeps its offset from the camera.
	 * 4. Marks each face drawn unless the game hides it or it's fully see-through.
	 * WHY: The same steps the game uses keep the mesh exactly on top of what's on screen.
	 * PRE: Client thread, while rendering, after collect() this frame, which set the view.
	 * POST: Nothing changes.
	 * RETURN: the mesh, or null when there's no view, no model or the model is too big
	 * THROWS: Nothing.
	 */
	private Mesh build(Source source)
	{
		float[] acrossX;
		float[] acrossY;
		float[] up;
		int count;
		int faces;
		int[] first;
		int[] second;
		int[] third;
		int[] colours = null;
		byte[] transparency = null;
		if (view == null)
		{
			return null;
		}
		if (source.renderable == null)
		{
			acrossX = TILE_ACROSS_X;
			acrossY = TILE_ACROSS_Y;
			up = source.cornerHeights;
			count = TILE_CORNERS;
			faces = TILE_FIRST.length;
			first = TILE_FIRST;
			second = TILE_SECOND;
			third = TILE_THIRD;
		}
		else
		{
			Model model = modelOf(source.renderable);
			if (model == null)
			{
				return null;
			}
			acrossX = model.getVerticesX();
			acrossY = model.getVerticesZ();
			up = model.getVerticesY();
			count = model.getVerticesCount();
			faces = model.getFaceCount();
			first = model.getFaceIndices1();
			second = model.getFaceIndices2();
			third = model.getFaceIndices3();
			colours = model.getFaceColors3();
			transparency = model.getFaceTransparencies();
		}
		int[] screenX = new int[count];
		int[] screenY = new int[count];
		if (camera == now)
		{
			Perspective.modelToCanvas(client, view, count, source.x, source.y, source.z, source.orientation, acrossX,
				acrossY, up, screenX, screenY);
		}
		double sin = Perspective.SINEF[source.orientation];
		double cos = Perspective.COSINEF[source.orientation];
		double[] offsetX = new double[count];
		double[] offsetY = new double[count];
		double[] offsetZ = new double[count];
		for (int i = 0; i < count; i++)
		{
			offsetX[i] = acrossX[i] * cos + acrossY[i] * sin + source.x - camera.cameraX;
			offsetY[i] = acrossY[i] * cos - acrossX[i] * sin + source.y - camera.cameraY;
			offsetZ[i] = up[i] + source.z - camera.cameraZ;
			if (camera != now)
			{
				boolean shows = camera.place(offsetX[i], offsetY[i], offsetZ[i], corner);
				screenX[i] = shows ? (int) corner.getX() : OFF_SCREEN;
				screenY[i] = shows ? (int) corner.getY() : OFF_SCREEN;
			}
		}
		boolean[] drawn = new boolean[faces];
		for (int f = 0; f < faces; f++)
		{
			drawn[f] = (colours == null || colours[f] != HIDDEN_FACE_COLOUR)
				&& (transparency == null || (transparency[f] & BYTE_MASK) != INVISIBLE_FACE);
		}
		return new Mesh(screenX, screenY, offsetX, offsetY, offsetZ, first, second, third, drawn, faces);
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
		return Math.hypot(x - camera.cameraX, y - camera.cameraY);
	}

	/**
	 * WHAT: Whether an effect on the ground at (x, y), drawn at a screen point, is behind something.
	 * FUNCTION: hides() with no height.
	 * WHY: Marks, splashes and ground glows lie on the ground.
	 * PRE: Called after collect() this frame. (x, y) are local units; (screenX, screenY) is where it's drawn.
	 * POST: Nothing changes.
	 * RETURN: true when it's hidden
	 * THROWS: Nothing.
	 */
	boolean hides(double x, double y, double screenX, double screenY)
	{
		return hides(x, y, 0, screenX, screenY);
	}

	/**
	 * WHAT: Whether an effect at (x, y), z above the ground and drawn at a screen point, is behind a wall, object,
	 * roof, raised ground or boat.
	 * FUNCTION: For each occluder whose box and shape hold the screen point: when it has a mesh, it hides the
	 * effect if a drawn face over the point is nearer the camera than the effect by more than its source's margin;
	 * without one, if the occluder is nearer by more than its own margin. A slice gathered before the camera moved is
	 * asked where the effect was on screen then.
	 * WHY: Effects behind walls, roofs, cliffs and boats shouldn't show through them, and effects in front of big
	 * things (beside a pillar, under a canopy's edge) shouldn't vanish.
	 * PRE: Called after collect() this frame. (x, y) are local units, z is local units above the ground;
	 * (screenX, screenY) is where it's drawn.
	 * POST: Occluders under the point may build their meshes.
	 * RETURN: true when it's hidden
	 * THROWS: Nothing.
	 */
	boolean hides(double x, double y, double z, double screenX, double screenY)
	{
		if (hides(occluders, x, y, z, screenX, screenY))
		{
			return true;
		}
		for (Slice slice : far)
		{
			camera = slice.still ? now : slice.eye;
			boolean shows = slice.still || camera.see(x, y, z, seen);
			boolean hidden = shows && hides(slice.occluders, x, y, z, slice.still ? screenX : seen.getX(),
				slice.still ? screenY : seen.getY());
			camera = now;
			if (hidden)
			{
				return true;
			}
		}
		return false;
	}

	/** Whether any of these hides a spot, seen from camera. How far off it is is only worked out when it's needed. */
	private boolean hides(List<Occluder> occluders, double x, double y, double z, double screenX, double screenY)
	{
		double flat = depthOf(x, y);
		double away = -1;
		for (Occluder occluder : occluders)
		{
			if (!occluder.box.contains(screenX, screenY) || !occluder.shape.contains(screenX, screenY))
			{
				continue;
			}
			Mesh mesh = meshOf(occluder);
			if (mesh == null)
			{
				if (isBehind(flat, occluder.depth, occluder.margin))
				{
					return true;
				}
				continue;
			}
			if (away < 0)
			{
				away = distanceOf(x, y, z);
			}
			if (mesh.covers(screenX, screenY, away - occluder.source.margin))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * WHAT: How far a spot is from the camera, through the air.
	 * FUNCTION: Takes the ground height under (x, y) on this frame's floor, raises it by z, and measures from the
	 * camera in all three directions.
	 * WHY: Meshes are compared by their true distance, so an effect's height counts too.
	 * PRE: Called after collect() this frame; (x, y) and z are local units.
	 * POST: Nothing changes.
	 * RETURN: the distance in local units
	 * THROWS: Nothing.
	 */
	private double distanceOf(double x, double y, double z)
	{
		double ground = view == null ? 0
			: Perspective.getTileHeight(client, new LocalPoint((int) x, (int) y, view), plane);
		return length(x - camera.cameraX, y - camera.cameraY, ground - z - camera.cameraZ);
	}

	/**
	 * WHAT: The length of a 3D offset.
	 * FUNCTION: The square root of the sum of the squares.
	 * WHY: Shared by meshes and spots.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the length
	 * THROWS: Nothing.
	 */
	static double length(double x, double y, double z)
	{
		return Math.sqrt(x * x + y * y + z * z);
	}

	/**
	 * WHAT: Outlines this frame's occluders, for the Show occluders debug view.
	 * FUNCTION: Draws each shape: MESH_OUTLINE when it's tested by its real shape, FLAT_OUTLINE when by one distance.
	 * WHY: Lets a player (or a bug report) see which things can hide effects and how they're tested.
	 * PRE: Client thread, while rendering, after collect() this frame.
	 * POST: The outlines are drawn; every occluder's mesh is built; the far slices are emptied; g's colour is changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void paint(Graphics2D g)
	{
		List<Occluder> all = new ArrayList<>(occluders);
		far.forEach(part -> all.addAll(part.occluders));
		// Outlines are drawn as they are now, so everything far away is gathered again next frame.
		far.clear();
		for (Occluder occluder : all)
		{
			g.setColor(meshOf(occluder) == null ? FLAT_OUTLINE : MESH_OUTLINE);
			g.draw(occluder.shape);
		}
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
	 * WHAT: Forgets every occluder.
	 * FUNCTION: Clears this frame's and what's far away.
	 * WHY: Nothing is hidden when there's nothing to draw against.
	 * PRE: Client thread.
	 * POST: No occluders.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void clear()
	{
		far.clear();
		occluders.clear();
		heights = null;
	}
}
