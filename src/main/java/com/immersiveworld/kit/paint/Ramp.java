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
import java.util.Arrays;

/**
 * WHAT: A colour ramp: the colours something passes through as it ages, such as a spark cooling from white to red.
 * FUNCTION: A list of stops, each a point from 0 to 1 and a colour. The first stop is always at 0. then() hands back
 * a new ramp with one more stop further along; at() blends between the two stops either side of a point.
 * WHY: Sparks, flames, smoke and ink each change colour over their life in a few steps. A ramp says it once,
 * readably, and can be shared by every particle that uses it, since it never changes.
 * PRE: Colours are 0xRRGGBB.
 * POST: Not applicable. A Ramp never changes once made.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
public final class Ramp
{
	/** The most stops one ramp can have. */
	public static final int MAX_STOPS = 8;

	/** Where each stop sits, 0 to 1, rising. */
	private final double[] points;
	/** Each stop's colour, 0xRRGGBB. */
	private final int[] colours;

	/**
	 * WHAT: A ramp with one colour, at 0.
	 * FUNCTION: Stores the single stop; add more with then().
	 * WHY: Every ramp starts somewhere; a ramp of one stop is a plain colour.
	 * PRE: rgb is 0xRRGGBB.
	 * POST: The ramp has one stop.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	public Ramp(int rgb)
	{
		this(new double[1], singleColour(rgb));
	}

	/**
	 * WHAT: A ramp from stops already checked.
	 * FUNCTION: Keeps both arrays as they are.
	 * WHY: then() builds each longer ramp this way.
	 * PRE: The arrays are the same length, points rise from 0, and nothing else holds them.
	 * POST: The ramp is ready.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	private Ramp(double[] points, int[] colours)
	{
		this.points = points;
		this.colours = colours;
	}

	/**
	 * WHAT: A new ramp with one more stop.
	 * FUNCTION: Copies this ramp's stops and adds one at the point given, in the colour given.
	 * WHY: Ramps read as a sentence: new Ramp(white).then(0.5, gold).then(1, red).
	 * PRE: point is above the last stop and no more than 1; the ramp has fewer than MAX_STOPS stops.
	 * POST: This ramp is unchanged.
	 * RETURN: the longer ramp
	 * THROWS: IllegalArgumentException if point isn't above the last stop or is above 1, or the ramp is full.
	 */
	public Ramp then(double point, int rgb)
	{
		Checks.atLeast(MAX_STOPS - points.length, 1, "room for another stop");
		Checks.inRange(point, 0, 1, "point");
		Checks.above(point, points[points.length - 1], "point");
		double[] morePoints = Arrays.copyOf(points, points.length + 1);
		int[] moreColours = Arrays.copyOf(colours, colours.length + 1);
		morePoints[points.length] = point;
		moreColours[colours.length] = rgb;
		return new Ramp(morePoints, moreColours);
	}

	/**
	 * WHAT: The colour at a point along the ramp.
	 * FUNCTION: Clamps the point to 0..1 (NaN counts as 0), finds the two stops either side and blends between them.
	 * Past the last stop it's the last colour.
	 * WHY: A particle's colour at its age: ramp.at(p.progress()).
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the colour, 0xRRGGBB
	 * THROWS: Nothing.
	 */
	public int at(double point)
	{
		double u = point > 0 ? Motion.clamp(point) : 0;
		for (int i = 1; i < points.length; i++)
		{
			if (u <= points[i])
			{
				double share = (u - points[i - 1]) / (points[i] - points[i - 1]);
				return Colours.blend(colours[i - 1], colours[i], share);
			}
		}
		return colours[colours.length - 1];
	}

	/**
	 * WHAT: A one-colour list.
	 * FUNCTION: Makes an array of one and puts the colour in it.
	 * WHY: The public constructor needs it before it can call the private one.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the list
	 * THROWS: Nothing.
	 */
	private static int[] singleColour(int rgb)
	{
		int[] one = new int[1];
		one[0] = rgb;
		return one;
	}
}
