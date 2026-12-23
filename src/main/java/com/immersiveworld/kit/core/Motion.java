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
package com.immersiveworld.kit.core;

/**
 * WHAT: Small maths helpers that make movement look smooth instead of robotic.
 * FUNCTION: Every animation has a progress number that goes from 0 (just started) to 1 (finished). The methods here
 * take that number and bend it into a nicer curve: smooth() eases in and out, and easeOut() starts fast and slows
 * down. lerp() then turns the curved progress into an actual value between two others.
 * WHY: Things in the real world never start or stop instantly. A log tossed onto a pile speeds up, slows down and
 * bounces; a spark shoots out fast and then drifts. Keeping that maths in one place means every prop and particle
 * moves the same believable way, at any frame rate, and it can all be tested without a game client.
 * PRE: Not applicable. Everything here works on plain numbers and never touches the game.
 * POST: Not applicable. The class holds no state at all.
 * RETURN: Not applicable.
 * THROWS: Nothing.
 */
public final class Motion
{
	/** smooth() is SMOOTHSTEP_SQUARE * x^2 - SMOOTHSTEP_CUBE * x^3; this coefficient shapes the slow start. */
	public static final double SMOOTHSTEP_SQUARE = 3;
	/** The x^3 coefficient in smooth(), which flattens the curve again at 1 so it ends exactly at 1. */
	public static final double SMOOTHSTEP_CUBE = 2;

	/**
	 * WHAT: A private constructor, so nobody makes a Motion object.
	 * FUNCTION: It's empty on purpose. Motion only has static helpers, so it never needs to be created.
	 * WHY: There's nothing to hold, so creating one would be a mistake.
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
	 * -0.2 becomes 0. NaN passes through unchanged, so callers that might see NaN check for it first.
	 * WHY: Animation progress is measured from 0 (just started) to 1 (finished). Timers can run a little past the
	 * end between frames, and a prop at 1.05 would overshoot its target and jump. Clamping first keeps every curve
	 * inside its start and end.
	 * PRE: x is any number other than NaN.
	 * POST: Nothing changes.
	 * RETURN: the number, limited to 0..1
	 * THROWS: Nothing.
	 */
	public static double clamp(double x)
	{
		return Math.max(0, Math.min(1, x));
	}

	/**
	 * WHAT: Turns straight-line progress into one that eases in and out.
	 * FUNCTION: After clamping, x * x * (SMOOTHSTEP_SQUARE - SMOOTHSTEP_CUBE * x) is the classic "smoothstep"
	 * curve. It barely moves near 0, speeds up through the middle, and slows down again near 1.
	 * WHY: This is the default motion for anything that slides, grows or fades. Moving at a constant speed looks
	 * robotic; easing at both ends looks natural.
	 * PRE: x is the progress. It is clamped first, so any number but NaN is safe.
	 * POST: Nothing changes.
	 * RETURN: the eased progress, 0..1
	 * THROWS: Nothing.
	 */
	public static double smooth(double x)
	{
		double u = clamp(x);
		return u * u * (SMOOTHSTEP_SQUARE - SMOOTHSTEP_CUBE * u);
	}

	/**
	 * WHAT: Progress that starts fast and slows to a stop.
	 * FUNCTION: 1 - (1 - x)^3 flips a slow-starting curve around, so most of the movement happens early and it
	 * gently coasts to a stop at the end.
	 * WHY: Bursts of sparks, chips and droplets leave their source quickly and then lose speed in the air. Using
	 * ease-out for them makes a burst look like a burst instead of a slow drift.
	 * PRE: x is the progress. It is clamped first, so any number but NaN is safe.
	 * POST: Nothing changes.
	 * RETURN: the eased progress, 0..1
	 * THROWS: Nothing.
	 */
	public static double easeOut(double x)
	{
		double rest = 1 - clamp(x);
		return 1 - rest * rest * rest;
	}

	/**
	 * WHAT: Finds the point a fraction of the way from a to b.
	 * FUNCTION: a + (b - a) * u starts at a and moves the fraction u of the way to b. At u = 0 it's a, at 1 it's
	 * b, and at 0.5 it lands exactly halfway between them.
	 * WHY: This is how every position along a path is worked out: start point, end point, and how far along it is,
	 * usually after one of the easing curves above has shaped the progress.
	 * PRE: None. u is normally 0..1, but it is not clamped, so the caller decides.
	 * POST: Nothing changes.
	 * RETURN: a + (b - a) * u
	 * THROWS: Nothing.
	 */
	public static double lerp(double a, double b, double u)
	{
		return a + (b - a) * u;
	}
}
