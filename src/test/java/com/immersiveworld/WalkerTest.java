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
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/**
 * WHAT: Tests for Walker: step spacing, feet, running, teleports and arrivals.
 * FUNCTION: Feeds positions frame by frame, as the game would, and checks what comes out.
 * WHY: Every footstep effect hangs off these steps; too many and it's noisy, too few and it's dead.
 * PRE: None.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class WalkerTest
{
	/** A frame at 50 frames a second, in seconds. */
	private static final double FRAME_SECONDS = 0.02;
	/** Walking speed, in local units per second (one tile every 0.6 seconds). */
	private static final double WALKING_SPEED = 213;
	/** Running speed, in local units per second. */
	private static final double RUNNING_SPEED = 427;
	/** How many frames to walk in the tests: two seconds. */
	private static final int FRAME_COUNT = 100;
	/** A start spot in the middle of a scene, in local units. */
	private static final double START_SPOT = 6400;

	/**
	 * WHAT: The first position only records; nothing plays.
	 * FUNCTION: One update, then a still one.
	 * WHY: Logging in or loading shouldn't make a step out of nowhere.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void firstPositionIsQuiet()
	{
		Walker walker = new Walker();
		assertNull(walker.update(START_SPOT, START_SPOT, FRAME_SECONDS));
		assertNull(walker.update(START_SPOT, START_SPOT, FRAME_SECONDS));
	}

	/**
	 * WHAT: Walking makes a step every STEP_UNITS, on alternating feet, not running.
	 * FUNCTION: Walks east for FRAME_COUNT frames and counts steps, checking feet alternate and the heading is east.
	 * WHY: Steps should match distance walked, whatever the frame rate.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void walkingStepsByDistance()
	{
		Walker walker = new Walker();
		walker.update(START_SPOT, START_SPOT, FRAME_SECONDS);
		int steps = 0;
		Boolean lastFoot = null;
		for (int i = 1; i <= FRAME_COUNT; i++)
		{
			Walker.Step step = walker.update(START_SPOT + WALKING_SPEED * FRAME_SECONDS * i, START_SPOT, FRAME_SECONDS);
			if (step != null)
			{
				steps++;
				assertEquals(Walker.Type.STEP, step.type);
				assertEquals(0, step.heading, 1e-9);
				assertFalse("Walking isn't running", step.running);
				if (lastFoot != null)
				{
					assertNotEquals("Feet alternate", lastFoot, step.left);
				}
				lastFoot = step.left;
			}
		}
		int expected = (int) (WALKING_SPEED * FRAME_SECONDS * FRAME_COUNT / Walker.STEP_UNITS);
		assertEquals(expected, steps);
	}

	/**
	 * WHAT: Running speed is noticed.
	 * FUNCTION: Runs for FRAME_COUNT frames and checks the last step is a running one.
	 * WHY: Running kicks up more.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void runningIsNoticed()
	{
		Walker walker = new Walker();
		walker.update(START_SPOT, START_SPOT, FRAME_SECONDS);
		Walker.Step last = null;
		for (int i = 1; i <= FRAME_COUNT; i++)
		{
			Walker.Step step = walker.update(START_SPOT, START_SPOT + RUNNING_SPEED * FRAME_SECONDS * i, FRAME_SECONDS);
			last = step == null ? last : step;
		}
		assertNotNull(last);
		assertTrue(last.running);
		assertTrue(walker.isRunning());
	}

	/**
	 * WHAT: A big jump is an arrival, and so is the first spot after expectArrival().
	 * FUNCTION: Jumps TELEPORT_UNITS in one frame, then resets with expectArrival() and gives a new spot.
	 * WHY: Teleports land with a puff instead of a footstep.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void teleportsAreArrivals()
	{
		Walker walker = new Walker();
		walker.update(START_SPOT, START_SPOT, FRAME_SECONDS);
		Walker.Step jump = walker.update(START_SPOT + Walker.TELEPORT_UNITS, START_SPOT, FRAME_SECONDS);
		assertNotNull(jump);
		assertEquals(Walker.Type.ARRIVAL, jump.type);
		walker.expectArrival();
		Walker.Step landed = walker.update(START_SPOT, START_SPOT, FRAME_SECONDS);
		assertNotNull(landed);
		assertEquals(Walker.Type.ARRIVAL, landed.type);
		assertNull("Only once", walker.update(START_SPOT, START_SPOT, FRAME_SECONDS));
	}

	/**
	 * WHAT: A long frame makes at most one step.
	 * FUNCTION: Moves just under a teleport in one frame.
	 * WHY: A hitch shouldn't fire a burst of steps at once.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void longFramesStepOnce()
	{
		Walker walker = new Walker();
		walker.update(START_SPOT, START_SPOT, FRAME_SECONDS);
		Walker.Step step = walker.update(START_SPOT + Walker.TELEPORT_UNITS - 1, START_SPOT, 1);
		assertNotNull(step);
		assertEquals(Walker.Type.STEP, step.type);
	}
}
