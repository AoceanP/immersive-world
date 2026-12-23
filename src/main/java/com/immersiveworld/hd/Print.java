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
import java.awt.Shape;
import java.awt.geom.Path2D;

/** A boot print: a round toe, a narrow waist and a small heel, with a darker bed and a lit rim on the far side. */
final class Print extends Bit
{
	/** Half the sole, from toe to heel, as how far along and how far out each corner is, in local units. */
	private static final double[] HALF_SOLE =
	{
		13, 0, 12, 3.4, 8, 5.6, 3, 5.6, -2, 3.9, -5, 3.7, -9, 4.5, -12, 3, -13, 0
	};
	private static final Shape SOLE_SHAPE = sole();
	private final int rim;

	/** A print pointing along a heading, that lasts this many seconds. */
	Print(HdField field, double x, double y, double heading, double seconds, double strength, int bed, int rim)
	{
		super(field, x, y, 0);
		spin = heading;
		life = seconds;
		alpha = strength;
		rgb = bed;
		this.rim = rim;
	}

	/** The whole sole, mirrored from its half. */
	private static Shape sole()
	{
		Path2D path = new Path2D.Double();
		int count = HALF_SOLE.length / 2;
		path.moveTo(HALF_SOLE[0], HALF_SOLE[1]);
		for (int i = 1; i < count; i++)
		{
			path.lineTo(HALF_SOLE[2 * i], HALF_SOLE[2 * i + 1]);
		}
		for (int i = count - 2; i > 0; i--)
		{
			path.lineTo(HALF_SOLE[2 * i], -HALF_SOLE[2 * i + 1]);
		}
		path.closePath();
		return path;
	}

	/** Never moves. */
	@Override
	void move(HdField field, double dt)
	{
	}

	/** It is all on the ground. */
	@Override
	boolean marksGround(HdCanvas canvas)
	{
		return true;
	}

	/** The sole pressed in, with a lit rim on Medium and High. */
	@Override
	void drawGround(HdCanvas canvas)
	{
		double u = done();
		double shown = alpha * (u < 0.3 ? 1 : 1 - Motion.smooth((u - 0.3) / 0.7));
		canvas.fillGround(SOLE_SHAPE, x, y + 1.6, spin, 1.16, rim, shown * 0.7);
		canvas.fillGround(SOLE_SHAPE, x, y, spin, 1, rgb, shown);
		if (canvas.isLit())
		{
			canvas.fillGround(SOLE_SHAPE, x, y + 1, spin, 0.72, Colours.shade(rgb, 0.74), shown * 0.55);
		}
	}

	/** Nothing stands up from it. */
	@Override
	boolean standsUp()
	{
		return false;
	}
}
