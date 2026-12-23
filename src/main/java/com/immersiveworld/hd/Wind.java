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
package com.immersiveworld.hd;

/**
 * The one wind that blows through every HD effect, in slow gusts. A gust rolls across the land, so near things lean
 * before far ones, and the direction it blows drifts round over a quarter of an hour.
 */
public final class Wind
{
	/** How much of the wind is left in the calm between gusts. */
	static final double CALM_SHARE = 0.2;
	/** The most blown() ever says, at the height of a gust. */
	public static final double MOST_BLOWN = 2.1;
	/** How fast gusts come, in radians per second (one about every seven seconds). */
	private static final double GUST_PACE = 0.85;
	/** How far apart gusts are, in local units per radian. */
	private static final double GUST_LENGTH = 330;
	/** How fast the wind changes direction, in radians per second. */
	private static final double TURN_PACE = 0.006;
	/** The direction it starts in, in radians. */
	private static final double FIRST_ANGLE = -0.2;

	/** Seconds since the plugin started. */
	private double clock;
	/** The direction it blows now, in radians, and as a step along each axis. */
	private double angle = FIRST_ANGLE;
	private double stepX = Math.cos(FIRST_ANGLE);
	private double stepY = Math.sin(FIRST_ANGLE);
	/** Where gusts are measured from: the first spot asked about, so far-off numbers don't make them jump. */
	private double anchorX;
	private double anchorY;
	private boolean anchored;

	/** Moves the wind on by dt seconds. */
	void blow(double dt)
	{
		clock += dt;
		angle += TURN_PACE * dt;
		stepX = Math.cos(angle);
		stepY = Math.sin(angle);
	}

	/** Forgets where gusts are measured from, for a new area. */
	void forget()
	{
		anchored = false;
	}

	/** The gust at a spot: CALM_SHARE between gusts, up to 1 as one rolls by. */
	double gust(double x, double y)
	{
		if (!anchored)
		{
			anchored = true;
			anchorX = x;
			anchorY = y;
		}
		double along = (x - anchorX) * stepX + (y - anchorY) * stepY;
		double wave = Math.max(0, Math.sin(clock * GUST_PACE - along / GUST_LENGTH));
		return CALM_SHARE + (1 - CALM_SHARE) * wave * wave * wave;
	}

	/** How many blown-about things to add at a spot now, 1 being usual: more in a gust, fewer in the calm. */
	public double blown(double x, double y)
	{
		return 0.35 + (MOST_BLOWN - 0.35) * gust(x, y);
	}

	/** The wind's direction in radians. */
	public double getAngle()
	{
		return angle;
	}

	/** How far the wind carries something along the x axis for every unit it blows. */
	double alongX()
	{
		return stepX;
	}

	/** How far the wind carries something along the y axis for every unit it blows. */
	double alongY()
	{
		return stepY;
	}
}
