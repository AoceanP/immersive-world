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

import java.util.EnumSet;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import net.runelite.api.WorldType;
import org.junit.Test;

/**
 * WHAT: Tests for PvpGuard's PvP area rule.
 * FUNCTION: Checks isPvpArea() on ordinary worlds, in the Wilderness, and on every PvP world type, with plain values
 * and no game client.
 * WHY: The rule decides when effects on other players are skipped; a world type missed here would leave them on
 * where the Plugin Hub asked for them to be off.
 * PRE: None.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: Nothing.
 */
public class PvpGuardTest
{
	/** The INSIDE_WILDERNESS varbit's value outside the Wilderness. */
	private static final int OUTSIDE_WILDERNESS = 0;
	/** How many world types count as PvP: PvP, Deadman, high-risk, PvP Arena, Last Man Standing and Bounty. */
	private static final int PVP_TYPE_COUNT = 6;

	/**
	 * WHAT: Ordinary worlds aren't PvP areas, whatever else they are.
	 * FUNCTION: No types, null types, and members, skill total, seasonal and beta worlds, all outside the Wilderness.
	 * WHY: Effects on others must stay on everywhere PvP isn't possible.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError if an ordinary world counts as PvP.
	 */
	@Test
	public void ordinaryWorldsAreNotPvpAreas()
	{
		assertFalse(PvpGuard.isPvpArea(EnumSet.noneOf(WorldType.class), OUTSIDE_WILDERNESS));
		assertFalse(PvpGuard.isPvpArea(null, OUTSIDE_WILDERNESS));
		assertFalse(PvpGuard.isPvpArea(EnumSet.of(WorldType.MEMBERS, WorldType.SKILL_TOTAL, WorldType.SEASONAL,
			WorldType.BETA_WORLD), OUTSIDE_WILDERNESS));
	}

	/**
	 * WHAT: The Wilderness is a PvP area on any world.
	 * FUNCTION: An ordinary world, and a null world type, with the Wilderness varbit set.
	 * WHY: Most PvP happens in the Wilderness on ordinary worlds.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError if the Wilderness doesn't count.
	 */
	@Test
	public void wildernessIsAPvpArea()
	{
		assertTrue(PvpGuard.isPvpArea(EnumSet.of(WorldType.MEMBERS), PvpGuard.IN_WILDERNESS_VALUE));
		assertTrue(PvpGuard.isPvpArea(null, PvpGuard.IN_WILDERNESS_VALUE));
	}

	/**
	 * WHAT: Every PvP world type is a PvP area everywhere on it, alone or mixed with other types.
	 * FUNCTION: Checks that the list holds exactly six, then checks each of them outside the Wilderness, on its own
	 * and with MEMBERS added.
	 * WHY: On these worlds other players can attack you outside the Wilderness too.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError if a PvP world type is missed.
	 */
	@Test
	public void everyPvpWorldTypeIsAPvpArea()
	{
		assertEquals(PVP_TYPE_COUNT, PvpGuard.PVP_WORLD_TYPES.size());
		for (WorldType type : EnumSet.of(WorldType.PVP, WorldType.DEADMAN, WorldType.HIGH_RISK, WorldType.PVP_ARENA,
			WorldType.LAST_MAN_STANDING, WorldType.BOUNTY))
		{
			assertTrue(type.name(), PvpGuard.isPvpArea(EnumSet.of(type), OUTSIDE_WILDERNESS));
			assertTrue(type.name(), PvpGuard.isPvpArea(EnumSet.of(type, WorldType.MEMBERS), OUTSIDE_WILDERNESS));
		}
	}
}
