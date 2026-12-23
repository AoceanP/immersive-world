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

import com.immersiveworld.kit.core.Motion;
import java.awt.Color;

/**
 * WHAT: Small helpers for packed 0xRRGGBB colours: turning one into a Color at an alpha, mixing two, and shading.
 * FUNCTION: colour() splits the channels out and scales the alpha from 0 to 1 into 0 to 255; blend() mixes each
 * channel on its own; shade() scales each channel by a factor, as light falling on a face does.
 * WHY: Every overlay in the Immersive plugins kept its own copy of these few lines. A colour that ages (an ember
 * cooling, smoke thinning) needs blend() every frame, so it has to be cheap and exactly the same everywhere.
 * PRE: None.
 * POST: Not applicable.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
public final class Colours
{
	/** How far the alpha byte sits from the bottom of a packed ARGB colour. */
	public static final int ALPHA_SHIFT = 24;
	/** How far the red byte sits from the bottom of a packed colour. */
	public static final int RED_SHIFT = 16;
	/** How far the green byte sits from the bottom of a packed colour. */
	public static final int GREEN_SHIFT = 8;
	/** One 8-bit channel. */
	public static final int CHANNEL_MASK = 0xFF;
	/** A fully solid alpha, as a byte. */
	public static final int OPAQUE_ALPHA = 255;
	/** Pure white, 0xRRGGBB. */
	public static final int WHITE_RGB = 0xFFFFFF;

	/**
	 * WHAT: Not used: the class only holds static helpers.
	 * FUNCTION: Private, so nobody makes one.
	 * WHY: Keeps the class a plain toolbox.
	 * PRE: None.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	private Colours()
	{
	}

	/**
	 * WHAT: A packed colour as a Color at an alpha.
	 * FUNCTION: Splits out red, green and blue, clamps alpha to 0..1 and scales it to 0..255, rounding.
	 * WHY: Graphics2D wants a Color; the effects keep colours packed so they're cheap to store and mix.
	 * PRE: rgb is 0xRRGGBB (any top byte is ignored). alpha may be anything; NaN counts as 0.
	 * POST: Nothing changes.
	 * RETURN: the Color
	 * THROWS: Nothing.
	 */
	public static Color colour(int rgb, double alpha)
	{
		double strength = alpha > 0 ? Motion.clamp(alpha) : 0;
		return new Color((rgb >> RED_SHIFT) & CHANNEL_MASK, (rgb >> GREEN_SHIFT) & CHANNEL_MASK, rgb & CHANNEL_MASK,
			(int) Math.round(OPAQUE_ALPHA * strength));
	}

	/**
	 * WHAT: A colour part way between two others.
	 * FUNCTION: Mixes each channel, from all of from at t = 0 to all of to at t = 1 (t is clamped; NaN counts as 0).
	 * WHY: Lights turn white at the heart, and particles change colour as they age.
	 * PRE: Colours are 0xRRGGBB.
	 * POST: Nothing changes.
	 * RETURN: the mixed colour, 0xRRGGBB
	 * THROWS: Nothing.
	 */
	public static int blend(int from, int to, double t)
	{
		double mix = t > 0 ? Motion.clamp(t) : 0;
		int red = channel(from >> RED_SHIFT, to >> RED_SHIFT, mix);
		int green = channel(from >> GREEN_SHIFT, to >> GREEN_SHIFT, mix);
		int blue = channel(from, to, mix);
		return red << RED_SHIFT | green << GREEN_SHIFT | blue;
	}

	/**
	 * WHAT: A colour made lighter or darker by a factor, as light falling on a face does.
	 * FUNCTION: Multiplies each channel by factor, rounding, and keeps it within 0 to 255. NaN or below 0 counts
	 * as 0 (black).
	 * WHY: A chip or a coin turning over is lit more when it faces up; a factor of 0.7 to 1.2 gives it shape.
	 * PRE: rgb is 0xRRGGBB.
	 * POST: Nothing changes.
	 * RETURN: the shaded colour, 0xRRGGBB
	 * THROWS: Nothing.
	 */
	public static int shade(int rgb, double factor)
	{
		double k = factor > 0 ? factor : 0;
		int red = scaled(rgb >> RED_SHIFT, k);
		int green = scaled(rgb >> GREEN_SHIFT, k);
		int blue = scaled(rgb, k);
		return red << RED_SHIFT | green << GREEN_SHIFT | blue;
	}

	/**
	 * WHAT: One 8-bit channel multiplied by a factor.
	 * FUNCTION: Keeps the low eight bits, multiplies, rounds, and caps the result at OPAQUE_ALPHA (255).
	 * WHY: Keeps shade() short.
	 * PRE: k is 0 or more.
	 * POST: Nothing changes.
	 * RETURN: 0 to 255
	 * THROWS: Nothing.
	 */
	private static int scaled(int channel, double k)
	{
		return (int) Math.min(OPAQUE_ALPHA, Math.round((channel & CHANNEL_MASK) * k));
	}

	/**
	 * WHAT: One 8-bit channel part way between two others.
	 * FUNCTION: Keeps the low eight bits of each and mixes them, rounding.
	 * WHY: Keeps blend() short.
	 * PRE: mix is 0 to 1.
	 * POST: Nothing changes.
	 * RETURN: 0 to 255
	 * THROWS: Nothing.
	 */
	private static int channel(int from, int to, double mix)
	{
		int a = from & CHANNEL_MASK;
		int b = to & CHANNEL_MASK;
		return (int) Math.round(a + (b - a) * mix);
	}
}
