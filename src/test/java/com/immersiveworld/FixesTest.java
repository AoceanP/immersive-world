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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

/**
 * WHAT: Tests the pure checks behind the 1.0.2 fixes: climbing and hiding behind walls.
 * FUNCTION: Checks which moves and animations count as climbing, and when something counts as behind a wall.
 * WHY: Climbing shouldn't puff arrival dust, and effects right beside a wall shouldn't flicker out.
 * PRE: None; no client is needed.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class FixesTest
{
	/** A spot's distance from the camera in the tests, in local units (ten tiles). */
	private static final double SPOT_DEPTH = 10 * Ground.TILE_SIZE;
	/** A spot on the map for the climbing tests (Lumbridge). */
	private static final int TOWN_X = 3222;
	private static final int TOWN_Y = 3218;
	/** How far a teleport moves you in the tests, in tiles. */
	private static final int FAR_TILES = 300;
	/** An animation that isn't climbing (none). */
	private static final int UNRELATED_ANIMATION = -1;

	/**
	 * WHAT: Stairs and ladders are climbs; teleports aren't.
	 * FUNCTION: Checks a floor change in place, one CLIMB_REACH_TILES over, one a tile past that, one far away, a
	 * same-floor move and missing spots, then the two ladder animations and an unrelated one.
	 * WHY: Only a climb should hide the arrival dust.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void climbsAreToldFromTeleports()
	{
		WorldPoint downstairs = new WorldPoint(TOWN_X, TOWN_Y, 0);
		assertTrue(Footsteps.isFloorStep(downstairs, new WorldPoint(TOWN_X, TOWN_Y, 1)));
		assertTrue(Footsteps.isFloorStep(downstairs, new WorldPoint(TOWN_X + Footsteps.CLIMB_REACH_TILES, TOWN_Y, 1)));
		assertFalse(Footsteps.isFloorStep(downstairs, new WorldPoint(TOWN_X + FAR_TILES, TOWN_Y, 1)));
		assertFalse(Footsteps.isFloorStep(downstairs, new WorldPoint(TOWN_X + 1, TOWN_Y, 0)));
		assertFalse(Footsteps.isFloorStep(downstairs,
			new WorldPoint(TOWN_X + Footsteps.CLIMB_REACH_TILES + 1, TOWN_Y, 1)));
		assertFalse(Footsteps.isFloorStep(null, downstairs));
		assertFalse(Footsteps.isFloorStep(downstairs, null));
		assertTrue(Footsteps.isClimbAnimation(Footsteps.LADDER_UP_ANIMATION));
		assertTrue(Footsteps.isClimbAnimation(Footsteps.LADDER_DOWN_ANIMATION));
		assertFalse(Footsteps.isClimbAnimation(UNRELATED_ANIMATION));
	}

	/**
	 * WHAT: Only a wall clearly nearer the camera hides a spot.
	 * FUNCTION: Checks a wall a tile nearer, one half of DEPTH_MARGIN nearer, and one farther away.
	 * WHY: Effects on your side of a wall must stay visible.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void onlyNearerWallsHide()
	{
		assertTrue(Occlusion.isBehind(SPOT_DEPTH, SPOT_DEPTH - Ground.TILE_SIZE));
		assertFalse(Occlusion.isBehind(SPOT_DEPTH, SPOT_DEPTH - Occlusion.DEPTH_MARGIN / 2));
		assertFalse(Occlusion.isBehind(SPOT_DEPTH, SPOT_DEPTH + Ground.TILE_SIZE));
	}
}
