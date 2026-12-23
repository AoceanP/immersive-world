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
import com.immersiveworld.kit.paint.Ramp;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;

/** Smoke, sparks, heat and anything that glints. */
final class Fires
{
	/** Not used: this only holds the kinds. */
	private Fires()
	{
	}

	/** A soft puff that grows as it drifts, lit from one side. */
	static final class Smoke extends Bit
	{
		/** Its radius when it starts and when it's gone, in local units. */
		private final double first;
		private final double last;
		/** When it's done fading in and when it starts fading out, as shares of its life. */
		double fadeIn = 0.15;
		double fadeOutFrom = 0.45;
		/** How much lighter its sunny side is; 0 for a plain puff. */
		double shine = 0.22;
		/** How hard the wind pushes it, how fast it curls, and how far it wobbles. */
		double push;
		double curl;
		double wobble;
		/** Its colour over its life, or null to stay the one colour. */
		Ramp ramp;

		/** A puff growing from one radius to another. */
		Smoke(HdField field, double x, double y, double z, double first, double last, int rgb, double strength)
		{
			super(field, x, y, z);
			this.first = first;
			this.last = last;
			this.rgb = rgb;
			alpha = strength;
		}

		/** Rises and curls, pushed harder by the wind the higher it is. */
		@Override
		void move(HdField field, double dt)
		{
			Wind wind = field.getWind();
			double pushed = push * (0.4 + z / 150) + Math.sin(age * 1.4 + phase) * wobble;
			bend(curl, dt);
			vx += wind.alongX() * pushed * dt;
			vy += wind.alongY() * pushed * dt;
			super.move(field, dt);
		}

		/** Hugs the ground instead of stopping there. */
		@Override
		void land(HdField field)
		{
			stayLow();
		}

		/** A soft puff that grows and cools, with a lighter side facing up. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double u = done();
			int now = ramp == null || !canvas.isLit() ? rgb : ramp.at(u);
			double shown = alpha * Fades.fade(u, fadeIn, fadeOutFrom);
			double r = Math.max(2, at.perUnit * Motion.lerp(first, last, Motion.easeOut(u)));
			canvas.soft(at.x, at.y, r, now, shown);
			if (canvas.isLit() && shine > 0)
			{
				canvas.soft(at.x - r * 0.18, at.y - r * 0.26, r * 0.62, Colours.blend(now, Paints.PURE_WHITE, shine),
					shown * 0.5);
			}
		}
	}

	/** A spark that wanders as it flies and leaves a ribbon behind it. */
	static final class Ember extends Bit
	{
		private final double flicker;

		/** A spark this size. */
		Ember(HdField field, double x, double y, double z, double size, int rgb)
		{
			super(field, x, y, z);
			this.size = size;
			this.rgb = rgb;
			flicker = field.between(9, 16);
			remember(12);
		}

		/** Flies like a spark, wandering a little from side to side. */
		@Override
		void move(HdField field, double dt)
		{
			vx += Math.sin(age * 2.3 + phase) * 40 * dt;
			vy += Math.cos(age * 1.9 + phase) * 40 * dt;
			super.move(field, dt);
		}

		/** Goes out when it touches the ground. */
		@Override
		void land(HdField field)
		{
			dead = true;
		}

		/** A trail behind a flickering point of light. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double shown = Fades.fade(done(), 0.1, 0.5) * (0.55 + 0.45 * Math.sin(age * flicker + phase));
			canvas.ribbon(path, at, 1.1 * at.scale, rgb, shown * 0.55);
			canvas.light(at.x, at.y, size * at.scale, rgb, shown);
		}
	}

	/** A burst of light that's gone at once. */
	static final class Flash extends Bit
	{
		/** A flash this size. */
		Flash(HdField field, double x, double y, double z, double size, int rgb)
		{
			super(field, x, y, z);
			this.size = size;
			this.rgb = rgb;
			life = 0.3;
		}

		/** Stays where it is. */
		@Override
		void move(HdField field, double dt)
		{
		}

		/** A burst of light that spreads and fades fast. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double u = done();
			canvas.light(at.x, at.y, size * at.scale * (1 + 0.6 * u), rgb, (1 - u) * (1 - u));
		}
	}

	/** Hot air shimmering above a fire: one wide faint line that wavers. */
	static final class Haze extends Bit
	{
		private static final int BEND_COUNT = 8;
		private static final int SHADE_COLOUR = 0x2A2520;
		private final Seen step = new Seen();
		/** How far it wavers and how tall and wide it is, in local units and pixels. */
		private final double amount;
		private final double tall;
		private final double wide;

		/** Heat rising from a spot, for a fire this big (1 for a campfire). */
		Haze(HdField field, double x, double y, double z, double big)
		{
			super(field, x, y, z);
			rgb = 0xFFE0B0;
			vz = 20;
			alpha = 0.09;
			life = field.between(1.2, 1.8);
			amount = 5 * big;
			tall = 90 * big;
			wide = 9 * big;
		}

		/** A faint line of warm air that wavers as it rises. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double shown = Fades.fade(done(), 0.25, 0.55) * alpha;
			Path2D line = new Path2D.Double();
			Point2D foot = new Point2D.Double();
			Point2D head = new Point2D.Double();
			for (int i = 0; i <= BEND_COUNT; i++)
			{
				double up = i / (double) BEND_COUNT;
				if (!canvas.find(x, y, z + up * tall, step))
				{
					return;
				}
				double now = canvas.getClock();
				double waver = Math.sin(now * 3.1 + i * 0.75 + phase)
					+ 0.35 * Math.sin(now * 5.3 + i * 1.3 + phase * 2);
				head.setLocation(step.x + waver * amount * up * step.perUnit, step.y);
				if (i == 0)
				{
					foot.setLocation(head);
					line.moveTo(head.getX(), head.getY());
				}
				else
				{
					line.lineTo(head.getX(), head.getY());
				}
			}
			if (canvas.isDetailed())
			{
				canvas.waver(line, foot, head, wide * 0.6 * at.scale, SHADE_COLOUR, shown * 0.55);
			}
			canvas.waver(line, foot, head, wide * at.scale, rgb, shown);
		}
	}

	/** An eight-pointed glint. */
	static final class Glint extends Bit
	{
		/** A glint this size. */
		Glint(HdField field, double x, double y, double z, double size, int rgb)
		{
			super(field, x, y, z);
			this.size = size;
			this.rgb = rgb;
			spin = field.near(0.2);
			life = field.between(0.5, 0.9);
		}

		/** Stays where it is. */
		@Override
		void move(HdField field, double dt)
		{
		}

		/** The glint, swelling and fading once. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			canvas.star(at.x, at.y, size * at.scale, Fades.swell(done()), rgb, spin);
		}
	}

	/** A tiny speck that twinkles: magic dust, or snow in the sun. */
	static final class Glitter extends Bit
	{
		/** How far it sways as it falls. */
		double sway;

		/** A speck at a spot. */
		Glitter(HdField field, double x, double y, double z)
		{
			super(field, x, y, z);
		}

		/** Falls or flies, swaying from side to side. */
		@Override
		void move(HdField field, double dt)
		{
			if (!resting)
			{
				x += Math.cos(age * 2 + phase) * sway * dt;
			}
			super.move(field, dt);
		}

		/** A twinkle, brighter and dimmer as it turns. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double shown = Fades.fade(done(), 0.1, 0.4) * (0.6 + 0.4 * Math.sin(age * 25 + phase));
			if (canvas.isLit())
			{
				canvas.light(at.x, at.y, 2.4 * at.scale, rgb, shown * 0.5);
			}
			canvas.dot(at.x, at.y, 0.8 * at.scale, Colours.blend(rgb, Paints.PURE_WHITE, 0.4), shown);
		}
	}

	/** A crumb of sand, dirt or stone that's gone when it lands. */
	static final class Grit extends Bit
	{
		/** A crumb thrown up from the ground. */
		Grit(HdField field, double x, double y, double size, int rgb)
		{
			super(field, x, y, 1);
			this.size = size;
			this.rgb = Colours.shade(rgb, field.between(0.8, 1.1));
			thrown(field.turn(), field.between(28, 66), field.between(75, 135));
			gravity = 560;
			life = 1.1;
		}

		/** Gone when it lands. */
		@Override
		void land(HdField field)
		{
			dead = true;
		}

		/** A small spinning chip. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			canvas.dot(at.x, at.y, size * at.scale * 0.55, rgb, 0.9);
		}
	}
}
