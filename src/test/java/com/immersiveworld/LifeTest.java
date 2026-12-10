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
 * WHAT: Tests for the living extras in Ambience and Particles: ash, butterflies, swamp life, indoor dust, cold
 * breath and wandering flight.
 * FUNCTION: Sets surveys by hand, runs spawn() or breath() for a few seconds and checks what appears.
 * WHY: These run all the time; each must appear only where it belongs.
 * PRE: None.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class LifeTest
{
	/** The dice seed. */
	private static final long DICE_SEED = 17;
	/** One frame, in seconds. */
	private static final double FRAME_SECONDS = 0.02;
	/** Six seconds of frames, long enough for slow kinds like butterflies. */
	private static final int FRAME_COUNT = 300;
	/** Where you stand, in local units. */
	private static final double PLAYER_SPOT = 6400;
	/** The Particle density at 100%. */
	private static final double NORMAL_SIZE = 1;
	/** All of the nearby ground. */
	private static final double FULL_SHARE = 1;
	/** Swamp tiles nearby in the tests: a small marsh. */
	private static final int SWAMP_TILES = 8;
	/** Roofed tiles nearby in the tests: a small room. */
	private static final int ROOFED_TILES = 4;
	/** How tall you are in the breath tests, in local units. */
	private static final double PLAYER_HEIGHT = 200;
	/** Facing east, in radians. */
	private static final double FACING_EAST = 0;
	/** How close two numbers must be to count as the same. */
	private static final double MATCH_TOLERANCE = 1e-6;
	/** A life long enough to outlast every test, in seconds. */
	private static final double LONG_LIFE = 1000;
	/** How high the test leaf starts, in local units: high enough that it never lands. */
	private static final double LEAF_HEIGHT = 1000;

	/**
	 * WHAT: Each living extra comes from its own survey, and only with its switch on.
	 * FUNCTION: Runs lava, grass, swamp and indoor surveys with every switch on, then again with every switch off.
	 * An indoor share with no roofed tiles makes no dust.
	 * WHY: Ash belongs near lava, butterflies over grass, fireflies over swamps and dust indoors, under a roof.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void eachExtraFollowsItsSurvey()
	{
		assertEquals(EnumSet.of(Particles.Kind.FLAKE), run(0, tiles(Ambience.ASH_LAVA_TILES), none(), 0, on()));
		assertEquals(EnumSet.of(Particles.Kind.BUTTERFLY), run(FULL_SHARE, none(), none(), 0, on()));
		assertEquals(EnumSet.of(Particles.Kind.FIREFLY, Particles.Kind.MIST),
			run(0, none(), tiles(SWAMP_TILES), 0, on()));
		assertEquals(EnumSet.of(Particles.Kind.MOTE), run(0, none(), none(), FULL_SHARE, on()));
		assertTrue(run(0, none(), none(), FULL_SHARE, none(), on()).isEmpty());
		Ambience.Switches off = new Ambience.Switches();
		assertTrue(run(FULL_SHARE, tiles(Ambience.ASH_LAVA_TILES), tiles(SWAMP_TILES), FULL_SHARE, off).isEmpty());
	}

	/**
	 * WHAT: A little lava doesn't make ash.
	 * FUNCTION: Runs one fewer lava tile than ASH_LAVA_TILES with the embers switch off.
	 * WHY: A single lava pool shouldn't feel like a volcano.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void littleLavaHasNoAsh()
	{
		assertTrue(run(0, tiles(Ambience.ASH_LAVA_TILES - 1), none(), 0, on()).isEmpty());
	}

	/**
	 * WHAT: Breath puffs out in front of you every BREATH_EVERY seconds, only in the cold.
	 * FUNCTION: Breathes on snow for just over one gap and checks BREATH_PUFFS puffs heading east of you; then on
	 * grass, where nothing comes.
	 * WHY: Breath that comes out of your back, or in the desert, would look silly.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void breathShowsInTheCold()
	{
		Ambience ambience = new Ambience();
		ambience.set(FULL_SHARE, 0, 0, none(), none());
		Particles particles = new Particles(DICE_SEED);
		int frames = (int) Math.ceil(Ambience.BREATH_EVERY / FRAME_SECONDS) + 1;
		for (int i = 0; i < frames; i++)
		{
			ambience.breath(particles, on(), PLAYER_SPOT, PLAYER_SPOT, PLAYER_HEIGHT, FACING_EAST, FRAME_SECONDS,
				NORMAL_SIZE);
		}
		assertEquals(Ambience.BREATH_PUFFS, particles.getLive().size());
		for (Particles.Particle puff : particles.getLive())
		{
			assertEquals(Particles.Kind.BREATH, puff.kind);
			assertTrue("In front of you", puff.x > PLAYER_SPOT && puff.vx > 0);
			assertEquals(PLAYER_HEIGHT * Ambience.MOUTH_HEIGHT, puff.z, MATCH_TOLERANCE);
		}
		Ambience warm = new Ambience();
		warm.set(0, 0, FULL_SHARE, none(), none());
		Particles warmParticles = new Particles(DICE_SEED);
		for (int i = 0; i < frames; i++)
		{
			warm.breath(warmParticles, on(), PLAYER_SPOT, PLAYER_SPOT, PLAYER_HEIGHT, FACING_EAST, FRAME_SECONDS,
				NORMAL_SIZE);
		}
		assertTrue(warmParticles.getLive().isEmpty());
	}

	/**
	 * WHAT: Wanderers turn but keep their speed; other drifting kinds fly straight.
	 * FUNCTION: Sets a butterfly and a leaf off east at the same speed, updates for FRAME_COUNT frames, and checks
	 * the butterfly's heading changed while its speed didn't, and the leaf's didn't change at all.
	 * WHY: Butterflies and fireflies should snake about without speeding up or stalling.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void wanderersSnakeAbout()
	{
		Particles particles = new Particles(DICE_SEED);
		double speed = Ambience.BUTTERFLY_SLOW;
		particles.wander(Particles.Kind.BUTTERFLY, PLAYER_SPOT, PLAYER_SPOT, 1, speed, FACING_EAST, LONG_LIFE, 1, 0);
		particles.drift(Particles.Kind.LEAF, PLAYER_SPOT, PLAYER_SPOT, LEAF_HEIGHT, speed, 0, 0, LONG_LIFE, 1, 0);
		for (int i = 0; i < FRAME_COUNT; i++)
		{
			particles.update(FRAME_SECONDS);
		}
		Particles.Particle butterfly = particles.getLive().get(0);
		Particles.Particle leaf = particles.getLive().get(1);
		assertEquals(speed, Math.hypot(butterfly.vx, butterfly.vy), MATCH_TOLERANCE);
		assertTrue("Turned", Math.abs(butterfly.vy) > MATCH_TOLERANCE);
		assertEquals(speed, leaf.vx, MATCH_TOLERANCE);
		assertEquals(0, leaf.vy, MATCH_TOLERANCE);
	}

	/**
	 * WHAT: Runs a survey for FRAME_COUNT frames.
	 * FUNCTION: Sets the grass share, lava, swamp and indoor share (with ROOFED_TILES roofed tiles), then spawns and
	 * updates each frame, noting every kind alive. Snow, sand, water and the five weather switches stay off.
	 * WHY: Shared by the tests.
	 * PRE: Shares are 0 to 1.
	 * POST: Nothing changes.
	 * RETURN: every particle kind seen during the run
	 * THROWS: Nothing.
	 */
	private static Set<Particles.Kind> run(double grass, List<double[]> lava, List<double[]> swamp, double indoor,
		Ambience.Switches on)
	{
		return run(grass, lava, swamp, indoor, tiles(ROOFED_TILES), on);
	}

	/**
	 * WHAT: Runs the ambience for a while with its own roofed tiles and reports the kinds it made.
	 * FUNCTION: Like the shorter run(), but the roofed tiles where indoor dust floats are given.
	 * WHY: Dust needs a roof as well as an indoor share.
	 * PRE: Shares are 0 to 1; no list is null.
	 * POST: Nothing changes.
	 * RETURN: every particle kind seen during the run
	 * THROWS: Nothing.
	 */
	private static Set<Particles.Kind> run(double grass, List<double[]> lava, List<double[]> swamp, double indoor,
		List<double[]> roofed, Ambience.Switches on)
	{
		Ambience ambience = new Ambience();
		ambience.set(0, 0, grass, none(), lava);
		ambience.setIndoorsAndSwamp(indoor, roofed, swamp);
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
	 * WHAT: The living extras' switches on, and the weather's off.
	 * FUNCTION: Builds Switches with ash, butterflies, swamp life, dust and breath true.
	 * WHY: Keeps the weather out of these tests.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the switches
	 * THROWS: Nothing.
	 */
	private static Ambience.Switches on()
	{
		Ambience.Switches on = new Ambience.Switches();
		on.ash = true;
		on.butterflies = true;
		on.swampLife = true;
		on.dust = true;
		on.breath = true;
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
	 * WHAT: Some tiles around PLAYER_SPOT.
	 * FUNCTION: count spots one tile apart, heading east.
	 * WHY: Lava for ash, swamp for fireflies.
	 * PRE: count is 0 or more.
	 * POST: Nothing changes.
	 * RETURN: the tiles
	 * THROWS: Nothing.
	 */
	private static List<double[]> tiles(int count)
	{
		List<double[]> tiles = new ArrayList<>();
		for (int i = 0; i < count; i++)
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
