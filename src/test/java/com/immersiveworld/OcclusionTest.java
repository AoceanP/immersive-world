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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import java.awt.Rectangle;
import java.lang.reflect.Proxy;
import net.runelite.api.Constants;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import net.runelite.api.geometry.SimplePolygon;
import org.junit.Test;

/**
 * WHAT: Tests the pure checks behind the 1.4.1, 1.6.1, 1.8.1 and 1.9.1 fixes: roofs, raised ground, docks, torch
 * heights, real model surfaces, hulls fully on screen, undrawn tiles and big objects.
 * FUNCTION: Checks which floors count as drawn, which ground counts as raised, which tiles are bridges, how near
 * ground must be to hide a spot, how tall an animated torch is, when a model's triangle covers a point, which
 * tiles the game leaves undrawn and which tile a big object is kept from.
 * WHY: Effects shouldn't show through roofs, cliffs, docks, canopies or walls, effects in front of them shouldn't
 * vanish, and torch smoke should rise from the flame.
 * PRE: None; no client is needed.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class OcclusionTest
{
	/** How many floors the game has. */
	private static final int FLOOR_COUNT = Constants.MAX_Z;
	/** How many tiles across the test scenes are; their corner grids are one bigger. */
	private static final int SCENE_TILES = 8;
	/** A tile in the middle of the test scene, and one beside it. */
	private static final int MIDDLE_TILE = 4;
	private static final int BESIDE_TILE = 5;
	/** A floor colour the game draws (any packed colour but Surface.HIDDEN_COLOUR). */
	private static final int DRAWN_COLOUR = 1000;
	/** How high the mound in the raised-ground test stands, in local units (a whole tile). */
	private static final int MOUND_HEIGHT = Ground.TILE_SIZE;
	/** How high the gentle bump in the raised-ground test stands, in local units (a quarter tile). */
	private static final int BUMP_HEIGHT = Ground.TILE_SIZE / 4;
	/** A spot's distance from the camera in the tests, in local units (ten tiles). */
	private static final double SPOT_DEPTH = 10 * Ground.TILE_SIZE;
	/** A distance walls hide a spot at but ground doesn't, in local units (three quarters of a tile). */
	private static final double WALL_ONLY_DISTANCE = Ground.TILE_SIZE * 0.75;
	/** A distance ground hides a spot at, in local units (a tile and a half). */
	private static final double GROUND_DISTANCE = Ground.TILE_SIZE * 1.5;
	/** How tall the test torch's shape is, in local units. */
	private static final int TORCH_HEIGHT = 240;
	/** How many of the test shape's vertices it reports when only some count. */
	private static final int SOME_VERTICES = 2;
	/** A test triangle's size on screen and across the world, in pixels and local units. */
	private static final int TRIANGLE_SIZE = 100;
	/** How far a test triangle's first corner is from the camera, in local units. */
	private static final double SURFACE_DISTANCE = 1000;
	/** A screen point inside the test triangle. */
	private static final double INSIDE_POINT = 10;
	/** A screen point outside the test triangle. */
	private static final double OUTSIDE_POINT = 80;
	/** How far past or short of a corner's distance the corner test's limits are, in local units. */
	private static final double LIMIT_STEP = 1;
	/** A limit past the test triangle's surface, so a point it covers counts as hidden. */
	private static final double BEHIND_LIMIT = SURFACE_DISTANCE * 2;
	/** A limit short of the test triangle's surface, so a point it covers doesn't count as hidden. */
	private static final double IN_FRONT_LIMIT = SURFACE_DISTANCE / 2;
	/** A screen x inside the test triangle when its off-screen corner is read as a real coordinate. */
	private static final double SENTINEL_POINT_X = Occlusion.OFF_SCREEN / 2.0 + TRIANGLE_SIZE / 4.0;
	/** A screen y inside that same sliver. */
	private static final double SENTINEL_POINT_Y = TRIANGLE_SIZE / 2.0;
	/** How far the far corner of the perspective test is from the camera, in local units. */
	private static final double FAR_CORNER = 9000;
	/** The distance halfway along the perspective test's edge: the harmonic mean of its two ends, not their average. */
	private static final double EDGE_DISTANCE = 1800;
	/** Halfway along the test triangle's top edge on screen. */
	private static final double EDGE_MIDDLE = TRIANGLE_SIZE / 2.0;
	/** A ground corner height in the bridge test, in local units. */
	private static final int GROUND_CORNER = -10;
	/** A deck corner height in the bridge test, in local units. */
	private static final int DECK_CORNER = -200;
	/** The bridge test's arrays are this many corners across. */
	private static final int BRIDGE_GRID = 3;
	/** The test canvas's size, in pixels; wider than tall, as in resizable mode. */
	private static final int CANVAS_WIDTH = 1646;
	private static final int CANVAS_HEIGHT = 1009;
	/** A small test hull's corners, well inside the canvas and clear of x = CANVAS_HEIGHT. */
	private static final int HULL_LEFT = 300;
	private static final int HULL_RIGHT = 400;
	private static final int HULL_TOP = 300;
	/** How many corners the test hulls have. */
	private static final int HULL_CORNERS = 4;
	/** How far right of the canvas the off-canvas hull starts, in pixels. */
	private static final int OFF_CANVAS = 50;

	/**
	 * WHAT: Upper floors count unless you or the camera are under a roof.
	 * FUNCTION: Checks open ground, a roofed tile under you, a roofed tile under the camera, a camera off the
	 * scene and missing settings.
	 * WHY: Roofs should hide effects while the game draws them, and not once it hides them.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void upperFloorsCountUnlessUnderARoof()
	{
		byte[][][] settings = new byte[FLOOR_COUNT][SCENE_TILES][SCENE_TILES];
		int top = FLOOR_COUNT - 1;
		assertEquals(top, Occlusion.topLevel(settings, 0, FLOOR_COUNT, MIDDLE_TILE, MIDDLE_TILE, BESIDE_TILE,
			BESIDE_TILE));
		settings[0][MIDDLE_TILE][MIDDLE_TILE] = Constants.TILE_FLAG_UNDER_ROOF;
		assertEquals(0, Occlusion.topLevel(settings, 0, FLOOR_COUNT, MIDDLE_TILE, MIDDLE_TILE, BESIDE_TILE,
			BESIDE_TILE));
		assertEquals(0, Occlusion.topLevel(settings, 0, FLOOR_COUNT, BESIDE_TILE, BESIDE_TILE, MIDDLE_TILE,
			MIDDLE_TILE));
		assertEquals(top, Occlusion.topLevel(settings, 0, FLOOR_COUNT, BESIDE_TILE, BESIDE_TILE, -1, -1));
		assertEquals(top, Occlusion.topLevel(null, 0, FLOOR_COUNT, MIDDLE_TILE, MIDDLE_TILE, BESIDE_TILE,
			BESIDE_TILE));
	}

	/**
	 * WHAT: Tiles the game doesn't draw hide nothing, and upper-floor tiles drawn with a lower floor still count.
	 * FUNCTION: Checks paintDrawn() and modelDrawn() with hidden and drawn colours, then isDrawn() for floors at,
	 * above and below top, with and without the visible-from-below flag, and off the scene.
	 * WHY: Undrawn cave-edge tiles made invisible walls in the Chasm of Fire, and the Grand Exchange's arches are
	 * upper-floor tiles the game draws even under its roof.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void undrawnTilesHideNothing()
	{
		assertFalse(Occlusion.paintDrawn(Surface.HIDDEN_COLOUR));
		assertTrue(Occlusion.paintDrawn(DRAWN_COLOUR));
		int[] hidden =
		{
			Surface.HIDDEN_COLOUR, Surface.HIDDEN_COLOUR
		};
		int[] mixed =
		{
			Surface.HIDDEN_COLOUR, DRAWN_COLOUR
		};
		assertFalse(Occlusion.modelDrawn(hidden));
		assertTrue(Occlusion.modelDrawn(mixed));
		assertTrue(Occlusion.modelDrawn(null));
		byte[][][] settings = new byte[FLOOR_COUNT][SCENE_TILES][SCENE_TILES];
		assertTrue(Occlusion.isDrawn(settings, 0, 0, 1, MIDDLE_TILE, MIDDLE_TILE));
		assertTrue(Occlusion.isDrawn(settings, 1, 1, 1, MIDDLE_TILE, MIDDLE_TILE));
		assertFalse(Occlusion.isDrawn(settings, 1, 1, 0, MIDDLE_TILE, MIDDLE_TILE));
		settings[1][MIDDLE_TILE][MIDDLE_TILE] = Constants.TILE_FLAG_VIS_BELOW;
		assertTrue(Occlusion.isDrawn(settings, 1, 1, 0, MIDDLE_TILE, MIDDLE_TILE));
		assertFalse(Occlusion.isDrawn(settings, 1, 1, 0, BESIDE_TILE, MIDDLE_TILE));
		assertFalse(Occlusion.isDrawn(settings, 1, 1, 0, -1, MIDDLE_TILE));
		assertFalse(Occlusion.isDrawn(null, 1, 1, 0, MIDDLE_TILE, MIDDLE_TILE));
	}

	/**
	 * WHAT: A big object is kept from exactly one tile, even when its corner is outside the walk.
	 * FUNCTION: Checks firstTile() for an object starting inside the walk (only its own corner) and one starting
	 * south-west of it (only the walk's corner), then ones cut on the west only and the south only (only the tile on
	 * the walk's edge, not the one beside it).
	 * WHY: The Grand Exchange, longships and long cave walls were dropped when their corner was out of reach.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void bigObjectsAreKeptOnce()
	{
		assertTrue(Occlusion.firstTile(MIDDLE_TILE, MIDDLE_TILE, MIDDLE_TILE, MIDDLE_TILE, 0, 0));
		assertFalse(Occlusion.firstTile(BESIDE_TILE, MIDDLE_TILE, MIDDLE_TILE, MIDDLE_TILE, 0, 0));
		assertTrue(Occlusion.firstTile(MIDDLE_TILE, MIDDLE_TILE, 0, 0, MIDDLE_TILE, MIDDLE_TILE));
		assertFalse(Occlusion.firstTile(BESIDE_TILE, BESIDE_TILE, 0, 0, MIDDLE_TILE, MIDDLE_TILE));
		assertTrue(Occlusion.firstTile(MIDDLE_TILE, BESIDE_TILE, 0, BESIDE_TILE, MIDDLE_TILE, MIDDLE_TILE));
		assertFalse(Occlusion.firstTile(BESIDE_TILE, BESIDE_TILE, 0, BESIDE_TILE, MIDDLE_TILE, MIDDLE_TILE));
		assertTrue(Occlusion.firstTile(BESIDE_TILE, MIDDLE_TILE, BESIDE_TILE, 0, MIDDLE_TILE, MIDDLE_TILE));
		assertFalse(Occlusion.firstTile(BESIDE_TILE, BESIDE_TILE, BESIDE_TILE, 0, MIDDLE_TILE, MIDDLE_TILE));
	}

	/**
	 * WHAT: Only ground that clearly rises counts as raised.
	 * FUNCTION: Checks flat ground and a gentle bump (both not raised), then a mound of MOUND_HEIGHT, the tile
	 * beside it that shares the mound's corner, a tile far from it and tiles on both scene edges.
	 * WHY: Flat ground and gentle slopes can't hide much, so they aren't worth testing against.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void onlyRisingGroundIsRaised()
	{
		int[][] heights = new int[SCENE_TILES + 1][SCENE_TILES + 1];
		assertFalse(Occlusion.raised(heights, MIDDLE_TILE, MIDDLE_TILE));
		heights[MIDDLE_TILE][MIDDLE_TILE] = -BUMP_HEIGHT;
		assertFalse(Occlusion.raised(heights, MIDDLE_TILE, MIDDLE_TILE));
		heights[MIDDLE_TILE][MIDDLE_TILE] = -MOUND_HEIGHT;
		assertTrue(Occlusion.raised(heights, MIDDLE_TILE, MIDDLE_TILE));
		assertTrue(Occlusion.raised(heights, MIDDLE_TILE - 1, MIDDLE_TILE - 1));
		assertFalse(Occlusion.raised(heights, MIDDLE_TILE + 2, MIDDLE_TILE + 2));
		assertFalse(Occlusion.raised(heights, 0, MIDDLE_TILE));
		assertFalse(Occlusion.raised(heights, SCENE_TILES - 1, MIDDLE_TILE));
	}

	/**
	 * WHAT: Bridges and docks are read from the floor above.
	 * FUNCTION: Marks one tile as a bridge on floor 1 and checks it, a plain tile, a tile outside the scene,
	 * and missing settings.
	 * WHY: Docks stand over water, so they always count as raised.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void bridgesAreReadFromTheFloorAbove()
	{
		byte[][][] settings = new byte[FLOOR_COUNT][SCENE_TILES][SCENE_TILES];
		settings[1][MIDDLE_TILE][MIDDLE_TILE] = Constants.TILE_FLAG_BRIDGE;
		assertTrue(Occlusion.isBridge(settings, MIDDLE_TILE, MIDDLE_TILE));
		assertFalse(Occlusion.isBridge(settings, BESIDE_TILE, BESIDE_TILE));
		assertFalse(Occlusion.isBridge(settings, SCENE_TILES, MIDDLE_TILE));
		assertFalse(Occlusion.isBridge(null, MIDDLE_TILE, MIDDLE_TILE));
	}

	/**
	 * WHAT: Ground must be more than a tile nearer to hide a spot; walls need only half a tile.
	 * FUNCTION: Checks a distance where a wall hides a spot and ground doesn't, one where ground does, and ground
	 * as far as the spot.
	 * WHY: The tile a spot lies on, or its far corner, must never hide it.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void groundNeedsAWholeTile()
	{
		assertTrue(Occlusion.isBehind(SPOT_DEPTH, SPOT_DEPTH - WALL_ONLY_DISTANCE));
		assertFalse(Occlusion.isBehind(SPOT_DEPTH, SPOT_DEPTH - WALL_ONLY_DISTANCE, Occlusion.GROUND_MARGIN));
		assertTrue(Occlusion.isBehind(SPOT_DEPTH, SPOT_DEPTH - GROUND_DISTANCE, Occlusion.GROUND_MARGIN));
		assertFalse(Occlusion.isBehind(SPOT_DEPTH, SPOT_DEPTH, Occlusion.GROUND_MARGIN));
	}

	/**
	 * WHAT: An animated torch is as tall as its shape.
	 * FUNCTION: Makes a torch that reports no height but whose shape reaches TORCH_HEIGHT, then checks meshHeight()
	 * and topOf(). Also checks a shape that reports fewer vertices than it holds, and that a torch with no shape
	 * falls back to FIRE_TOP.
	 * WHY: Torch smoke rose from the base at Mount Karuulm.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void animatedTorchesUseTheirShape()
	{
		float[] heights =
		{
			0, -TORCH_HEIGHT / 2f, -TORCH_HEIGHT
		};
		Model shape = shapeOf(heights, heights.length);
		assertEquals(TORCH_HEIGHT, Scenery.meshHeight(shape));
		assertEquals(TORCH_HEIGHT, Scenery.topOf(Scenery.Source.FIRE, torchOf(shape)), 0);
		assertEquals(TORCH_HEIGHT / 2, Scenery.meshHeight(shapeOf(heights, SOME_VERTICES)));
		assertEquals(0, Scenery.meshHeight(null));
		assertEquals(Scenery.FIRE_TOP, Scenery.topOf(Scenery.Source.FIRE, torchOf(null)), 0);
		assertEquals(Scenery.FIRE_TOP, Scenery.topOf(Scenery.Source.FIRE, null), 0);
	}

	/**
	 * WHAT: Makes a test shape.
	 * FUNCTION: A Model proxy that answers getVerticesCount() with count and getVerticesY() with heights, and
	 * null for anything else.
	 * WHY: Keeps animatedTorchesUseTheirShape() readable.
	 * PRE: heights isn't null.
	 * POST: Nothing changes.
	 * RETURN: the shape
	 * THROWS: Nothing.
	 */
	private static Model shapeOf(float[] heights, int count)
	{
		Class<?>[] types =
		{
			Model.class
		};
		return (Model) Proxy.newProxyInstance(OcclusionTest.class.getClassLoader(), types,
			(proxy, method, args) -> shapeAnswer(method.getName(), heights, count));
	}

	/**
	 * WHAT: A triangle in front of a spot hides it, and one behind doesn't.
	 * FUNCTION: Tests a point inside a test triangle SURFACE_DISTANCE away, against a spot further away and one nearer.
	 * WHY: The real surface under a point decides what's in front, not one distance for the whole model.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void trianglesHideOnlyWhatIsBehindThem()
	{
		Occlusion.Mesh mesh = triangle(true, 0);
		assertTrue(mesh.covers(INSIDE_POINT, INSIDE_POINT, BEHIND_LIMIT));
		assertFalse(mesh.covers(INSIDE_POINT, INSIDE_POINT, IN_FRONT_LIMIT));
		assertFalse("a point beside the triangle isn't covered",
			mesh.covers(OUTSIDE_POINT, OUTSIDE_POINT, BEHIND_LIMIT));
	}

	/**
	 * WHAT: Hidden faces and faces with a corner off screen hide nothing.
	 * FUNCTION: Tests the same point against a test triangle the game doesn't draw, and one with a corner off screen.
	 * WHY: Invisible faces must not hide effects, and a face that can't be projected can't be tested.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void unseenFacesHideNothing()
	{
		assertFalse(triangle(false, 0).covers(INSIDE_POINT, INSIDE_POINT, BEHIND_LIMIT));
		assertFalse(triangle(true, Occlusion.OFF_SCREEN).covers(SENTINEL_POINT_X, SENTINEL_POINT_Y, BEHIND_LIMIT));
	}

	/**
	 * WHAT: At a corner, the surface is exactly that corner's distance away.
	 * FUNCTION: Tests the triangle's first corner against limits just past and just short of its distance.
	 * WHY: At a corner the weights give that corner's own distance, so the margin works as intended.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void cornersAreTheirOwnDistance()
	{
		Occlusion.Mesh mesh = triangle(true, 0);
		assertTrue(mesh.covers(0, 0, SURFACE_DISTANCE + LIMIT_STEP));
		assertFalse(mesh.covers(0, 0, SURFACE_DISTANCE - LIMIT_STEP));
	}

	/**
	 * WHAT: Near corners count for more than far ones.
	 * FUNCTION: Tests halfway along an edge whose ends are SURFACE_DISTANCE and FAR_CORNER away, against limits just
	 * past and just short of EDGE_DISTANCE.
	 * WHY: Perspective squeezes the far end of an edge, so the middle of it on screen is mostly the near end; a
	 * straight average would call it much further than it is and hide effects that are really in front.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void nearCornersCountMore()
	{
		double[] offsetX =
		{
			0, 0, 0
		};
		double[] offsetY =
		{
			SURFACE_DISTANCE, FAR_CORNER, SURFACE_DISTANCE
		};
		double[] offsetZ =
		{
			0, 0, 0
		};
		boolean[] faces =
		{
			true
		};
		Occlusion.Mesh mesh = mesh(offsetX, offsetY, offsetZ, faces);
		assertTrue(mesh.covers(EDGE_MIDDLE, 0, EDGE_DISTANCE + LIMIT_STEP));
		assertFalse(mesh.covers(EDGE_MIDDLE, 0, EDGE_DISTANCE - LIMIT_STEP));
	}

	/**
	 * WHAT: A face further down the list still counts after faces that can't hide anything.
	 * FUNCTION: Tests a mesh whose first face isn't drawn and whose second covers the point.
	 * WHY: Skipping an unseen face must move on to the next one, not give up on the whole model.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void laterFacesStillCount()
	{
		double[] offsetX =
		{
			0, TRIANGLE_SIZE, 0
		};
		double[] offsetY =
		{
			SURFACE_DISTANCE, SURFACE_DISTANCE, SURFACE_DISTANCE
		};
		double[] offsetZ =
		{
			0, 0, -TRIANGLE_SIZE
		};
		boolean[] faces =
		{
			false, true
		};
		assertTrue(mesh(offsetX, offsetY, offsetZ, faces).covers(INSIDE_POINT, INSIDE_POINT, BEHIND_LIMIT));
	}

	/**
	 * WHAT: A tile in a bridge column is read from the floor above, and tiles at the edge give nothing.
	 * FUNCTION: Reads the corners of a tile on open ground, in a bridge column and beside the edge of the arrays.
	 * WHY: The game draws a bridge's deck from the next floor's heights; reading the floor below puts the deck's
	 * shape far from what is on screen.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void bridgeTilesReadTheFloorAbove()
	{
		int[][][] heights = new int[2][BRIDGE_GRID][BRIDGE_GRID];
		heights[0][1][1] = GROUND_CORNER;
		heights[1][1][1] = DECK_CORNER;
		byte[][][] settings = new byte[2][BRIDGE_GRID][BRIDGE_GRID];
		settings[1][1][1] = Constants.TILE_FLAG_BRIDGE;
		byte[][][] open = new byte[2][BRIDGE_GRID][BRIDGE_GRID];
		assertEquals(GROUND_CORNER, Occlusion.tileCorners(heights, open, 0, 1, 1)[0], 0);
		assertEquals(DECK_CORNER, Occlusion.tileCorners(heights, settings, 0, 1, 1)[0], 0);
		assertNull(Occlusion.tileCorners(heights, settings, 0, 2, 1));
		assertNull(Occlusion.tileCorners(null, settings, 0, 1, 1));
	}

	/**
	 * WHAT: Makes a test mesh over the test triangle's screen corners.
	 * FUNCTION: Gives every face the screen corners (0, 0), (TRIANGLE_SIZE, 0) and (0, TRIANGLE_SIZE), with the
	 * given offsets from the camera, drawn as faces says.
	 * WHY: Shared by the tests that need their own distances or several faces.
	 * PRE: The offset arrays hold three entries; faces holds at least one.
	 * POST: Nothing changes.
	 * RETURN: the mesh
	 * THROWS: Nothing.
	 */
	private static Occlusion.Mesh mesh(double[] offsetX, double[] offsetY, double[] offsetZ, boolean[] faces)
	{
		int[] screenX =
		{
			0, TRIANGLE_SIZE, 0
		};
		int[] screenY =
		{
			0, 0, TRIANGLE_SIZE
		};
		int[] first = new int[faces.length];
		int[] second = new int[faces.length];
		int[] third = new int[faces.length];
		for (int f = 0; f < faces.length; f++)
		{
			second[f] = 1;
			third[f] = 2;
		}
		return new Occlusion.Mesh(screenX, screenY, offsetX, offsetY, offsetZ, first, second, third, faces,
			faces.length);
	}

	/**
	 * WHAT: Makes a test triangle.
	 * FUNCTION: One face with screen corners (0, 0), (TRIANGLE_SIZE, 0) and (0, TRIANGLE_SIZE), whose first corner
	 * is SURFACE_DISTANCE straight ahead of the camera and whose others are TRIANGLE_SIZE further across and up.
	 * WHY: Shared by the triangle tests.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the mesh, drawn or not, with its last corner at screen x lastX (0 for a normal triangle)
	 * THROWS: Nothing.
	 */
	private static Occlusion.Mesh triangle(boolean drawn, int lastX)
	{
		int[] screenX =
		{
			0, TRIANGLE_SIZE, lastX
		};
		int[] screenY =
		{
			0, 0, TRIANGLE_SIZE
		};
		double[] offsetX =
		{
			0, TRIANGLE_SIZE, 0
		};
		double[] offsetY =
		{
			SURFACE_DISTANCE, SURFACE_DISTANCE, SURFACE_DISTANCE
		};
		double[] offsetZ =
		{
			0, 0, -TRIANGLE_SIZE
		};
		int[] first =
		{
			0
		};
		int[] second =
		{
			1
		};
		int[] third =
		{
			2
		};
		boolean[] faces =
		{
			drawn
		};
		return new Occlusion.Mesh(screenX, screenY, offsetX, offsetY, offsetZ, first, second, third, faces, 1);
	}

	/**
	 * WHAT: What a test shape answers.
	 * FUNCTION: The vertex count and vertex heights; null for anything else.
	 * WHY: Keeps the proxy in shapeOf() readable.
	 * PRE: heights isn't null.
	 * POST: Nothing changes.
	 * RETURN: the answer, or null
	 * THROWS: Nothing.
	 */
	private static Object shapeAnswer(String method, float[] heights, int count)
	{
		switch (method)
		{
			case "getVerticesCount":
				return count;
			case "getVerticesY":
				return heights;
			default:
				return null;
		}
	}

	/**
	 * WHAT: Makes a test torch.
	 * FUNCTION: A Renderable proxy that reports a height of 0 and gives shape as its model.
	 * WHY: Animated torches report no height.
	 * PRE: None; shape may be null.
	 * POST: Nothing changes.
	 * RETURN: the torch
	 * THROWS: Nothing.
	 */
	private static Renderable torchOf(Model shape)
	{
		Class<?>[] types =
		{
			Renderable.class
		};
		return (Renderable) Proxy.newProxyInstance(OcclusionTest.class.getClassLoader(), types,
			(proxy, method, args) -> method.getName().equals("getModelHeight") ? (Object) 0 : shape);
	}

	/**
	 * WHAT: Object hulls fully on screen are kept.
	 * FUNCTION: Builds RuneLite SimplePolygons (what object hulls are) inside the canvas, right of it and across its
	 * right edge, then none, and checks onCanvas().
	 * WHY: SimplePolygon.intersects() only sees shapes crossing the rectangle's edges, which dropped nearly every
	 * object on screen since 1.4.1 (World #1, seen on 1.6.1: only things on a line and at the screen's edges hid
	 * effects).
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void hullsFullyOnScreenAreKept()
	{
		Rectangle canvas = new Rectangle(0, 0, CANVAS_WIDTH, CANVAS_HEIGHT);
		assertTrue(Occlusion.onCanvas(box(HULL_LEFT, HULL_TOP), canvas));
		assertFalse(Occlusion.onCanvas(box(CANVAS_WIDTH + OFF_CANVAS, HULL_TOP), canvas));
		assertTrue(Occlusion.onCanvas(box(CANVAS_WIDTH - OFF_CANVAS, HULL_TOP), canvas));
		assertFalse(Occlusion.onCanvas(null, canvas));
	}

	/**
	 * WHAT: A square test hull, as RuneLite gives object hulls.
	 * FUNCTION: A SimplePolygon with its top-left corner at (left, top), HULL_RIGHT - HULL_LEFT pixels across.
	 * WHY: Keeps the on-canvas test short.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the hull
	 * THROWS: Nothing.
	 */
	private static SimplePolygon box(int left, int top)
	{
		int side = HULL_RIGHT - HULL_LEFT;
		int[] xs =
		{
			left, left + side, left + side, left
		};
		int[] ys =
		{
			top, top, top + side, top + side
		};
		return new SimplePolygon(xs, ys, HULL_CORNERS);
	}
}
