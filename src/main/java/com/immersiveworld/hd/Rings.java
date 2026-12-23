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
import com.immersiveworld.kit.paint.Fades;

/** Things that lie flat and spread: a ring, a wave on water, and a pool of light. */
final class Rings
{
	/** Not used: this only holds the kinds. */
	private Rings()
	{
	}

	/** Anything that lies flat and never moves. */
	abstract static class Flat extends Bit
	{
		/** Something flat at a spot. */
		Flat(HdField field, double x, double y, double z)
		{
			super(field, x, y, z);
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

		/** In sight when the spot it lies on is. */
		@Override
		double groundSight()
		{
			return z;
		}

		/** Nothing stands up from it. */
		@Override
		boolean standsUp()
		{
			return false;
		}
	}

	/** A thin ring that spreads and fades. */
	static final class Ring extends Flat
	{
		private final double first;
		private final double last;
		double line = 1;

		/** A ring growing from one radius to another. */
		Ring(HdField field, double x, double y, double z, double first, double last, int rgb, double strength)
		{
			super(field, x, y, z);
			this.first = first;
			this.last = last;
			this.rgb = rgb;
			alpha = strength;
		}

		/** The ring, growing from its first size to its last. */
		@Override
		void drawGround(HdCanvas canvas)
		{
			double r = Motion.lerp(first, last, Motion.easeOut(done()));
			double shown = alpha * Math.pow(1 - done(), 1.3);
			canvas.ring(x, y, z, r, line, rgb, shown);
			if (canvas.isLit() && line > 1)
			{
				canvas.ring(x, y, z, r * 0.95, line, rgb, shown * 0.35);
			}
		}
	}

	/** A ring on water: a bright crest with a dark trough outside it, and a glint or two riding along. */
	static final class Wave extends Flat
	{
		private static final int TROUGH_COLOUR = 0x123447;
		private final double last;
		private final double[] glints;
		private final Seen glint = new Seen();

		/** A wave that grows to this radius, with this many glints. */
		Wave(HdField field, double x, double y, double last, double strength, double seconds, int glintCount)
		{
			super(field, x, y, 0);
			this.last = last;
			rgb = 0xD8EEFF;
			alpha = strength;
			life = seconds;
			glints = new double[glintCount];
			for (int i = 0; i < glintCount; i++)
			{
				glints[i] = field.turn();
			}
		}

		/** The crest, with a dark trough and glints on it on Medium and High. */
		@Override
		void drawGround(HdCanvas canvas)
		{
			double r = Motion.lerp(Math.min(3, last), last, Motion.easeOut(done()));
			double shown = alpha * Math.pow(1 - done(), 1.3);
			double line = Motion.lerp(2.2, 1, done());
			if (canvas.isLit())
			{
				canvas.ring(x, y, 0, r * 1.04 + 2, line + 0.8, TROUGH_COLOUR, shown * 0.55);
			}
			canvas.ring(x, y, 0, r, line, rgb, shown);
			for (int i = 0; canvas.isLit() && i < glints.length; i++)
			{
				if (canvas.find(x + Math.cos(glints[i]) * r, y + Math.sin(glints[i]) * r, 0, glint))
				{
					canvas.star(glint.x, glint.y, 4 * glint.scale,
						shown * Math.max(0, Math.sin(age * 9 + glints[i] * 3)), Paints.PURE_WHITE, 0.2);
				}
			}
		}
	}

	/** A soft pool of light on the ground that swells and fades. */
	static class Pool extends Flat
	{
		/** How long it takes to come or go when a wall gets in the way, in seconds. */
		private static final double CLEAR_SECONDS = 0.25;
		/** The height the light comes from, so a fire doesn't hide its own light; 0 for light with no flame. */
		double source;
		/** Whether the ground on your side of it was in view when last drawn, and how far it has faded for that. */
		private boolean open = true;
		private double clear = 1;

		/** A pool of light this wide. */
		Pool(HdField field, double x, double y, double radius, int rgb, double strength, double seconds)
		{
			super(field, x, y, 0);
			size = radius;
			this.rgb = rgb;
			alpha = strength;
			life = seconds;
		}

		/** Fades away while a wall hides the ground on your side of it, and back when it does not. */
		@Override
		void move(HdField field, double dt)
		{
			clear = Motion.clamp(clear + (open ? dt : -dt) / CLEAR_SECONDS);
		}

		/** Light on the ground is not drawn on Low. */
		@Override
		boolean marksGround(HdCanvas canvas)
		{
			return canvas.isLit();
		}

		/** In sight when the flame it comes from is. */
		@Override
		double groundSight()
		{
			return source;
		}

		/** The pool of light, and a check that no wall stands before it. */
		@Override
		void drawGround(HdCanvas canvas)
		{
			open = source <= 0 || canvas.groundShows(x, y, size);
			canvas.pool(x, y, 0, size, rgb, shown() * clear);
		}

		/** How strong it is now: it swells up and fades away over its life. */
		double shown()
		{
			return alpha * Fades.swell(done());
		}
	}
}
