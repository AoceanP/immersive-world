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
package com.immersiveworld.kit.paint;

import com.immersiveworld.kit.core.Checks;
import com.immersiveworld.kit.core.Motion;

/**
 * WHAT: How strongly a particle shows over its life: quick fade in, gentle fade out, a swell, or a flash.
 * FUNCTION: Each method takes life as progress from 0 (born) to 1 (gone) and returns a strength from 0 to 1 (a
 * life of NaN gives NaN, which the painter treats as nothing to draw).
 * fade() fades in over the first part and out over the last; swell() rises and falls like a breath; hold() stays
 * full, then eases out; flash() rises quickly to full at FLASH_PEAK of the life, then fades smoothly away.
 * WHY: Every overlay had the same curves with its own numbers. With them here, the look is the same in every
 * plugin, and a plugin that wants other timings passes its own.
 * PRE: None.
 * POST: Not applicable.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
public final class Fades
{
	/** The largest decimal below 1: a timing must stop short of the end of the life. */
	public static final double LAST_BELOW_ONE = Math.nextDown(1.0);
	/** Where in its life a flash() is brightest. */
	public static final double FLASH_PEAK = 0.25;

	/**
	 * WHAT: Not used: the class only holds static helpers.
	 * FUNCTION: Private, so nobody makes one.
	 * WHY: Keeps the class a plain toolbox.
	 * PRE: None.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	private Fades()
	{
	}

	/**
	 * WHAT: A rise and fall over the whole life, like a breath.
	 * FUNCTION: The sine of life times pi, with life clamped to 0..1.
	 * WHY: Motes, glints and flashes should come up and go away smoothly with no flat part.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: 0 at both ends, 1 halfway
	 * THROWS: Nothing.
	 */
	public static double swell(double life)
	{
		return Math.sin(Motion.clamp(life) * Math.PI);
	}

	/**
	 * WHAT: A fade in, a full middle and a fade out, with the timings given.
	 * FUNCTION: Rises in a straight line from 0 at birth to 1 at fadeIn, stays at 1, then falls in a straight line
	 * from fadeOutFrom to 0 at the end. The result is clamped to 0..1.
	 * WHY: A straight fade in stops a particle popping into being; a long fade out lets it melt away.
	 * PRE: fadeIn is above 0; fadeOutFrom is from fadeIn up to (not including) 1.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: IllegalArgumentException if a timing is outside those ranges or not a real number.
	 */
	public static double fade(double life, double fadeIn, double fadeOutFrom)
	{
		Checks.above(fadeIn, 0, "fadeIn");
		Checks.inRange(fadeOutFrom, fadeIn, LAST_BELOW_ONE, "fadeOutFrom");
		return fadeUnchecked(life, fadeIn, fadeOutFrom);
	}

	/**
	 * WHAT: The fade curve itself, with timings already known to be good.
	 * FUNCTION: Rises from 0 to 1 over fadeIn, holds, then falls to 0 from fadeOutFrom to the end, clamped to 0..1.
	 * WHY: Shared by both fade() forms; only the one taking a plugin's own timings checks them.
	 * PRE: The timings are in the ranges fade() checks.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	private static double fadeUnchecked(double life, double fadeIn, double fadeOutFrom)
	{
		double in = Math.min(1, life / fadeIn);
		double out = life > fadeOutFrom ? 1 - (life - fadeOutFrom) / (1 - fadeOutFrom) : 1;
		return Motion.clamp(in * out);
	}

	/**
	 * WHAT: A flash: up quickly to full, then a long smooth fade.
	 * FUNCTION: Motion.smooth() rising to 1 at FLASH_PEAK of the life, then 1 minus Motion.smooth() of how far the
	 * rest has gone. The life is clamped to 0..1 by smooth().
	 * WHY: A crystal face or a firefly lights up at once and fades slowly, as real light catching does.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	public static double flash(double life)
	{
		if (life < FLASH_PEAK)
		{
			return Motion.smooth(life / FLASH_PEAK);
		}
		return 1 - Motion.smooth((life - FLASH_PEAK) / (1 - FLASH_PEAK));
	}
}
