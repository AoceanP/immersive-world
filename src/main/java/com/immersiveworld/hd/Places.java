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
import com.immersiveworld.kit.paint.Ramp;

/** What each kind of place adds to the air around it. Every method adds one thing at a spot, or near one. */
public final class Places
{
	/** How often a falling leaf brings the tree's rare cone, acorn or coconut down with it. */
	static final double NUT_CHANCE = 1 / 300.0;
	/** The same for a frond: palms drop far fewer of them, so it comes about as often as from any other tree. */
	static final double FROND_NUT_CHANCE = 1 / 80.0;
	/** How far upwind things that drift start, so they blow into view instead of out of it. */
	private static final double UPWIND_START = 120;
	private static final int LITTER_DUST = 0xA79A72;
	private static final int[] SPARK_COLOURS =
	{
		0xFFD27A, 0xFFB04A, 0xFF8A2A
	};
	private static final int[] LAVA_COLOURS =
	{
		0xFFB04A, 0xFF8A2A, 0xFF6A1E
	};
	private static final int[] ASH_GREYS =
	{
		0x7D7873, 0x948E88, 0x5E5955
	};
	private static final int HOT_ASH = 0xC0673A;
	/** Each butterfly's wings, then their rims. */
	private static final int[][] BUTTERFLY_COLOURS =
	{
		{
			0xF4F2EA, 0x4A4640
		},
		{
			0xF5D547, 0x4A3410
		},
		{
			0xF08A3C, 0x3A1C0C
		},
		{
			0x7FB2F0, 0x1E2C50
		}
	};
	private static final int GHOST_GREEN = 0x9FF5D8;
	private static final int GHOST_BLUE = 0xC4D4FF;
	/** The mist, drops, rings and glints of a fountain that runs with blood. */
	private static final int BLOOD_MIST = 0xB0302A;
	private static final int BLOOD_DROP = 0x9E1414;
	private static final int BLOOD_RING = 0xC23A32;
	private static final int BLOOD_GLINT = 0xFFC4BC;
	private static final int BREATH_PUFFS = 8;
	private static final Ramp FIRE_SMOKE = new Ramp(0xB0764A).then(0.16, 0x7A716A).then(1, 0xA8A5A0);

	/** Not used: this only holds recipes. */
	private Places()
	{
	}

	/** Falling snow: mostly small far flakes, some near ones, and a few with arms. */
	public static void snow(HdField field, double x, double y)
	{
		boolean far = field.chance(0.62);
		boolean arms = !far && field.chance(0.26);
		Wind wind = field.getWind();
		field.add(new Skies.Flake(field, x - wind.alongX() * UPWIND_START, y - wind.alongY() * UPWIND_START,
			field.between(420, 620), far ? field.between(1.2, 1.9) : field.between(2.3, 3.2), field.between(52, 88),
			Paints.PURE_WHITE, far ? 0.75 : 0.95, arms));
	}

	/** Loose snow blown along the ground. */
	public static void snowDrift(HdField field, double x, double y)
	{
		thread(field, x, y, field.between(3, 14), 210, 1.1, Paints.PURE_WHITE, 0.6);
	}

	/** Sand blown along the ground in a long thread. */
	public static void sand(HdField field, double x, double y)
	{
		thread(field, x, y, field.between(4, 30), field.between(230, 310), field.between(0.9, 1.5), 0xFBF1D6, 0.7);
	}

	/** Starts a thread upwind of a spot. */
	private static void thread(HdField field, double x, double y, double height, double speed, double width, int rgb,
		double strength)
	{
		Wind wind = field.getWind();
		field.add(new Skies.Thread(field, x - wind.alongX() * UPWIND_START, y - wind.alongY() * UPWIND_START, height,
			speed, width, rgb, strength));
	}

	/** Low dust rolling over the sand. */
	public static void sandDust(HdField field, double x, double y)
	{
		Wind wind = field.getWind();
		double speed = field.between(80, 130);
		Fires.Smoke dust = new Fires.Smoke(field, x - wind.alongX() * UPWIND_START, y - wind.alongY() * UPWIND_START, 6,
			16, 48, 0xF0DDAE, 0.17);
		dust.going(wind.alongX() * speed, wind.alongY() * speed, 0);
		dust.life = field.between(1.4, 2.2);
		dust.fadeIn = 0.3;
		dust.fadeOutFrom = 0.4;
		dust.shine = 0.1;
		field.add(dust);
	}

	/** The rare little whirl of sand. */
	public static void whirl(HdField field, double x, double y)
	{
		field.add(new Skies.Whirl(field, x, y, field.between(100, 130)));
	}

	/** Pollen in a meadow. */
	public static void pollen(HdField field, double x, double y)
	{
		mote(field, x, y, field.between(20, 150), 9, field.between(1, 6), 0.7, field.between(0.9, 1.5), 0xFFF0A8, 4, 6);
	}

	/** Dust in the light of a room. */
	public static void roomDust(HdField field, double x, double y)
	{
		mote(field, x, y, field.between(30, 200), 6, field.near(3), 0, field.between(0.7, 1.15), 0xFFE9BC, 5, 8);
	}

	/** Dust lit up around a torch underground. */
	public static void torchDust(HdField field, double x, double y, double top)
	{
		mote(field, x + field.near(90), y + field.near(90), top * field.between(0.3, 1.3), 7, field.between(3, 9), 0,
			field.between(0.8, 1.2), 0xFFD08A, 3, 6);
	}

	/** A glowing spore rising from a fungus. */
	public static void spore(HdField field, double x, double y, double top)
	{
		mote(field, x + field.near(28), y + field.near(28), top * field.between(0.5, 1), 9, field.between(9, 20), 0,
			field.between(1.1, 1.8), 0x8FF0C4, 3.5, 5.5);
	}

	/** Adds a speck that lives between these many seconds. */
	private static void mote(HdField field, double x, double y, double z, double drift, double rise, double light,
		double size, int rgb, double shortest, double longest)
	{
		Skies.Mote mote = new Skies.Mote(field, x, y, z, drift, rise, light, size, rgb);
		mote.life = field.between(shortest, longest);
		field.add(mote);
	}

	/** A dandelion seed. */
	public static void seed(HdField field, double x, double y)
	{
		field.add(new Skies.Seed(field, x, y, field.between(10, 80)));
	}

	/** A butterfly. */
	public static void butterfly(HdField field, double x, double y)
	{
		int[] wings = BUTTERFLY_COLOURS[(int) field.between(0, BUTTERFLY_COLOURS.length)];
		field.add(new Creatures.Butterfly(field, x, y, field.between(40, 100), wings[0], wings[1]));
	}

	/** An ember rising off lava. */
	public static void lavaEmber(HdField field, double x, double y)
	{
		Fires.Ember ember = new Fires.Ember(field, x, y, 2, field.between(2.4, 4.2), field.pick(LAVA_COLOURS));
		ember.going(field.near(14), field.near(14), field.between(60, 115));
		ember.drag = 0.3;
		ember.life = field.between(1.6, 2.8);
		field.add(ember);
	}

	/** Lava glowing brighter for a moment. */
	public static void lavaGlow(HdField field, double x, double y)
	{
		field.add(new Rings.Pool(field, x, y, field.between(50, 90), 0xFF8A2A, 0.34, field.between(2, 3.4)));
	}

	/** A bubble of lava that swells and pops, throwing sparks. */
	public static void lavaBubble(HdField field, double x, double y)
	{
		field.add(new Waters.Bubble(field, x, y, field.between(6, 10), field.between(0.8, 1.2), 0xFFA040, () ->
		{
			field.add(new Fires.Flash(field, x, y, 6, 20, 0xFFC060));
			Rings.Ring ring = new Rings.Ring(field, x, y, 0, 5, 30, 0xFFC46A, 0.7);
			ring.life = 0.6;
			ring.line = 1.8;
			field.add(ring);
			for (int i = 0; i < 5; i++)
			{
				Fires.Ember spark = new Fires.Ember(field, x, y, 4, 3, 0xFFB04A);
				spark.thrown(i * 2 * Math.PI / 5, 30, field.between(90, 150));
				spark.gravity = 260;
				field.add(spark);
			}
		}));
	}

	/** Ash drifting down, some of it still hot. */
	public static void ash(HdField field, double x, double y)
	{
		Wind wind = field.getWind();
		field.add(new Skies.Flake(field, x - wind.alongX() * UPWIND_START, y - wind.alongY() * UPWIND_START,
			field.between(380, 560), field.between(1.2, 2.2), field.between(30, 52),
			field.chance(0.16) ? HOT_ASH : field.pick(ASH_GREYS), 0.75, false));
	}

	/** Light sliding over the water. */
	public static void shimmer(HdField field, double x, double y)
	{
		field.add(new Waters.Shimmer(field, x, y));
	}

	/** A glint on water. */
	public static void glint(HdField field, double x, double y, double z)
	{
		glint(field, x, y, z, false);
	}

	/** A glint wherever z is; a fountain of blood shines pink. */
	public static void glint(HdField field, double x, double y, double z, boolean blood)
	{
		field.add(new Fires.Glint(field, x, y, z, field.between(4, 8), blood ? BLOOD_GLINT : 0xF4FBFF));
	}

	/** A slow ripple crossing still water. */
	public static void ripple(HdField field, double x, double y)
	{
		field.add(new Rings.Wave(field, x, y, field.between(40, 80), 0.24, 2.6, 0));
	}

	/** Mist over open water. */
	public static void waterMist(HdField field, double x, double y)
	{
		field.add(new Mist(field, x, y, 0xD8E6EC, 0.085, 5));
	}

	/** Mist over a swamp. */
	public static void swampMist(HdField field, double x, double y)
	{
		field.add(new Mist(field, x, y, 0xB9C8B4, 0.14, 5));
	}

	/** Mist along a cave's floor, where hardly any wind blows. */
	public static void caveMist(HdField field, double x, double y)
	{
		Mist mist = new Mist(field, x, y, 0x9AA6B0, 0.13, 5);
		mist.speed = 10;
		field.add(mist);
	}

	/** Mist that rain leaves hanging low. */
	public static void rainMist(HdField field, double x, double y)
	{
		Mist mist = new Mist(field, x, y, 0xB9C4CC, 0.1, 5);
		mist.speed = 40;
		field.add(mist);
	}

	/** A firefly. */
	public static void firefly(HdField field, double x, double y)
	{
		field.add(new Creatures.Firefly(field, x, y));
	}

	/** A bubble rising in a swamp, that leaves a ring. */
	public static void swampBubble(HdField field, double x, double y)
	{
		field.add(new Waters.Bubble(field, x, y, field.between(3.5, 6), field.between(1, 1.8), 0x7E9A78, () ->
		{
			Rings.Wave ring = new Rings.Wave(field, x, y, field.between(26, 42), 0.45, 1.2, 0);
			ring.rgb = 0xB9CDB4;
			field.add(ring);
		}));
	}

	/** One breath in the cold: a string of small puffs that hang and drift off on the wind. */
	public static void breath(HdField field, double x, double y, double z, double facing, double amount)
	{
		int puffs = Math.max(2, (int) Math.round(BREATH_PUFFS * Math.min(1, amount)));
		for (int i = 0; i < puffs; i++)
		{
			field.after(i * 0.05, () ->
			{
				Fires.Smoke puff = new Fires.Smoke(field, x, y, z, 3, field.between(12, 19), 0xF2F6FF, 0.3);
				puff.thrown(facing, field.between(34, 46), field.between(2, 10));
				puff.drag = 1.8;
				puff.push = 26;
				puff.curl = field.near(0.7);
				puff.life = field.between(1.1, 1.7);
				puff.fadeIn = 0.1;
				puff.fadeOutFrom = 0.2;
				puff.shine = 0.4;
				field.add(puff);
			});
		}
	}

	/** Whatever this kind of tree drops, from somewhere in its leaves. Once in a long while, something rarer. */
	public static void tree(HdField field, TreeLook look, double x, double y, double top, double wide)
	{
		double up = field.between(0, 1);
		double out = field.turn();
		double far = wide * Math.sqrt(field.between(0, 1)) * (1 - up * look.pointed());
		double fromX = x + Math.cos(out) * far;
		double fromY = y + Math.sin(out) * far;
		double fromZ = top * Motion.lerp(look.low(), 0.92, up);
		switch (look.drop)
		{
			case NEEDLES:
				field.add(new Leaves.Needles(field, look, fromX, fromY, fromZ));
				if (look == TreeLook.SNOWY_PINE && field.chance(0.18))
				{
					snowfall(field, fromX, fromY, fromZ);
				}
				break;
			case SPRIG:
				field.add(new Leaves.Needles(field, look, fromX, fromY, fromZ));
				break;
			case FROND:
				field.add(new Leaves.Frond(field, look, x + (fromX - x) * 0.6, y + (fromY - y) * 0.6, top * 0.82));
				break;
			default:
				field.add(new Leaves.Leaf(field, look, fromX, fromY, fromZ));
				break;
		}
		double chance = look.drop == TreeLook.Drop.FROND ? FROND_NUT_CHANCE : NUT_CHANCE / look.plenty();
		if (look.nut() != null && field.chance(chance))
		{
			nut(field, look, x, y, top, wide);
		}
	}

	/** The rare cone, acorn or coconut, from out near the edge of the tree so it can be seen to fall. */
	static void nut(HdField field, TreeLook look, double x, double y, double top, double wide)
	{
		double out = field.turn();
		double heading = Math.cos(out);
		double side = Math.sin(out);
		Leaves.Nut nut = new Leaves.Nut(field, look.nut(), x + heading * wide * 0.55, y + side * wide * 0.55,
			top * 0.7, LITTER_DUST);
		nut.going(heading * 22, side * 22, 0);
		field.add(nut);
	}

	/** A little snow slipping off a branch. */
	private static void snowfall(HdField field, double x, double y, double z)
	{
		Wind wind = field.getWind();
		for (int i = 0; i < 7; i++)
		{
			Fires.Glitter speck = new Fires.Glitter(field, x + field.near(9), y + field.near(9), z);
			speck.going(field.near(8) + wind.alongX() * 24, field.near(8) + wind.alongY() * 24, field.between(-34, -8));
			speck.gravity = 14;
			speck.sway = 9;
			speck.life = field.between(1.8, 3);
			speck.rgb = 0xF0F7FF;
			field.add(speck);
		}
	}

	/** A drip from a tree, an eave or a cave's roof. */
	public static void drip(HdField field, double x, double y, double z, int rgb)
	{
		field.add(new Waters.Drip(field, x, y, z, rgb));
	}

	/** A ghostlight near a dead tree. */
	public static void ghost(HdField field, double x, double y, double top)
	{
		field.add(new Creatures.Ghost(field, x + field.near(90), y + field.near(90), top * field.between(0.2, 0.55),
			field.chance(0.6) ? GHOST_GREEN : GHOST_BLUE));
	}

	/** Mist among dead trees. */
	public static void graveMist(HdField field, double x, double y)
	{
		field.add(new Mist(field, x + field.near(150), y + field.near(110), 0xA9B8BA, 0.15, 5));
	}

	/** Smoke curling off a fire and leaning with the wind. Flame is how far up the fire burns, as a share of top. */
	public static void fireSmoke(HdField field, double x, double y, double top, double flame, double size)
	{
		Fires.Smoke smoke = new Fires.Smoke(field, x + field.near(9), y + field.near(9),
			top * flame * field.between(1, 1.24), 9 * size, field.between(38, 54) * size, 0xA8A5A0, 0.2);
		smoke.going(field.near(6), field.near(6), field.between(50, 72));
		smoke.drag = 0.16;
		smoke.push = 17 * field.getWind().gust(x, y) + 5;
		smoke.curl = field.near(0.5);
		smoke.wobble = 14;
		smoke.life = field.between(2.8, 4);
		smoke.ramp = FIRE_SMOKE;
		smoke.fadeIn = 0.2;
		smoke.fadeOutFrom = 0.3;
		field.add(smoke);
	}

	/** A spark off a fire. */
	public static void fireSpark(HdField field, double x, double y, double top, double flame, double size)
	{
		Wind wind = field.getWind();
		double gust = 20 * wind.gust(x, y);
		Fires.Ember spark = new Fires.Ember(field, x + field.near(18 * size), y + field.near(18 * size),
			top * flame * field.between(0.58, 1.16), field.between(2, 3.4), field.pick(SPARK_COLOURS));
		spark.going(field.near(16) + wind.alongX() * gust, field.near(16) + wind.alongY() * gust,
			field.between(85, 150));
		spark.drag = 0.35;
		spark.life = field.between(1, 2);
		field.add(spark);
	}

	/** Hot air shimmering over a fire. */
	public static void fireHaze(HdField field, double x, double y, double top, double flame, double size)
	{
		field.add(new Fires.Haze(field, x + field.near(14 * size), y + field.near(14 * size), top * flame * 1.08,
			size));
	}

	/** Fine mist over a fountain's water, or at the foot of a waterfall. */
	public static void spray(HdField field, double x, double y, double z, boolean blood)
	{
		Fires.Smoke mist = new Fires.Smoke(field, x, y, z, 14, field.between(38, 58), blood ? BLOOD_MIST : 0xE8F4FF,
			0.27);
		mist.going(field.near(5), field.near(5), field.between(2, 9));
		mist.push = 13 * field.getWind().gust(x, y);
		mist.life = field.between(2.2, 3.4);
		mist.fadeIn = 0.25;
		mist.fadeOutFrom = 0.35;
		mist.shine = 0.3;
		field.add(mist);
	}

	/** Water falling from {x, y, height} on one level of a fountain to {x, y, height} on the water below it. */
	public static void spill(HdField field, double x, double y, double[] fall, boolean blood)
	{
		Waters.Spill drop = new Waters.Spill(field, x + fall[0], y + fall[1], fall[2] + 2, fall[5]);
		double rise = field.between(15, 60);
		double time = (rise + Math.sqrt(rise * rise + 2 * drop.gravity * (fall[2] + 2 - fall[5]))) / drop.gravity;
		double speed = Math.hypot(fall[3] - fall[0], fall[4] - fall[1]) / time;
		double out = Math.atan2(fall[4] - fall[1], fall[3] - fall[0]);
		if (blood)
		{
			drop.rgb = BLOOD_DROP;
			drop.ripple = BLOOD_RING;
		}
		drop.thrown(out, speed, rise);
		field.add(drop);
	}

	/** The glow of a fungus on the ground around it. */
	public static void fungusGlow(HdField field, double x, double y, double top)
	{
		Rings.Pool glow = new Rings.Pool(field, x, y, 80, 0x5FD8B0, 0.2, 3.6);
		glow.source = top + 10;
		field.add(glow);
	}

	/** Three bats crossing together, a moment apart. */
	public static void bats(HdField field, double x, double y, double heading)
	{
		for (int i = 0; i < 3; i++)
		{
			field.after(i * 0.22 + field.between(0, 0.1), () -> field.add(new Creatures.Bat(field, x + field.near(90),
				y + field.near(90), field.between(140, 230), heading + field.near(0.35))));
		}
	}

	/** A fish leaping out of a pool, with a splash where it breaks the water. */
	public static void leap(HdField field, double x, double y, double heading, double size, Portrait portrait)
	{
		double back = Creatures.Leap.LEAP_DISTANCE / 2;
		double fromX = x - Math.cos(heading) * back;
		double fromY = y - Math.sin(heading) * back;
		Waters.plop(field, fromX, fromY, 0.55);
		field.add(new Creatures.Leap(field, fromX, fromY, heading, size, portrait));
	}

	/** A fish touching the surface: two small rings. */
	public static void rise(HdField field, double x, double y)
	{
		field.add(new Rings.Wave(field, x, y, 30, 0.42, 1.2, 0));
		field.after(0.25, () -> field.add(new Rings.Wave(field, x, y, 22, 0.3, 1, 0)));
	}

	/** A raindrop that lands on this spot, leaning with the wind. Push is how windy its weather is, 1 for rain. */
	public static void rain(HdField field, double landX, double landY, double z, double fall, double push, int rgb,
		boolean pool)
	{
		Wind wind = field.getWind();
		double lean = (60 + 170 * wind.gust(landX, landY)) * push;
		double seconds = z / fall;
		Skies.Rain drop = new Skies.Rain(field, landX - wind.alongX() * lean * seconds,
			landY - wind.alongY() * lean * seconds, z, fall, field.between(0, 1), rgb, pool);
		drop.vx = wind.alongX() * lean;
		drop.vy = wind.alongY() * lean;
		field.add(drop);
	}
}
