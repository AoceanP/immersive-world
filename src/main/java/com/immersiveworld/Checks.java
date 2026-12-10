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

/**
 * WHAT: Small argument checks shared by the whole plugin, each with a clear message.
 * FUNCTION: Every check works the same way:
 * 1. You pass in the value, any limits it needs, and a short name for the value ("amount", "radius", "life").
 * 2. If the value is fine, you get the same value straight back, so a check fits inside an assignment:
 *    Spray spray = Checks.notNull(sprayFor(kind), "spray");
 * 3. If it isn't, it throws with a message that names the value, says what was expected, and shows what arrived,
 *    for example "radius must be at least 0, not -1".
 * The decimal check also refuses NaN and infinity, which would otherwise slip through a plain "<" comparison and
 * quietly break the maths further down.
 * WHY: Troubleshooting. A visual plugin rarely crashes; it just shows the wrong thing, or nothing. A check at the
 * front door of a method turns "the effect silently vanished" into one debug log line that names the bad value.
 * The throw never reaches the player: game events run inside the plugin's safely() wrapper, and drawing runs
 * inside each overlay's guardedDraw(). Both catch it, log it at debug level with the message and carry on.
 * PRE: Not applicable. Holds no state, so it's safe from any thread.
 * POST: Not applicable.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class Checks
{
	/**
	 * WHAT: A private constructor, so nobody makes a Checks object.
	 * FUNCTION: It's empty on purpose; the class only has static helpers.
	 * WHY: There's nothing to create, only checks to call.
	 * PRE: None.
	 * POST: Nothing changes; this is never called.
	 * RETURN: Nothing (a constructor).
	 * THROWS: Nothing.
	 */
	private Checks()
	{
	}

	/**
	 * WHAT: Makes sure a value isn't null.
	 * FUNCTION: It hands value straight back, or throws if it's null. The message is only built when it fails, so
	 * the check costs almost nothing on the normal path.
	 * WHY: A null caught at the front door says exactly which argument was missing. Left alone, it would fail a few
	 * lines later with a bare NullPointerException that doesn't say what was null.
	 * PRE: name is a short name for the value, for the message.
	 * POST: Nothing changes.
	 * RETURN: value, unchanged
	 * THROWS: NullPointerException if value is null, with a message like "kind can't be null".
	 */
	static <T> T notNull(T value, String name)
	{
		if (value == null)
		{
			throw new NullPointerException(name + " can't be null");
		}
		return value;
	}

	/**
	 * WHAT: Makes sure a whole number is at least a minimum.
	 * FUNCTION: It hands value straight back if value >= min, and throws otherwise.
	 * WHY: A particle count below its minimum is a bug. Reporting it is better than drawing nothing.
	 * PRE: name is a short name for the value, for the message.
	 * POST: Nothing changes.
	 * RETURN: value, unchanged
	 * THROWS: IllegalArgumentException if value is below min, e.g. "radius must be at least 0, not -1".
	 */
	static int atLeast(int value, int min, String name)
	{
		if (value < min)
		{
			throw new IllegalArgumentException(name + " must be at least " + min + ", not " + value);
		}
		return value;
	}

	/**
	 * WHAT: Makes sure a decimal number is a real number and strictly above a floor.
	 * FUNCTION: It hands value straight back if it's finite and value > floor, and throws otherwise. The !(value >
	 * floor) form refuses NaN as well.
	 * WHY: Some values must never be zero, such as the Particle density (0 would quietly draw nothing at all) or a
	 * particle's life, which other numbers are divided by.
	 * PRE: name is a short name for the value, for the message.
	 * POST: Nothing changes.
	 * RETURN: value, unchanged
	 * THROWS: IllegalArgumentException if value is NaN, infinite, or not above floor.
	 */
	static double above(double value, double floor, String name)
	{
		if (!(value > floor) || Double.isInfinite(value))
		{
			throw new IllegalArgumentException(name + " must be a number above " + floor + ", not " + value);
		}
		return value;
	}
}
