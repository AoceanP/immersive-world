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
import static org.junit.Assert.assertTrue;
import java.lang.reflect.Proxy;
import net.runelite.api.Constants;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import org.junit.Test;

/**
 * WHAT: Tests the pure checks behind the 1.4.1 fixes: roofs, raised ground, docks and torch heights.
 * FUNCTION: Checks which floors count as drawn, which ground counts as raised, which tiles are bridges, how near
 * ground must be to hide a spot, and how tall an animated torch is.
 * WHY: Effects shouldn't show through roofs, cliffs or docks, and torch smoke should rise from the flame.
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
}
