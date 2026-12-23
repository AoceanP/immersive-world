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

import com.immersiveworld.kit.paint.Colours;

/** What a footstep, a step beside water and a teleport look like on each kind of ground. */
public final class Steps
{
	private static final int[] GRASS_GREENS =
	{
		0x5DBB47, 0x7CC653, 0x4A9A3A
	};
	private static final int EARTH_COLOUR = 0x7A5A3C;
	private static final int STONE_GRIT = 0xA9A9B2;
	private static final int SNOW_GLITTER = 0xEAF4FF;
	/** How much more a running step kicks up than a walking one. */
	private static final double RUNNING_KICK = 1.7;
	/** How long a print in dirt lasts, for each second one lasts in sand or snow. */
	private static final double DIRT_PRINT_SHARE = 0.4;

	/** Not used: this only holds recipes. */
	private Steps()
	{
	}

	/** The kinds of ground a step can land on, with the colour of the dust each one kicks up. */
	public enum Ground
	{
		GRASS(0xB4BE86), SAND(Paints.SAND_DUST), DIRT(0xA88462), SNOW(0xF4F8FF), STONE(0xBDBAB2), WOOD(0xD2B48A),
		WATER(0xDDEFF8);

		final int dust;

		/** Stores its dust's colour. */
		Ground(int dust)
		{
			this.dust = dust;
		}
	}

	/** One footstep: what it kicks up when puffs are on, and the print it leaves for this many seconds. */
	public static void foot(HdField field, Ground ground, double x, double y, double heading, boolean running,
		double amount, double printSeconds, boolean puffs)
	{
		if (printSeconds > 0)
		{
			print(field, ground, x, y, heading, printSeconds);
		}
		if (puffs)
		{
			kickUp(field, ground, x, y, heading, running ? RUNNING_KICK : 1, amount);
		}
		else if (ground == Ground.WATER)
		{
			ripples(field, x, y);
		}
	}

	/** The print it leaves, on ground soft enough to take one. */
	private static void print(HdField field, Ground ground, double x, double y, double heading, double seconds)
	{
		switch (ground)
		{
			case SAND:
				field.addPrint(new Print(field, x, y, heading, seconds, 0.42, 0x94733E, 0xF0DDA8));
				break;
			case DIRT:
				field.addPrint(new Print(field, x, y, heading, seconds * DIRT_PRINT_SHARE, 0.24, 0x3F2E1E, 0x8C7050));
				break;
			case SNOW:
				field.addPrint(new Print(field, x, y, heading, seconds, 0.6, 0x8796B2, Paints.PURE_WHITE));
				break;
			default:
				break;
		}
	}

	/** What it kicks up, more when running. */
	private static void kickUp(HdField field, Ground ground, double x, double y, double heading, double more,
		double amount)
	{
		double back = heading + Math.PI;
		double some = more * amount;
		switch (ground)
		{
			case GRASS:
				blades(field, x, y, back, 1.3, atLeastOne(4 * some));
				break;
			case SAND:
				dust(field, ground, x, y, back, more, atLeastOne(3 * some), 0.38, 20);
				bits(field, x, y, atLeastOne(4 * some), ground.dust, 1.2, 1.2);
				break;
			case DIRT:
				dust(field, ground, x, y, back, more, atLeastOne(3 * some), 0.36, 20);
				bits(field, x, y, atLeastOne(3 * some), EARTH_COLOUR, 1.4, 2.4);
				break;
			case SNOW:
				dust(field, ground, x, y, back, more, atLeastOne(3 * some), 0.6, 17);
				for (int i = atLeastOne(6 * some); i > 0; i--)
				{
					Fires.Glitter speck = new Fires.Glitter(field, x, y, 2);
					speck.thrown(back + field.near(1), field.between(20, 60), field.between(50, 110));
					sparkle(field, speck, 190, field.between(0.8, 1.4));
				}
				break;
			case STONE:
				dust(field, ground, x, y, back, more, atLeastOne(some), 0.2, 16);
				bits(field, x, y, atLeastOne(2 * some), STONE_GRIT, 1.5, 1.5);
				break;
			case WOOD:
				dust(field, ground, x, y, back, more, atLeastOne(some), 0.2, 17);
				break;
			default:
				splash(field, x, y, heading, atLeastOne(6 * some));
				break;
		}
	}

	/** Rounds a count, but never down to none, so a low density still shows something. */
	private static int atLeastOne(double count)
	{
		return Math.max(1, (int) Math.round(count));
	}

	/** Rolls of dust behind the foot. */
	private static void dust(HdField field, Ground ground, double x, double y, double back, double more, int count,
		double strength, double last)
	{
		for (int i = 0; i < count; i++)
		{
			Roll roll = new Roll(field, x, y, back + field.near(1.1), field.between(18, 46) * more, ground.dust);
			roll.alpha = strength;
			roll.last = last;
			field.add(roll);
		}
	}

	/** Crumbs of sand, earth or stone. */
	private static void bits(HdField field, double x, double y, int count, int rgb, double small, double big)
	{
		for (int i = 0; i < count; i++)
		{
			field.add(new Fires.Grit(field, x, y, field.between(small, big), rgb));
		}
	}

	/** Blades of grass, flicked up behind the foot. */
	private static void blades(HdField field, double x, double y, double back, double spread, int count)
	{
		for (int i = 0; i < count; i++)
		{
			Leaves.Blade blade = new Leaves.Blade(field, x, y, field.pick(GRASS_GREENS));
			blade.thrown(back + field.near(spread), field.between(22, 60), field.between(60, 108));
			field.add(blade);
		}
	}

	/** Lets a speck of snow go, pulled down this hard and shining this long. */
	private static void sparkle(HdField field, Fires.Glitter speck, double pull, double seconds)
	{
		speck.gravity = pull;
		speck.drag = 1;
		speck.life = seconds;
		speck.rgb = SNOW_GLITTER;
		field.add(speck);
	}

	/** A step into water: drops thrown forward, two ripples and a little spray. */
	private static void splash(HdField field, double x, double y, double heading, int count)
	{
		for (int i = 0; i < count; i++)
		{
			double out = i * 2 * Math.PI / count;
			double speed = field.between(25, 55);
			Waters.Drop drop = new Waters.Drop(field, x, y, 1, field.between(1.4, 2.2), Paints.SPLASH_COLOUR);
			drop.going(Math.cos(out) * speed + Math.cos(heading) * 25, Math.sin(out) * speed + Math.sin(heading) * 25,
				field.between(95, 175));
			field.add(drop);
		}
		ripples(field, x, y);
		Roll spray = new Roll(field, x, y, heading + Math.PI, 12, 0xF4FBFF);
		spray.alpha = 0.26;
		spray.last = 15;
		field.add(spray);
	}

	/** Two ripples, one after the other. */
	private static void ripples(HdField field, double x, double y)
	{
		field.add(new Rings.Wave(field, x, y, 62, 0.6, 1.2, 1));
		field.after(0.14, () -> field.add(new Rings.Wave(field, x, y, 42, 0.4, 1.2, 0)));
	}

	/** The ripples a step beside water sets off on it. */
	public static void shore(HdField field, double x, double y)
	{
		field.add(new Rings.Wave(field, x, y, 66, 0.5, 1.5, 1));
		field.after(0.22, () -> field.add(new Rings.Wave(field, x, y, 46, 0.32, 1.3, 0)));
	}

	/** Landing from a teleport: a ring of dust that curls outward, and a low wreath of mist. */
	public static void arrive(HdField field, Ground ground, double x, double y, double amount)
	{
		if (ground == Ground.WATER)
		{
			Waters.plop(field, x, y, 1.25);
		}
		else
		{
			int rolls = atLeastOne(16 * amount);
			for (int i = 0; i < rolls; i++)
			{
				double out = i * 2 * Math.PI / rolls;
				Roll roll = new Roll(field, x + Math.cos(out) * 8, y + Math.sin(out) * 8,
					out + field.near(0.12) + 0.35, field.between(170, 215), ground.dust);
				roll.first = 9;
				roll.last = 34;
				roll.alpha = ground == Ground.SNOW ? 0.5 : 0.36;
				roll.life = field.between(1, 1.5);
				roll.curl = 1.4;
				field.add(roll);
			}
			debris(field, ground, x, y, amount);
		}
		for (int i = 0; i < 6; i++)
		{
			double out = i * Math.PI / 3;
			Mist wreath = new Mist(field, x + Math.cos(out) * 46, y + Math.sin(out) * 46,
				Colours.blend(ground.dust, Paints.PURE_WHITE, 0.55), 0.13, 3);
			wreath.life = field.between(1.9, 2.5);
			wreath.size = 62;
			wreath.speed = 10;
			field.add(wreath);
		}
	}

	/** The grass, snow or crumbs a landing throws up. */
	private static void debris(HdField field, Ground ground, double x, double y, double amount)
	{
		switch (ground)
		{
			case GRASS:
				for (int i = atLeastOne(14 * amount); i > 0; i--)
				{
					double out = field.turn();
					Leaves.Blade blade = new Leaves.Blade(field, x + Math.cos(out) * 14, y + Math.sin(out) * 14,
						field.pick(GRASS_GREENS));
					blade.thrown(out + 0.7, field.between(50, 120), field.between(90, 210));
					blade.gravity = 330;
					blade.drag = 1.1;
					blade.life = field.between(1.6, 2.4);
					field.add(blade);
				}
				break;
			case SNOW:
				for (int i = atLeastOne(22 * amount); i > 0; i--)
				{
					Fires.Glitter speck = new Fires.Glitter(field, x, y, 4);
					speck.thrown(field.turn(), field.between(60, 130), field.between(60, 170));
					sparkle(field, speck, 210, field.between(1, 1.7));
				}
				break;
			case WOOD:
				break;
			default:
				bits(field, x, y, atLeastOne(9 * amount), ground == Ground.DIRT ? EARTH_COLOUR : ground.dust, 1.4, 2.4);
				break;
		}
	}
}
