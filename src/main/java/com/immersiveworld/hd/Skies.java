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
import java.awt.geom.Path2D;

/** What the weather and the land put in the air: snow, ash, blown sand, seeds, pollen, dust and rain. */
final class Skies
{
	/** Not used: this only holds the kinds. */
	private Skies()
	{
	}

	/** A snowflake or a flake of ash. Near ones are bigger and softer, a few have arms, and all ride the gusts. */
	static final class Flake extends Bit
	{
		private static final int ARM_COUNT = 6;
		private static final double MELT_SECONDS = 1.4;
		private final double drop;
		private final double pace;
		private final boolean arms;

		/** A flake of this colour, falling this fast. */
		Flake(HdField field, double x, double y, double z, double size, double drop, int rgb, double strength,
			boolean arms)
		{
			super(field, x, y, z);
			this.size = size;
			this.drop = drop;
			this.rgb = rgb;
			this.arms = arms;
			alpha = strength;
			pace = field.between(1, 2.4);
			life = 30;
		}

		/** Sways down on the gusts, then melts where it lands. */
		@Override
		void move(HdField field, double dt)
		{
			if (resting)
			{
				return;
			}
			Wind wind = field.getWind();
			double gust = 95 * wind.gust(x, y);
			x += (wind.alongX() * gust + Math.sin(age * pace + phase) * 16) * dt;
			y += (wind.alongY() * gust + Math.cos(age * pace * 0.8 + phase) * 16) * dt;
			z -= drop * dt;
			if (z <= 0)
			{
				z = 0;
				resting = true;
				life = age + MELT_SECONDS;
			}
		}

		/** A soft flake. On High, some are small stars with arms. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double k = at.scale * size;
			double shown = alpha * Motion.clamp(age / 0.4)
				* (resting ? Motion.clamp((life - age) / MELT_SECONDS) : 1);
			if (!arms || resting || !canvas.isDetailed())
			{
				canvas.soft(at.x, at.y, k * 1.8, rgb, shown * 0.6);
				canvas.dot(at.x, at.y, k * 0.5, rgb, shown);
				return;
			}
			Path2D star = new Path2D.Double();
			for (int i = 0; i < ARM_COUNT; i++)
			{
				double turn = i * 2 * Math.PI / ARM_COUNT + age * 0.7 + phase;
				double tipX = Math.cos(turn) * k;
				double tipY = Math.sin(turn) * k;
				star.moveTo(at.x, at.y);
				star.lineTo(at.x + tipX, at.y + tipY);
				star.moveTo(at.x + tipX * 0.6 - tipY * 0.25, at.y + tipY * 0.6 + tipX * 0.25);
				star.lineTo(at.x + tipX * 0.55, at.y + tipY * 0.55);
				star.lineTo(at.x + tipX * 0.6 + tipY * 0.25, at.y + tipY * 0.6 - tipX * 0.25);
			}
			canvas.line(star, 0.5 * at.scale, rgb, shown);
			canvas.soft(at.x, at.y, k * 1.3, rgb, shown * 0.35);
		}
	}

	/** A long thread of sand or snow that snakes along the ground with the wind. */
	static final class Thread extends Bit
	{
		private final double speed;
		private final double pace;
		private final double height;

		/** A thread blown along at about this speed and this high. */
		Thread(HdField field, double x, double y, double height, double speed, double width, int rgb, double strength)
		{
			super(field, x, y, height);
			this.height = height;
			this.speed = speed;
			this.rgb = rgb;
			size = width;
			alpha = strength;
			pace = field.between(1.3, 2.6);
			life = field.between(1.6, 2.4);
			remember(42);
		}

		/** Snakes along low with the wind. */
		@Override
		void move(HdField field, double dt)
		{
			Wind wind = field.getWind();
			double pushed = speed * (0.45 + 0.75 * wind.gust(x, y));
			double snake = Math.sin(age * pace + phase) * 55;
			x += (wind.alongX() * pushed - wind.alongY() * snake) * dt;
			y += (wind.alongY() * pushed + wind.alongX() * snake) * dt;
			z = Math.max(1, height + Math.sin(age * 2.1 + phase) * height * 0.4);
		}

		/** A long streak, bent the way it is going. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double shown = alpha * Fades.swell(done());
			if (canvas.isLit())
			{
				canvas.thread(path, size * 4.5 * at.scale, rgb, shown * 0.16);
			}
			canvas.thread(path, size * 1.3 * at.scale, rgb, shown * 0.7);
		}
	}

	/** A little whirl of sand that wanders past. */
	static final class Whirl extends Bit
	{
		private static final int PUFF_COUNT = 26;
		private final Seen puff = new Seen();

		/** A whirl this tall. */
		Whirl(HdField field, double x, double y, double tall)
		{
			super(field, x, y, 0);
			size = tall;
			life = 7.5;
			rgb = Paints.SAND_DUST;
		}

		/** Wanders with the wind, throwing out dust as it turns. */
		@Override
		void move(HdField field, double dt)
		{
			Wind wind = field.getWind();
			x += (wind.alongX() * 55 + Math.sin(age * 0.9 + phase) * 34) * dt;
			y += (wind.alongY() * 55 + Math.cos(age * 0.8 + phase) * 34) * dt;
			if (field.chance(dt * 12))
			{
				double out = field.turn();
				Roll dust = new Roll(field, x + Math.cos(out) * 9, y + Math.sin(out) * 9, out + 1.2, 34, rgb);
				dust.alpha = 0.24;
				dust.last = 18;
				field.add(dust);
			}
		}

		/** Soft puffs of sand circling, wider towards the top. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double shown = Fades.fade(done(), 0.2, 0.7);
			for (int i = 0; i < PUFF_COUNT; i++)
			{
				double up = i / (PUFF_COUNT - 1.0);
				double lean = Math.sin(age * 1.7 + up * 2.4 + phase) * 15 * up;
				double r = 5 + 26 * Math.pow(up, 1.5);
				double turn = age * (9 - 4 * up) + i * 2.4;
				if (canvas.find(x + lean + Math.cos(turn) * r, y + Math.sin(turn) * r,
					up * size * (0.6 + 0.4 * shown), puff))
				{
					double wide = puff.perUnit * (9 + 15 * up);
					canvas.stretched(puff.x, puff.y, wide * 1.25, wide * 0.62, 0, rgb, shown * 0.3 * (1 - up * 0.75));
				}
			}
		}
	}

	/** A dandelion seed: a tiny parachute that lifts on a gust. */
	static final class Seed extends Bit
	{
		private static final int SILK_COLOUR = 0xFFFBEA;
		private static final int HUSK_COLOUR = 0x7A5A34;

		/** A seed drifting at this height. */
		Seed(HdField field, double x, double y, double z)
		{
			super(field, x, y, z);
			life = field.between(7, 10);
			size = field.between(5, 6.6);
		}

		/** Floats on the wind, lifted by gusts and sinking between them. */
		@Override
		void move(HdField field, double dt)
		{
			Wind wind = field.getWind();
			double gust = wind.gust(x, y);
			double carried = 14 + 70 * gust;
			x += (wind.alongX() * carried + Math.sin(age * 1.3 + phase) * 9) * dt;
			y += (wind.alongY() * carried + Math.cos(age * 1.1 + phase) * 9) * dt;
			z = Math.max(6, z + (gust * 34 - 13) * dt);
		}

		/** A tuft of fine hairs with a seed under it. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double k = at.scale * size;
			double shown = Fades.fade(done(), 0.12, 0.75);
			double lean = 0.35 * Math.sin(age * 1.3 + phase);
			Path2D silk = new Path2D.Double();
			for (int i = -3; i <= 3; i++)
			{
				double turn = i * 0.36 + lean;
				silk.moveTo(at.x, at.y);
				silk.lineTo(at.x + Math.sin(turn) * k, at.y - Math.cos(turn) * k);
			}
			double footX = at.x - Math.sin(lean) * k * 1.1;
			double footY = at.y + Math.cos(lean) * k * 1.1;
			silk.moveTo(at.x, at.y);
			silk.lineTo(footX, footY);
			canvas.line(silk, 0.55 * at.scale, SILK_COLOUR, shown * 0.75);
			canvas.soft(at.x, at.y - k * 0.5, k, SILK_COLOUR, shown * 0.3);
			canvas.dot(footX, footY, 0.7 * at.scale, HUSK_COLOUR, shown);
		}
	}

	/** A speck of pollen, dust or a glowing spore. It catches the light now and then, the way dust does. */
	static final class Mote extends Bit
	{
		private final double drift;
		private final double rise;
		private final double light;
		private final double twinkle;

		/** A speck that wanders this far, rises this fast and is carried this easily by the wind. */
		Mote(HdField field, double x, double y, double z, double drift, double rise, double light, double size, int rgb)
		{
			super(field, x, y, z);
			this.drift = drift;
			this.rise = rise;
			this.light = light;
			this.size = size;
			this.rgb = rgb;
			twinkle = field.between(1, 2.6);
		}

		/** Drifts about, a little with the wind. */
		@Override
		void move(HdField field, double dt)
		{
			Wind wind = field.getWind();
			double carried = 60 * wind.gust(x, y) * light;
			x += (wind.alongX() * carried + Math.sin(age * 0.9 + phase) * drift) * dt;
			y += (wind.alongY() * carried + Math.cos(age * 0.7 + phase) * drift) * dt;
			z = Math.max(2, z + (rise + Math.sin(age * 1.3 + phase) * drift * 0.6) * dt);
		}

		/** A soft speck that comes and goes. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double glint = Math.max(0, Math.sin(age * twinkle + phase));
			double shown = Fades.swell(done()) * (0.45 + 0.55 * glint * glint);
			canvas.light(at.x, at.y, size * 3.2 * at.scale, rgb, shown * 0.6);
			canvas.dot(at.x, at.y, size * 0.75 * at.scale, Colours.blend(rgb, Paints.PURE_WHITE, 0.35), shown);
		}
	}

	/** A raindrop: far ones are thin and faint, near ones thick and long. Some land with a little crown. */
	static final class Rain extends Bit
	{
		private static final double CROWN_SHARE = 0.3;
		private static final double CHECK_SECONDS = 0.05;
		private final Seen tail = new Seen();
		private final double tailSeconds;
		private final boolean pool;

		/** A drop falling at this speed onto a spot, or onto a puddle, which rings instead. */
		Rain(HdField field, double x, double y, double z, double fall, double depth, int rgb, boolean pool)
		{
			super(field, x, y, z);
			this.rgb = rgb;
			this.pool = pool;
			vz = -fall;
			life = z / fall + 0.3;
			tailSeconds = 0.03 + depth * 0.035;
			size = 0.55 + depth * 0.9;
			alpha = 0.2 + depth * 0.4;
			checkEvery = CHECK_SECONDS;
		}

		/** Ends in rings on water, or in a splash on hard ground. */
		@Override
		void land(HdField field)
		{
			dead = true;
			if (pool)
			{
				field.add(new Rings.Wave(field, x, y, field.between(9, 18), 0.55, 0.8, 0));
			}
			else if (field.chance(CROWN_SHARE))
			{
				field.add(new Crown(field, x, y, size, rgb));
			}
		}

		/** A thin streak along the way it falls. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			if (canvas.find(x - vx * tailSeconds, y - vy * tailSeconds, z - vz * tailSeconds, tail))
			{
				canvas.dash(tail.x, tail.y, at.x, at.y, size * at.scale, rgb, alpha);
			}
		}
	}

	/** The crown a raindrop makes where it lands: a small ring and four drops jumping out of it. */
	static final class Crown extends Bit
	{
		private static final int DROP_COUNT = 4;

		/** A crown this big. */
		Crown(HdField field, double x, double y, double size, int rgb)
		{
			super(field, x, y, 0);
			this.size = size;
			this.rgb = rgb;
			life = 0.32;
		}

		/** Stays where it landed. */
		@Override
		void move(HdField field, double dt)
		{
		}

		/** Its ring lies on the ground. */
		@Override
		boolean marksGround(HdCanvas canvas)
		{
			return true;
		}

		/** The ring, spreading out. */
		@Override
		void drawGround(HdCanvas canvas)
		{
			canvas.ring(x, y, 0, size * (3 + 14 * Motion.easeOut(done())), 0.9, rgb, 0.55 * (1 - done()));
		}

		/** Four droplets thrown up from it, except on Low. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double u = done();
			double k = at.scale * size;
			double hop = u * (1 - u) * k;
			for (int i = 0; canvas.isLit() && i < DROP_COUNT; i++)
			{
				double out = phase + i * Math.PI / 2;
				double far = Math.cos(out) * 5.5 * u * k;
				canvas.streak(at.x + far * 0.5, at.y - 9 * hop, at.x + far,
					at.y + Math.sin(out) * 2 * u * k - 20 * hop, 1.1, Paints.PURE_WHITE, 0.7 * (1 - u));
			}
		}
	}
}
