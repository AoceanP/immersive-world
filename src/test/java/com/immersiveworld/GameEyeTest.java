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
import java.util.Map;
import java.util.function.Supplier;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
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
