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
import static org.junit.Assert.assertTrue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

/**
 * WHAT: Tests for Ambience: each weather comes from its ground, respects its switch and never floods.
 * FUNCTION: Sets surveys by hand and runs spawn() for a few seconds, counting particle kinds.
 * WHY: Ambience runs all the time; it must appear only where it belongs and stay light.
 * PRE: None.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class AmbienceTest
{
	/** The dice seed. */
	private static final long DICE_SEED = 11;
	/** One frame, in seconds. */
	private static final double FRAME_SECONDS = 0.02;
	/** Three seconds of frames. */
	private static final int FRAME_COUNT = 150;
	/** Where you stand, in local units. */
	private static final double PLAYER_SPOT = 6400;
	/** The Particle density at 100%. */
	private static final double NORMAL_SIZE = 1;
	/** All of the nearby ground. */
	private static final double FULL_SHARE = 1;
	/** A frame far longer than any real one, in seconds. */
	private static final double LONG_FRAME = 10;
	/** How many water or lava tiles the tests put nearby. */
	private static final int TILE_COUNT = 4;

	/**
	 * WHAT: Each weather follows its ground: snow, sand, grass, lava and water.
	 * FUNCTION: Runs each survey for FRAME_COUNT frames and checks the right kind appears and no other.
	 * WHY: The weather should follow the ground.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void weatherFollowsTheGround()
	{
		assertOnly(run(FULL_SHARE, 0, 0, none(), none(), on()), Particles.Kind.FLAKE);
		assertOnly(run(0, FULL_SHARE, 0, none(), none(), on()), Particles.Kind.WISP);
		assertOnly(run(0, 0, FULL_SHARE, none(), none(), on()), Particles.Kind.MOTE);
		assertOnly(run(0, 0, 0, none(), tiles(), on()), Particles.Kind.EMBER);
		assertOnly(run(0, 0, 0, tiles(), none(), on()), Particles.Kind.GLINT);
	}

	/**
	 * WHAT: Beaches stay calm, and switched-off weather never appears.
	 * FUNCTION: Runs a sandy survey with water nearby, then a snowy one with snow switched off.
	 * WHY: Wisps belong to deserts; the switches must work.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void beachesAndSwitches()
	{
		assertTrue(!run(0, FULL_SHARE, 0, tiles(), none(), on()).contains(Particles.Kind.WISP));
		Ambience.Switches noSnow = on();
		noSnow.snow = false;
		assertTrue(run(FULL_SHARE, 0, 0, none(), none(), noSnow).isEmpty());
	}

	/**
	 * WHAT: A long frame can't flood the screen.
	 * FUNCTION: Runs one ten-second frame of heavy snow and checks at most MAX_PER_FRAME flakes appear.
	 * WHY: A hitch shouldn't dump a blizzard at once.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void longFramesDontFlood()
	{
		Ambience ambience = new Ambience();
		ambience.set(FULL_SHARE, 0, 0, none(), none());
		Particles particles = new Particles(DICE_SEED);
		ambience.spawn(particles, on(), PLAYER_SPOT, PLAYER_SPOT, LONG_FRAME, NORMAL_SIZE);
		assertTrue(particles.getLive().size() <= Ambience.MAX_PER_FRAME);
	}

	/**
	 * WHAT: Runs a survey for FRAME_COUNT frames.
	 * FUNCTION: Sets the survey, then spawns and updates each frame, noting every kind alive along the way.
	 * WHY: Shared by the tests; some kinds are rare and short-lived, so the whole run counts, not just the end.
	 * PRE: Shares are 0 to 1.
	 * POST: Nothing changes.
	 * RETURN: every particle kind seen during the run
	 * THROWS: Nothing.
	 */
	private static Set<Particles.Kind> run(double snow, double sand, double grass, List<double[]> water,
		List<double[]> lava, Ambience.Switches on)
	{
		Ambience ambience = new Ambience();
		ambience.set(snow, sand, grass, water, lava);
		Particles particles = new Particles(DICE_SEED);
		Set<Particles.Kind> seen = EnumSet.noneOf(Particles.Kind.class);
		for (int i = 0; i < FRAME_COUNT; i++)
		{
			ambience.spawn(particles, on, PLAYER_SPOT, PLAYER_SPOT, FRAME_SECONDS, NORMAL_SIZE);
			particles.getLive().forEach(p -> seen.add(p.kind));
			particles.update(FRAME_SECONDS);
		}
		return seen;
	}

	/**
	 * WHAT: Checks exactly one kind was seen.
	 * FUNCTION: Compares the set with that one kind.
	 * WHY: Each weather must stay to itself.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	private static void assertOnly(Set<Particles.Kind> seen, Particles.Kind kind)
	{
		assertEquals("Only " + kind, EnumSet.of(kind), seen);
	}

	/**
	 * WHAT: Every weather switch on.
	 * FUNCTION: Builds Switches with snow, wisps, pollen, embers and glints true.
	 * WHY: Keeps the tests short.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the switches
	 * THROWS: Nothing.
	 */
	private static Ambience.Switches on()
	{
		Ambience.Switches on = new Ambience.Switches();
		on.snow = true;
		on.wisps = true;
		on.pollen = true;
		on.embers = true;
		on.glints = true;
		return on;
	}

	/**
	 * WHAT: No tiles.
	 * FUNCTION: An empty list.
	 * WHY: Keeps the tests short.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: an empty list
	 * THROWS: Nothing.
	 */
	private static List<double[]> none()
	{
		return Collections.emptyList();
	}

	/**
	 * WHAT: A few tiles around PLAYER_SPOT.
	 * FUNCTION: TILE_COUNT spots one tile apart, heading east.
	 * WHY: Enough water or lava for glints or embers.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the tiles
	 * THROWS: Nothing.
	 */
	private static List<double[]> tiles()
	{
		List<double[]> tiles = new ArrayList<>();
		for (int i = 0; i < TILE_COUNT; i++)
		{
			double[] tile =
			{
				PLAYER_SPOT + i * Ground.TILE_SIZE, PLAYER_SPOT
			};
			tiles.add(tile);
		}
		return tiles;
	}
}
