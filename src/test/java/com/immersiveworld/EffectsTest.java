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
import org.junit.Test;

/**
 * WHAT: Tests for Effects, Marks and Particles together: what each ground does, footprints, ripples and caps.
 * FUNCTION: Plays steps and arrivals on every ground into fresh particles and marks and checks what appears.
 * WHY: These are the recipes players see; each ground must do its own thing and nothing may pile up without end.
 * PRE: None.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class EffectsTest
{
	/** The dice seed, so every run sprays the same. */
	private static final long DICE_SEED = 3;
	/** The Particle density at 100%. */
	private static final double NORMAL_SIZE = 1;
	/** Footprints on, for ten seconds. */
	private static final double PRINT_SECONDS = 10;
	/** Where steps land, in local units. */
	private static final double STEP_SPOT = 640;
	/** Enough steps to overfill the marks. */
	private static final int MANY_STEPS = Marks.MAX_MARKS * 2;
	/** Seconds to wait past every effect's life. */
	private static final double LONG_WAIT = 40;
	/** One update step, in seconds. */
	private static final double TICK_SECONDS = 0.1;

	/**
	 * WHAT: Each ground makes its own particles and marks.
	 * FUNCTION: Plays one walking step on each kind and checks particle kinds and marks.
	 * WHY: The main effect: grass flecks, sand prints, snow powder and splashes.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void eachGroundHasItsOwnStep()
	{
		assertStep(Surface.Kind.GRASS, Particles.Kind.FLECK, 0);
		assertStep(Surface.Kind.SAND, Particles.Kind.GRAIN, 1);
		assertStep(Surface.Kind.DIRT, Particles.Kind.DUST, 0);
		assertStep(Surface.Kind.SNOW, Particles.Kind.POWDER, 1);
		assertStep(Surface.Kind.STONE, Particles.Kind.GRIT, 0);
		assertStep(Surface.Kind.WATER, Particles.Kind.DROPLET, 1);
		Particles particles = new Particles(DICE_SEED);
		Marks marks = new Marks();
		Effects.step(particles, marks, Surface.Kind.NONE, step(false), NORMAL_SIZE, PRINT_SECONDS, true);
		Effects.step(particles, marks, Surface.Kind.LAVA, step(false), NORMAL_SIZE, PRINT_SECONDS, true);
		Effects.step(particles, marks, Surface.Kind.WOOD, step(false), NORMAL_SIZE, PRINT_SECONDS, true);
		assertEquals("Carpet, lava and walking on wood stay quiet", 0, particles.getLive().size());
		assertEquals(0, marks.getLive().size());
	}

	/**
	 * WHAT: Running kicks up more than walking.
	 * FUNCTION: Plays a walking and a running step on sand and compares counts.
	 * WHY: Speed should show.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void runningKicksUpMore()
	{
		Particles walking = new Particles(DICE_SEED);
		Particles running = new Particles(DICE_SEED);
		Effects.step(walking, new Marks(), Surface.Kind.SAND, step(false), NORMAL_SIZE, 0, true);
		Effects.step(running, new Marks(), Surface.Kind.SAND, step(true), NORMAL_SIZE, 0, true);
		assertTrue(running.getLive().size() > walking.getLive().size());
	}

	/**
	 * WHAT: With puffs off, footprints and ripples stay; with footprints off, none are pressed.
	 * FUNCTION: Steps on snow and water with puffs off, then on sand with footprints off.
	 * WHY: Each switch must only turn off its own thing.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void switchesAreSeparate()
	{
		Particles particles = new Particles(DICE_SEED);
		Marks marks = new Marks();
		Effects.step(particles, marks, Surface.Kind.SNOW, step(false), NORMAL_SIZE, PRINT_SECONDS, false);
		Effects.step(particles, marks, Surface.Kind.WATER, step(false), NORMAL_SIZE, PRINT_SECONDS, false);
		assertEquals(0, particles.getLive().size());
		assertEquals(Marks.Kind.FOOTPRINT, marks.getLive().get(0).kind);
		assertEquals(Marks.Kind.RIPPLE, marks.getLive().get(1).kind);
		Marks none = new Marks();
		Effects.step(particles, none, Surface.Kind.SAND, step(false), NORMAL_SIZE, 0, true);
		assertEquals(0, none.getLive().size());
	}

	/**
	 * WHAT: Arrivals throw up a ring, and water arrivals ripple.
	 * FUNCTION: Plays an arrival on grass and on water.
	 * WHY: Teleports should land with a puff of the ground.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void arrivalsPuff()
	{
		Particles particles = new Particles(DICE_SEED);
		Marks marks = new Marks();
		Effects.arrival(particles, marks, Surface.Kind.GRASS, STEP_SPOT, STEP_SPOT, NORMAL_SIZE);
		assertTrue(particles.getLive().size() >= Effects.ARRIVAL_DUSTS);
		Effects.arrival(particles, marks, Surface.Kind.WATER, STEP_SPOT, STEP_SPOT, NORMAL_SIZE);
		assertEquals(Effects.ARRIVAL_RIPPLES, marks.getLive().size());
	}

	/**
	 * WHAT: Marks are capped and everything fades away.
	 * FUNCTION: Presses MANY_STEPS footprints and checks the cap, then waits LONG_WAIT and checks marks and
	 * particles are gone.
	 * WHY: A long walk through snow must never pile up without end.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void everythingIsCappedAndFades()
	{
		Particles particles = new Particles(DICE_SEED);
		Marks marks = new Marks();
		for (int i = 0; i < MANY_STEPS; i++)
		{
			Effects.step(particles, marks, Surface.Kind.SNOW, step(i % 2 == 0), NORMAL_SIZE, PRINT_SECONDS, true);
		}
		assertEquals(Marks.MAX_MARKS, marks.getLive().size());
		assertTrue(particles.getLive().size() <= Particles.MAX_PARTICLES);
		for (double t = 0; t < LONG_WAIT; t += TICK_SECONDS)
		{
			particles.update(TICK_SECONDS);
			marks.update(TICK_SECONDS);
		}
		assertEquals(0, marks.getLive().size());
		assertEquals(0, particles.getLive().size());
	}

	/**
	 * WHAT: Checks one ground's step.
	 * FUNCTION: Plays a walking step and checks the expected particle kind appears and the mark count.
	 * WHY: Keeps eachGroundHasItsOwnStep() short.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	private static void assertStep(Surface.Kind ground, Particles.Kind expected, int marksExpected)
	{
		Particles particles = new Particles(DICE_SEED);
		Marks marks = new Marks();
		Effects.step(particles, marks, ground, step(false), NORMAL_SIZE, PRINT_SECONDS, true);
		boolean found = particles.getLive().stream().anyMatch(p -> p.kind == expected);
		assertTrue(ground + " makes " + expected, found);
		assertEquals(ground + " marks", marksExpected, marks.getLive().size());
	}

	/**
	 * WHAT: A step heading east from STEP_SPOT.
	 * FUNCTION: Builds a Walker.Step.
	 * WHY: Keeps the tests short.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the step
	 * THROWS: Nothing.
	 */
	private static Walker.Step step(boolean running)
	{
		return new Walker.Step(Walker.Type.STEP, STEP_SPOT, STEP_SPOT, 0, true, running);
	}
}
