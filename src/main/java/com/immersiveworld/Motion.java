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
 * WHAT: Small maths helpers that make movement look smooth instead of robotic.
 * FUNCTION: Every animation has a progress number that goes from 0 (just started) to 1 (finished). The methods here
 * take that number and bend it into a nicer curve: smooth() eases in and out, and easeOut() starts fast and slows down.
 * WHY: Things in the real world never start or stop instantly. A dust puff swells and settles; a splash shoots out
 * fast and then drifts. Keeping that maths in one place means every puff, ripple and footprint moves the same
 * believable way, at any frame rate, and it can all be tested without a game client.
 * PRE: Not applicable. Everything here works on plain numbers and never touches the game.
 * POST: Not applicable. The class holds no state at all.
 * RETURN: Not applicable.
 * THROWS: Nothing.
 */
final class Motion
{
	/** smooth() is SMOOTHSTEP_SQUARE * x^2 - SMOOTHSTEP_CUBE * x^3: flat at 0 and 1, and ending exactly at 1. */
	static final double SMOOTHSTEP_SQUARE = 3;
	static final double SMOOTHSTEP_CUBE = 2;

	/**
	 * WHAT: A private constructor, so nobody makes a Motion object.
	 * FUNCTION: It's empty on purpose; the class only has static helpers.
	 * WHY: There's nothing to create, only easing maths to call.
	 * PRE: None.
	 * POST: Nothing changes; this is never called.
	 * RETURN: Nothing (a constructor).
	 * THROWS: Nothing.
	 */
	private Motion()
	{
	}

	/**
	 * WHAT: Keeps a number between 0 and 1.
	 * FUNCTION: Math.max(0, Math.min(1, x)) first caps x at 1, then lifts it to at least 0, so 1.05 becomes 1 and
	 * -0.2 becomes 0.
	 * WHY: Animation progress is measured from 0 (just started) to 1 (finished). Timers can run a little past the
	 * end between frames, and a ripple at 1.05 would overshoot its target and jump. Clamping first keeps every curve
	 * inside its start and end.
	 * PRE: x can be any number, even negative or huge (NaN, which never happens here, comes back as NaN).
	 * POST: Nothing changes.
	 * RETURN: the number, limited to 0..1
	 * THROWS: Nothing.
	 */
	static double clamp(double x)
	{
		return Math.max(0, Math.min(1, x));
	}

	/**
	 * WHAT: Turns straight-line progress into one that eases in and out.
	 * FUNCTION: After clamping, x * x * (SMOOTHSTEP_SQUARE - SMOOTHSTEP_CUBE * x) is the classic "smoothstep"
	 * curve. It barely moves near 0, speeds up through the middle, and slows down again near 1, like a car pulling
	 * away and parking.
	 * WHY: This is the default motion for anything that slides, grows or fades, such as a ripple spreading or a
	 * footprint fading. Moving at a constant speed looks robotic; easing at both ends looks natural.
	 * PRE: x is the progress. It is clamped first, so any number is safe.
	 * POST: Nothing changes.
	 * RETURN: the eased progress, 0..1
	 * THROWS: Nothing.
	 */
	static double smooth(double x)
	{
		x = clamp(x);
		return x * x * (SMOOTHSTEP_SQUARE - SMOOTHSTEP_CUBE * x);
	}

	/**
	 * WHAT: Progress that starts fast and slows to a stop.
	 * FUNCTION: 1 - (1 - x) * (1 - x) * (1 - x) flips a slow-starting curve around, so most of the movement happens
	 * early and it gently coasts to a stop at the end.
	 * WHY: Bursts of dust, grains and droplets leave their source quickly and then lose speed in the air.
	 * Using ease-out for them makes a burst look like a burst instead of a slow drift.
	 * PRE: x is the progress. It is clamped first, so any number is safe.
	 * POST: Nothing changes.
	 * RETURN: the eased progress, 0..1
	 * THROWS: Nothing.
	 */
	static double easeOut(double x)
	{
		x = clamp(x);
		return 1 - (1 - x) * (1 - x) * (1 - x);
	}
}
