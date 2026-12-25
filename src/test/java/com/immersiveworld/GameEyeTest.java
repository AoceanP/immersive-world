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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.immersiveworld.hd.Seen;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;

/** Checks that the HD look's camera puts spots where the game does. */
public class GameEyeTest
{
	/** Where you stand. */
	private static final int HERE = 6464;
	private static final int GROUND_HEIGHT = 240;
	/** How far around you spots are checked, and how far apart. */
	private static final int REACH = 900;
	private static final int STRIDE = 150;
	/** A wall that's only gathered now and then: its distance in tiles, its height, and the camera's turn a frame. */
	private static final int WALL_AWAY = 14;
	private static final int WALL_TALL = 400;
	private static final double TURN_STEP = 0.01;
	/** The first frame that gathers the wall's slice on its own. */
	private static final int WALL_FRAME = (HERE / Ground.TILE_SIZE - 1) % Occlusion.FAR_SLICES;
	/** The furthest apart the two may be: half a pixel for Perspective's rounding, more for whole-unit CPU maths. */
	private static final double GPU_SLACK = 0.55;
	private static final double CPU_SLACK = 3;

	/** Compares many spots, at the ground and in the air, with RuneLite's own answer. */
	private static void agree(boolean gpu, double slack)
	{
		WorldView world = Fakes.flatWorld(GROUND_HEIGHT);
		Client client = Fakes.client(Fakes.camera(world, HERE, HERE, gpu));
		GameEye eye = new GameEye(client, new Occlusion(client));
		eye.aim(world, 0, HERE, HERE);
		Seen seen = new Seen();
		int compared = 0;
		for (int x = HERE - REACH; x <= HERE + REACH; x += STRIDE)
		{
			for (int y = HERE - REACH; y <= HERE + REACH; y += STRIDE)
			{
				for (int z = 0; z <= STRIDE * 2; z += STRIDE)
				{
					Point game = Perspective.localToCanvas(client, new LocalPoint(x, y, world), 0, z);
					assertEquals(game != null, eye.see(x, y, z, seen));
					if (game != null)
					{
						assertEquals(game.getX(), seen.getX(), slack);
						assertEquals(game.getY(), seen.getY(), slack);
						compared++;
					}
				}
			}
		}
		assertTrue("enough spots were on screen", compared > 100);
	}

	/** With a GPU plugin. */
	@Test
	public void matchesTheGameOnTheGpu()
	{
		agree(true, GPU_SLACK);
	}

	/** Without one. */
	@Test
	public void matchesTheGameOnTheCpu()
	{
		agree(false, CPU_SLACK);
	}

	/** Moving a spot by a fraction of a unit moves it on screen by a fraction of a pixel. */
	@Test
	public void movesSmoothly()
	{
		WorldView world = Fakes.flatWorld(GROUND_HEIGHT);
		Client client = Fakes.client(Fakes.camera(world, HERE, HERE, true));
		GameEye eye = new GameEye(client, new Occlusion(client));
		eye.aim(world, 0, HERE, HERE);
		Seen near = new Seen();
		Seen next = new Seen();
		assertTrue(eye.see(HERE, HERE, 10, near));
		assertTrue(eye.see(HERE + 0.5, HERE, 10.5, next));
		assertTrue(next.getX() > near.getX() && next.getX() - near.getX() < 1);
		assertTrue(next.getY() < near.getY() && near.getY() - next.getY() < 1);
	}

	/** A far wall, gathered now and then, keeps hiding what's behind it and nothing else while the camera turns. */
	@Test
	public void farWallsHideWhileTheCameraTurns()
	{
		Tile[][][] tiles = new Tile[1][104][104];
		Scene scene = Fakes.fake(Scene.class, Map.of("getTiles", tiles));
		WorldView world = Fakes.flatWorld(GROUND_HEIGHT, scene);
		Map<String, Object> answers = Fakes.camera(world, HERE, HERE, true);
		Client client = Fakes.client(answers);
		int you = HERE / Ground.TILE_SIZE;
		int north = HERE + WALL_AWAY * Ground.TILE_SIZE;
		tiles[0][you][you + WALL_AWAY] = Fakes.wall(client, world, HERE, north, WALL_TALL);
		Occlusion occlusion = new Occlusion(client);
		GameEye eye = new GameEye(client, occlusion);
		Seen seen = new Seen();
		for (int frame = 0; frame < Occlusion.FAR_SLICES * 4; frame++)
		{
			answers.put("getCameraFpYaw", (float) (frame * TURN_STEP));
			occlusion.collect(world, 0, you, you, Occlusion.MAX_OCCLUDER_RADIUS, 0);
			eye.aim(world, 0, HERE, HERE);
			if (Math.floorMod(frame - WALL_FRAME, Occlusion.FAR_SLICES * 2) < Occlusion.FAR_SLICES - 1)
			{
				// Nothing is asked now, so the wall is first looked at closely once the camera has moved on a lot.
				continue;
			}
			for (int across = -STRIDE * 2; across <= STRIDE * 2; across += STRIDE)
			{
				assertTrue(eye.see(HERE + across, north + STRIDE, WALL_TALL / 4, seen));
				assertEquals("behind, frame " + frame + " across " + across, Math.abs(across) < STRIDE * 2,
					occlusion.hides(HERE + across, north + STRIDE, WALL_TALL / 4, seen.getX(), seen.getY()));
				assertTrue(eye.see(HERE + across, north - STRIDE, WALL_TALL / 4, seen));
				assertFalse("in front, frame " + frame,
					occlusion.hides(HERE + across, north - STRIDE, WALL_TALL / 4, seen.getX(), seen.getY()));
			}
		}
		for (int frame = 0; frame <= Occlusion.FAR_SLICES; frame++)
		{
			answers.put("getCameraFpYaw", frame < Occlusion.FAR_SLICES ? (float) Math.PI : 0f);
			occlusion.collect(world, 0, you, you, Occlusion.MAX_OCCLUDER_RADIUS, 0);
		}
		eye.aim(world, 0, HERE, HERE);
		assertTrue(eye.see(HERE, north + STRIDE, WALL_TALL / 4, seen));
		assertTrue("turned away for a while and back at once",
			occlusion.hides(HERE, north + STRIDE, WALL_TALL / 4, seen.getX(), seen.getY()));
	}

	/** A camera only counts as outdated once it has turned, tilted, zoomed or shifted a lot. */
	@Test
	public void bigCameraChangesAreNoticed()
	{
		WorldView world = Fakes.flatWorld(GROUND_HEIGHT);
		Map<String, Object> answers = Fakes.camera(world, HERE, HERE, true);
		Client client = Fakes.client(answers);
		GameEye old = new GameEye(client, new Occlusion(client));
		old.aim(world, 0, HERE, HERE);
		// What changes, to something still close enough, and to something that isn't.
		List<List<Object>> changes = List.of(List.of("getCameraFpYaw", 0.3f, 0.4f),
			List.of("getCameraFpPitch", 0.6f, 0.4f), List.of("getScale", 780, 850),
			List.of("getViewportXOffset", 90, 110), List.of("getViewportYOffset", 90, 110));
		for (List<Object> change : changes)
		{
			String what = (String) change.get(0);
			Object was = answers.get(what);
			for (int i = 1; i < change.size(); i++)
			{
				answers.put(what, change.get(i));
				GameEye now = new GameEye(client, new Occlusion(client));
				now.aim(world, 0, HERE, HERE);
				assertEquals(what + " " + change.get(i), i > 1, old.isOutdated(now));
			}
			answers.put(what, was);
		}
		GameEye stepped = new GameEye(client, new Occlusion(client));
		stepped.aim(world, 0, HERE + 2 * Ground.TILE_SIZE, HERE);
		assertTrue(old.isOutdated(stepped));
	}

	/** If the two ever disagree, RuneLite's answer is used. */
	@Test
	public void trustsTheGameWhenTheyDisagree()
	{
		WorldView world = Fakes.flatWorld(GROUND_HEIGHT);
		Map<String, Object> answers = Fakes.camera(world, HERE, HERE, true);
		answers.put("getCameraX", HERE - 400);
		boolean[] asked = new boolean[1];
		// The eye reads the GPU camera, and then Perspective is told there's no GPU, so it uses another one.
		answers.put("isGpu", (Supplier<Boolean>) () ->
		{
			boolean first = !asked[0];
			asked[0] = true;
			return first;
		});
		Client client = Fakes.client(answers);
		GameEye eye = new GameEye(client, new Occlusion(client));
		eye.aim(world, 0, HERE, HERE);
		Seen seen = new Seen();
		assertTrue(eye.see(HERE, HERE, 100, seen));
		Point game = Perspective.localToCanvas(client, new LocalPoint(HERE, HERE, world), 0, 100);
		assertNotNull(game);
		assertEquals(game.getX(), seen.getX(), 0);
		assertEquals(game.getY(), seen.getY(), 0);
	}

	/** Nothing behind the camera or off the map is seen. */
	@Test
	public void seesNothingBehindIt()
	{
		WorldView world = Fakes.flatWorld(GROUND_HEIGHT);
		Client client = Fakes.client(Fakes.camera(world, HERE, HERE, true));
		GameEye eye = new GameEye(client, new Occlusion(client));
		Seen seen = new Seen();
		assertFalse("not before it has looked", eye.see(HERE, HERE, 0, seen));
		eye.aim(world, 0, HERE, HERE);
		assertFalse(eye.see(HERE, HERE - 5000, 0, seen));
		assertFalse(eye.see(GameEye.LOWEST_SPOT - 1, HERE, 0, seen));
		assertFalse(eye.see(HERE, GameEye.HIGHEST_SPOT + 1, 0, seen));
	}
}
