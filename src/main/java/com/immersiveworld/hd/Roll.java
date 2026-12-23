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

import com.immersiveworld.kit.core.Motion;
import com.immersiveworld.kit.paint.Colours;
import com.immersiveworld.kit.paint.Fades;

/** A soft roll of dust that hugs the ground, instead of a round blob. */
final class Roll extends Bit
{
	/** Its radius when it starts and when it's gone, in local units. */
	double first = 5;
	double last = 20;
	/** How much lighter its sunny side is, and how fast it curls as it goes. */
	double shine = 0.25;
	double curl;
	private final double side;

	/** Dust kicked out along a heading. */
	Roll(HdField field, double x, double y, double heading, double speed, int rgb)
	{
		super(field, x + field.near(4), y + field.near(4), 3);
		this.rgb = rgb;
		thrown(heading, speed, field.between(5, 15));
		drag = 2.4;
		alpha = 0.4;
		life = field.between(0.8, 1.3);
		side = field.side();
	}

	/** Rolls along low, curling, and pushed a little by the wind. */
	@Override
	void move(HdField field, double dt)
	{
		Wind wind = field.getWind();
		double blown = 45 * wind.gust(x, y);
		bend(curl, dt);
		x += wind.alongX() * blown * dt;
		y += wind.alongY() * blown * dt;
		super.move(field, dt);
	}

	/** Hugs the ground instead of stopping there. */
	@Override
	void land(HdField field)
	{
		stayLow();
	}

	/** A flat puff with a lighter crest on the side it curls to. */
	@Override
	void draw(HdCanvas canvas, Seen at)
	{
		double r = at.perUnit * Motion.lerp(first, last, Motion.easeOut(done()));
		double strength = alpha * Fades.fade(done(), 0.1, 0.2);
		canvas.stretched(at.x, at.y, r * 1.35, r * 0.72, 0, rgb, strength * 0.75);
		canvas.stretched(at.x + r * 0.45 * side, at.y - r * 0.2, r * 0.7, r * 0.5, 0,
			Colours.blend(rgb, Paints.PURE_WHITE, shine), strength * 0.6);
	}
}
