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

import com.immersiveworld.kit.paint.Fades;

/** The calm mist: long flat banks that lie on the ground, lean with the wind and thin out at both ends. */
final class Mist extends Bit
{
	/** How far the wind carries it, and how wide it is, in local units. */
	double speed = 26;
	private final double[] along;
	private final double[] up;
	private final double[] wide;

	/** A bank of mist this colour and this strong, made of a few puffs side by side. */
	Mist(HdField field, double x, double y, int rgb, double strength, int puffs)
	{
		super(field, x, y, field.between(4, 16));
		this.rgb = rgb;
		alpha = strength;
		life = field.between(6, 9);
		size = field.between(70, 105);
		along = new double[puffs];
		up = new double[puffs];
		wide = new double[puffs];
		for (int i = 0; i < puffs; i++)
		{
			along[i] = (puffs > 1 ? 2.0 * i / (puffs - 1) - 1 : 0) * field.between(0.8, 1.1);
			up[i] = field.near(1);
			wide[i] = field.between(0.55, 1);
		}
	}

	/** Drifts slowly along with the wind. */
	@Override
	void move(HdField field, double dt)
	{
		Wind wind = field.getWind();
		double blown = wind.gust(x, y) * speed;
		x += wind.alongX() * blown * dt;
		y += wind.alongY() * blown * dt;
	}

	/** Several long, soft layers that roll past each other. */
	@Override
	void draw(HdCanvas canvas, Seen at)
	{
		double u = done();
		double r = at.perUnit * size * (0.75 + 0.5 * u);
		double strength = alpha * Fades.swell(u);
		for (int i = 0; i < along.length; i++)
		{
			double roll = Math.sin(age * 0.7 + phase + along[i] * 3) * 0.12;
			canvas.stretched(at.x + along[i] * r * (1 + 0.25 * u), at.y + (up[i] + roll) * r * 0.3, r * wide[i],
				r * wide[i] * 0.4, up[i] * 0.12, rgb, strength);
		}
	}
}
