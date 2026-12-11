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
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

/**
 * WHAT: Tests for cave life: what counts as underground, what spawns there, drips landing, spores and torch dust.
 * FUNCTION: Checks isUnderground(int) around UNDERGROUND_Y, runs Caves.spawn() above and below ground and with the
 * switch off, drops one drip and watches it land and rest, and runs Scenery's spores and torch dust.
 * WHY: Cave life must stay underground; a bat over Lumbridge or spores on the surface would look wrong.
 * PRE: None.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class CaveTest
{
	/** The dice seed. */
	private static final long DICE_SEED = 7;
	/** One frame, in seconds. */
	private static final double FRAME_SECONDS = 0.05;
	/** A minute of frames: long enough for a few bats. */
	private static final int FRAME_COUNT = 1200;
	/** Where you stand, in local units. */
	private static final double PLAYER_SPOT = 6400;
	/** World y values: Lumbridge's castle and the Lumbridge castle cellar under it. */
	private static final int LUMBRIDGE_Y = 3218;
	private static final int CELLAR_Y = 9618;
	/** The Particle density at 100%. */
	private static final double NORMAL_SIZE = 1;
	/** How high the test drip starts, in local units. */
	private static final double DRIP_START = 325;
	/** How close two decimals must be to count as equal. */
	private static final double FLOAT_TOLERANCE = 1e-6;
	/** How long the Scenery test runs, as frames. */
	private static final int SCENERY_FRAMES = 100;

	/**
	 * WHAT: Underground starts at UNDERGROUND_Y.
	 * FUNCTION: Checks a surface y, the cellar under it, and either side of the line.
	 * WHY: Every cave effect hangs on this one rule.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void undergroundIsTheMapBelow()
	{
		assertFalse(Caves.isUnderground(LUMBRIDGE_Y));
		assertTrue(Caves.isUnderground(CELLAR_Y));
		assertFalse(Caves.isUnderground(Caves.UNDERGROUND_Y - 1));
		assertTrue(Caves.isUnderground(Caves.UNDERGROUND_Y));
	}

	/**
	 * WHAT: Drips, bats and mist come only underground with Cave life on.
	 * FUNCTION: Runs spawn() for FRAME_COUNT frames on the surface, underground with the switch off, and underground
	 * with it on, noting every kind seen.
	 * WHY: Cave life on the surface, or with the switch off, would be a bug anyone could see.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void caveLifeStaysUnderground()
	{
		assertTrue(run(false, true).isEmpty());
		assertTrue(run(true, false).isEmpty());
		assertEquals(EnumSet.of(Particles.Kind.DRIP, Particles.Kind.BAT, Particles.Kind.MIST), run(true, true));
	}

	/**
	 * WHAT: A drip falls, rests on the ground for its splash ring, then goes.
	 * FUNCTION: Drops one DRIP from DRIP_START, runs to just after it lands and checks it's still there on the
	 * ground without sliding, then runs past its ring and checks it's gone.
	 * WHY: If drips vanished as they landed there would be no ring.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void dripsLandAndRest()
	{
		assertTrue(Particles.rests(Particles.Kind.DRIP));
		assertTrue(Particles.wanders(Particles.Kind.BAT));
		Particles particles = new Particles(DICE_SEED);
		double fall = DRIP_START / Caves.DRIP_FALL_SPEED;
		particles.drift(Particles.Kind.DRIP, PLAYER_SPOT, PLAYER_SPOT, DRIP_START, 0, 0, -Caves.DRIP_FALL_SPEED,
			fall + Caves.DRIP_RING_SECONDS, Caves.DRIP_SIZE, Caves.DRIP_COLOUR);
		Particles.Particle drip = particles.getLive().get(0);
		for (double t = 0; t < fall + FRAME_SECONDS; t += FRAME_SECONDS)
		{
			particles.update(FRAME_SECONDS);
		}
		assertSame(drip, particles.getLive().get(0));
		assertEquals(0, drip.z, FLOAT_TOLERANCE);
		assertEquals(PLAYER_SPOT, drip.x, FLOAT_TOLERANCE);
		for (double t = 0; t < Caves.DRIP_RING_SECONDS; t += FRAME_SECONDS)
		{
			particles.update(FRAME_SECONDS);
		}
		assertTrue(particles.getLive().isEmpty());
	}

	/**
	 * WHAT: Fungus is named, and spores and torch dust come only when switched on.
	 * FUNCTION: Checks sourceOf() on fungus names (and that torches stay fires), then runs Scenery with a fungus and
	 * a torch, first with the switches off and then on, counting SPORE specks.
	 * WHY: The overlay switches these on only underground; with them off nothing must come.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void sporesAndTorchDustNeedTheirSwitches()
	{
		assertSame(Scenery.Source.FUNGUS, Scenery.sourceOf("Cave fungus"));
		assertSame(Scenery.Source.FUNGUS, Scenery.sourceOf("Mushrooms"));
		assertSame(Scenery.Source.FUNGUS, Scenery.sourceOf("Fungi on log"));
		assertSame(Scenery.Source.NONE, Scenery.sourceOf("Dead mushroom"));
		assertSame(Scenery.Source.FIRE, Scenery.sourceOf("Wall torch"));
		Scenery scenery = new Scenery(null);
		scenery.set(List.of(
			new Scenery.Spot(Scenery.Source.FUNGUS, PLAYER_SPOT, PLAYER_SPOT, Scenery.FUNGUS_TOP, 0, 0),
			new Scenery.Spot(Scenery.Source.FIRE, PLAYER_SPOT, PLAYER_SPOT, Scenery.FIRE_TOP, 0, 0)));
		Scenery.Switches on = new Scenery.Switches();
		assertEquals(0, sporesFrom(scenery, on));
		on.spores = true;
		on.torchDust = true;
		assertTrue(sporesFrom(scenery, on) > 0);
	}

	/**
	 * WHAT: Runs Caves for FRAME_COUNT frames.
	 * FUNCTION: Sets underground, then spawns and updates each frame, noting every kind alive along the way.
	 * WHY: Shared by caveLifeStaysUnderground(); bats are rare, so the whole run counts.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: every particle kind seen during the run
	 * THROWS: Nothing.
	 */
	private static Set<Particles.Kind> run(boolean underground, boolean on)
	{
		Caves caves = new Caves();
		caves.setUnderground(underground);
		Ambience ambience = new Ambience();
		Particles particles = new Particles(DICE_SEED);
		Set<Particles.Kind> seen = EnumSet.noneOf(Particles.Kind.class);
		for (int i = 0; i < FRAME_COUNT; i++)
		{
			caves.spawn(particles, on, ambience, PLAYER_SPOT, PLAYER_SPOT, FRAME_SECONDS, NORMAL_SIZE);
			particles.getLive().forEach(p -> seen.add(p.kind));
			particles.update(FRAME_SECONDS);
		}
		return seen;
	}

	/**
	 * WHAT: Counts the SPORE specks Scenery makes in SCENERY_FRAMES frames.
	 * FUNCTION: Spawns each frame without updating, so every speck is still there at the end.
	 * WHY: Shared by sporesAndTorchDustNeedTheirSwitches().
	 * PRE: scenery has its spots set.
	 * POST: Nothing changes.
	 * RETURN: how many SPORE particles were made
	 * THROWS: Nothing.
	 */
	private static long sporesFrom(Scenery scenery, Scenery.Switches on)
	{
		Particles particles = new Particles(DICE_SEED);
		for (int i = 0; i < SCENERY_FRAMES; i++)
		{
			scenery.spawn(particles, on, FRAME_SECONDS, NORMAL_SIZE);
		}
		return particles.getLive().stream().filter(p -> p.kind == Particles.Kind.SPORE).count();
	}
}
