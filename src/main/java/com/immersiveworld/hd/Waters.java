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
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;

/** Drops, bubbles and light on water, and the splashes they make. */
final class Waters
{
	/** Not used: this only holds the kinds and splashes. */
	private Waters()
	{
	}

	/** A flying drop with a short tail. */
	static final class Drop extends Bit
	{
		/** A drop thrown from a spot. */
		Drop(HdField field, double x, double y, double z, double size, int rgb)
		{
			super(field, x, y, z);
			this.size = size;
			this.rgb = rgb;
			gravity = 760;
		}

		/** Gone when it lands. */
		@Override
		void land(HdField field)
		{
			dead = true;
		}

		/** The drop and its tail. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			drawDrop(canvas, this, at);
		}
	}

	/** Draws a drop: its tail, its body and, on big ones, a speck of light. */
	private static void drawDrop(HdCanvas canvas, Bit drop, Seen at)
	{
		double k = drop.size * at.scale;
		canvas.trail(drop, at, 0.05, 1.1 * at.scale, 0.85);
		canvas.dot(at.x, at.y, k * 0.6, drop.rgb, 0.95);
		if (canvas.isDetailed() && drop.size > 1.8)
		{
			canvas.dot(at.x - k * 0.2, at.y - k * 0.2, k * 0.22, Paints.PURE_WHITE, 0.9);
		}
	}

	/** Water falling from one tier of a fountain into the one below, where it rings. */
	static final class Spill extends Bit
	{
		private final double floor;
		/** The colour of the ring it leaves. */
		int ripple = Paints.PURE_WHITE;

		/** A drop spilling from a spot down to the next tier. */
		Spill(HdField field, double x, double y, double z, double floor)
		{
			super(field, x, y, z);
			this.floor = floor;
			gravity = 420;
			life = 2;
			size = field.between(1.5, 2.4);
			rgb = 0xF2FAFF;
		}

		/** Falls to the tier below and leaves a ring on the water there. */
		@Override
		void move(HdField field, double dt)
		{
			fly(dt);
			if (vz < 0 && z < floor)
			{
				dead = true;
				Rings.Ring ring = new Rings.Ring(field, x, y, floor, 2, field.between(9, 16), ripple, 0.65);
				ring.life = 0.55;
				field.add(ring);
			}
		}

		/** The drop and its tail. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			drawDrop(canvas, this, at);
		}
	}

	/** A drip that speeds up as it falls and really splashes. */
	static final class Drip extends Bit
	{
		private static final int SPRAY_COLOUR = 0xDCEAF2;

		/** A drip from this high. */
		Drip(HdField field, double x, double y, double z, int rgb)
		{
			super(field, x, y, z);
			this.rgb = rgb;
			vz = -60;
			gravity = 900;
			life = 3;
		}

		/** Splashes, with two rings. */
		@Override
		void land(HdField field)
		{
			dead = true;
			spray(field, x, y, 5, 0, 22, 40, 90, 150, 1.3, SPRAY_COLOUR, 0.6);
			field.add(new Rings.Wave(field, x, y, 34, 0.5, 0.9, 0));
			double atX = x;
			double atY = y;
			field.after(0.13, () -> field.add(new Rings.Wave(field, atX, atY, 24, 0.35, 0.8, 0)));
		}

		/** A bright drop and its tail. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			canvas.trail(this, at, 0.04, 1.3 * at.scale, 0.75);
			canvas.dot(at.x, at.y, 1.3 * at.scale, Colours.blend(rgb, Paints.PURE_WHITE, 0.3), 0.95);
		}
	}

	/** A bubble that swells on the surface and pops. */
	static final class Bubble extends Bit
	{
		private final Runnable pop;
		/** When it pops. It lives a little longer, so a slow frame can't skip the pop. */
		private final double popAt;

		/** A bubble that does something when it pops. */
		Bubble(HdField field, double x, double y, double size, double seconds, int rgb, Runnable pop)
		{
			super(field, x, y, 1);
			this.size = size;
			this.rgb = rgb;
			this.pop = pop;
			popAt = seconds;
			life = seconds + 2 * HdField.MAX_STEP;
		}

		/** Waits on the surface until it is time to pop. */
		@Override
		void move(HdField field, double dt)
		{
			if (age >= popAt)
			{
				dead = true;
				pop.run();
			}
		}

		/** A see-through dome with a glint on it. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double r = size * at.scale * Motion.smooth(age / popAt * 1.3);
			Path2D dome = new Path2D.Double();
			dome.append(new Arc2D.Double(at.x - r, at.y - r * 0.78, r * 2, r * 1.56, 180, -180, Arc2D.OPEN), false);
			dome.append(new Arc2D.Double(at.x - r, at.y - r * 0.34, r * 2, r * 0.68, 0, -180, Arc2D.OPEN), true);
			dome.closePath();
			canvas.fill(dome, rgb, 0.3);
			canvas.line(dome, 0.8, Colours.blend(rgb, Paints.PURE_WHITE, 0.4), 0.7);
			canvas.dot(at.x - r * 0.35, at.y - r * 0.42, r * 0.16, Paints.PURE_WHITE, 0.85);
		}
	}

	/** Light sliding over small wavelets, in patches, as a gust crosses the water. */
	static final class Shimmer extends Bit
	{
		private static final int SLIVER_COUNT = 3;
		private static final int LIGHT_COLOUR = 0xD9F1FF;
		private final double[] along = new double[SLIVER_COUNT];
		private final double[] wide = new double[SLIVER_COUNT];

		/** A patch of light. */
		Shimmer(HdField field, double x, double y)
		{
			super(field, x, y, 1);
			alpha = 0.62;
			life = field.between(0.9, 1.7);
			for (int i = 0; i < SLIVER_COUNT; i++)
			{
				along[i] = field.near(13);
				wide[i] = field.between(5, 14);
			}
		}

		/** Never moves. */
		@Override
		void move(HdField field, double dt)
		{
		}

		/** Slivers of light that brighten and fade. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double shown = alpha * Fades.swell(done());
			for (int i = 0; i < SLIVER_COUNT; i++)
			{
				canvas.sliver(at.x + (along[i] + age * 9) * at.scale, at.y + (i * 4 - 4) * at.scale,
					wide[i] * at.scale, 1.5 * at.scale, LIGHT_COLOUR, shown);
			}
		}
	}

	/** Throws drops out in a ring: how many, from how far out, how fast along and up, how big, and for how long. */
	static void spray(HdField field, double x, double y, int count, double from, double slow, double fast, double low,
		double high, double size, int rgb, double seconds)
	{
		for (int i = 0; i < count; i++)
		{
			double out = i * 2 * Math.PI / count;
			Drop drop = new Drop(field, x + Math.cos(out) * from, y + Math.sin(out) * from, 1, size, rgb);
			drop.thrown(out, field.between(slow, fast), field.between(low, high));
			drop.life = seconds;
			field.add(drop);
		}
	}

	/** Something heavy going into or out of water: drops, a white puff and three waves. */
	static void plop(HdField field, double x, double y, double big)
	{
		spray(field, x, y, (int) Math.round(11 * big), 6, 30, 62, 120 * big, 210 * big, field.between(1.5, 2),
			Paints.SPLASH_COLOUR, 1);
		Fires.Smoke puff = new Fires.Smoke(field, x, y, 4, 7, 26 * big, 0xF4FBFF, 0.3);
		puff.life = 0.5;
		puff.fadeIn = 0.05;
		puff.fadeOutFrom = 0.25;
		puff.shine = 0;
		field.add(puff);
		field.add(new Rings.Wave(field, x, y, 74 * big, 0.5, 1.4, 2));
		field.after(0.15, () -> field.add(new Rings.Wave(field, x, y, 74 * big, 0.5, 1.4, 0)));
		field.after(0.32, () -> field.add(new Rings.Wave(field, x, y, 74 * big, 0.5, 1.4, 0)));
	}
}
