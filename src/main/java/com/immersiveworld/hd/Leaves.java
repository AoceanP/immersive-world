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
import com.immersiveworld.kit.paint.Shapes;
import java.awt.BasicStroke;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.Rectangle2D;

/** What falls from trees, and the blades of grass a boot kicks up. */
final class Leaves
{
	/** Leaf outlines, each lying along the x axis with its tip at 1. */
	private static final Shape PLAIN_LEAF = Shapes.broadLeaf();
	private static final Shape OAK_LEAF = lobes(1, 0, 0.98, 0.32, 0.62, 0.26, 0.6, 0.62, 0.24, 0.32, 0.2, 0.68, -0.14,
		0.3, -0.3, 0.52, -0.52, 0.18, -0.8, 0.16, -1, 0);
	private static final Shape MAPLE_LEAF = points(1, 0, 0.72, 0.13, 0.74, 0.27, 0.42, 0.2, 0.52, 0.52, 0.68, 0.6, 0.45,
		0.68, 0.42, 0.9, 0.16, 0.66, 0, 0.4, -0.12, 0.62, -0.38, 0.74, -0.36, 0.5, -0.62, 0.42, -0.44, 0.2, -0.6, 0);
	/** A leaf's middle vein and the six that branch off it. */
	private static final Shape LEAF_VEINS = veins();
	/** Where the light on a leaf starts and ends. */
	private static final Point2D SHADED_SIDE = new Point2D.Double(-1, -0.5);
	private static final Point2D SUNNY_SIDE = new Point2D.Double(1, 0.5);
	private static final int SUN_COLOUR = 0xFFF0B0;
	private static final int LEAF_BACK = 0xE4E8C0;

	/** Not used: this only holds the kinds. */
	private Leaves()
	{
	}

	/** An outline with rounded lobes, from its top half given as x, y pairs: a start, then a curve's middle and end. */
	private static Shape lobes(double... half)
	{
		Path2D path = new Path2D.Double();
		int last = half.length / 2 - 1;
		path.moveTo(half[0], half[1]);
		for (int i = 1; i < last; i += 2)
		{
			path.quadTo(half[2 * i], half[2 * i + 1], half[2 * i + 2], half[2 * i + 3]);
		}
		for (int i = last - 1; i > 0; i -= 2)
		{
			path.quadTo(half[2 * i], -half[2 * i + 1], half[2 * i - 2], -half[2 * i - 1]);
		}
		path.closePath();
		return path;
	}

	/** An outline with sharp points, from its top half given as x, y pairs. */
	private static Shape points(double... half)
	{
		Path2D path = new Path2D.Double();
		int count = half.length / 2;
		path.moveTo(half[0], half[1]);
		for (int i = 1; i < count; i++)
		{
			path.lineTo(half[2 * i], half[2 * i + 1]);
		}
		for (int i = count - 2; i > 0; i--)
		{
			path.lineTo(half[2 * i], -half[2 * i + 1]);
		}
		path.closePath();
		return path;
	}

	/** Draws a leaf's veins once, for every leaf to share. */
	private static Shape veins()
	{
		Path2D path = new Path2D.Double();
		path.moveTo(-1.35, 0.06);
		path.quadTo(-0.4, -0.05, 0.85, 0);
		for (int i = 0; i < 3; i++)
		{
			double x = -0.45 + i * 0.4;
			path.moveTo(x, 0);
			path.lineTo(x + 0.26, 0.3);
			path.moveTo(x, 0);
			path.lineTo(x + 0.26, -0.3);
		}
		return path;
	}

	/**
	 * Anything light that falls from a tree. It swings from side to side, hangs for a moment at each end of the swing
	 * and leans with the gusts; then it lies on the ground, where a strong gust shuffles it along.
	 */
	abstract static class Falling extends Bit
	{
		/** Where it is in its swing, how fast it swings, how far, and along which line. */
		double swing;
		double pace;
		double reach;
		private final double sideX;
		private final double sideY;
		/** How easily the wind carries it, how fast it drops, how long it lies there and how wide its shadow is. */
		double light = 1;
		double drop;
		double stay = 4;
		double shadow = 9;

		/** Something about to fall from a spot in a tree. */
		Falling(HdField field, double x, double y, double z)
		{
			super(field, x, y, z);
			double line = field.turn();
			sideX = Math.cos(line);
			sideY = Math.sin(line);
			swing = field.turn();
			pace = field.between(1.7, 2.6);
			reach = field.between(34, 58);
			spinRate = field.near(0.8);
			flipRate = field.between(1.2, 2.6) * field.side();
			life = 40;
		}

		/** Swings down on the wind. On the ground, a strong gust still shuffles it along. */
		@Override
		void move(HdField field, double dt)
		{
			Wind wind = field.getWind();
			double gust = wind.gust(x, y);
			if (resting)
			{
				double push = Math.max(0, gust - 0.8) * 260 * shuffle();
				x += wind.alongX() * push * dt;
				y += wind.alongY() * push * dt;
				spin += push * 0.05 * dt;
				return;
			}
			swing += pace * dt;
			double side = Math.cos(swing);
			double carried = 62 * gust * light;
			x += (wind.alongX() * carried + sideX * reach * side) * dt;
			y += (wind.alongY() * carried + sideY * reach * side) * dt;
			z -= drop * (0.55 + 0.75 * Math.abs(side)) * dt;
			flip += flipRate * (0.6 + gust) * dt;
			spin += (spinRate + side * 0.9) * dt;
			if (z <= 0)
			{
				land(field);
			}
		}

		/** Comes to rest lying flat, and stays a while. */
		@Override
		void land(HdField field)
		{
			z = 0;
			resting = true;
			flip = Math.round(flip / Math.PI) * Math.PI;
			life = age + stay;
		}

		/** How far a strong gust shuffles it once it's down. */
		double shuffle()
		{
			return light;
		}

		/** Fades in as it leaves the tree and out as it's forgotten on the ground. */
		final double shown()
		{
			return Motion.clamp(age / 0.5) * Motion.clamp((life - age) / 1.2);
		}

		/** How flat it looks: it turns over as it falls, and lies flat on the ground. */
		final double flatness()
		{
			return Math.max(0.14, Math.abs(Math.cos(flip))) * (resting ? 0.62 : 1);
		}

		/** Its shadow is only drawn on High. */
		@Override
		boolean marksGround(HdCanvas canvas)
		{
			return canvas.isDetailed();
		}

		/** Its shadow, fainter the higher it is. */
		@Override
		void drawGround(HdCanvas canvas)
		{
			double wide = shadow * (resting ? 0.8 : 1 + z / 160);
			canvas.shadow(x, y, wide, 0.42 * shown() * (1 - Motion.clamp(z / 420)));
		}
	}

	/** A leaf with its tree's own shape, lit on one side, with veins on High. A magic one glows and sheds light. */
	static final class Leaf extends Falling
	{
		private final TreeLook look;

		/** A leaf from this kind of tree. */
		Leaf(HdField field, TreeLook look, double x, double y, double z)
		{
			super(field, x, y, z);
			this.look = look;
			size = look.size;
			drop = field.between(34, 52);
			rgb = look.colour(field);
		}

		/** Falls like any leaf. One from a magic tree sheds glitter. */
		@Override
		void move(HdField field, double dt)
		{
			super.move(field, dt);
			if (glows() && !resting && field.chance(dt * 5))
			{
				Fires.Glitter bit = new Fires.Glitter(field, x, y, z);
				bit.going(field.near(5), field.near(5), field.between(-14, -4));
				bit.life = field.between(0.8, 1.4);
				bit.rgb = rgb;
				field.add(bit);
			}
		}

		/** Whether it's a magic leaf. */
		private boolean glows()
		{
			return look.drop == TreeLook.Drop.GLOWING_LEAF;
		}

		/** Its outline. */
		private Shape outline()
		{
			switch (look.drop)
			{
				case OAK_LEAF:
					return OAK_LEAF;
				case MAPLE_LEAF:
					return MAPLE_LEAF;
				default:
					return PLAIN_LEAF;
			}
		}

		/** The leaf in its own shape, with veins on High and a glow if it is magic. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double k = at.scale * size;
			double turn = Math.cos(flip);
			int side = turn < 0 ? Colours.blend(rgb, LEAF_BACK, 0.28) : rgb;
			double lit = 0.74 + 0.34 * Math.abs(turn);
			double shown = shown();
			if (glows())
			{
				canvas.light(at.x, at.y, k * 1.8, rgb, 0.32 * shown);
			}
			if (canvas.open(at.x, at.y, spin, k, k * flatness() * look.wide))
			{
				canvas.fillAcross(outline(), SHADED_SIDE, Colours.shade(side, lit * 0.78), SUNNY_SIDE,
					Colours.shade(Colours.blend(side, SUN_COLOUR, 0.2), lit * 1.06), shown);
				if (canvas.isDetailed())
				{
					canvas.line(LEAF_VEINS, 0.09, Colours.shade(rgb, 0.6), 0.75 * shown);
				}
				canvas.close();
			}
		}
	}

	/** Pine needles, which fall in little pairs joined at the base; or a yew's flat sprig. */
	static final class Needles extends Falling
	{
		private static final int TWIG_COLOUR = 0x5A4630;
		private static final int JOINT_COLOUR = 0x5A4026;
		private static final int SNOW_COLOUR = 0xF4F8FF;
		private static final Shape TWIG_STEM = new QuadCurve2D.Double(-1.1, 0, 0, 0.1, 1, 0);
		private static final Shape NEAR_ROW = row(0.62);
		private static final Shape FAR_ROW = row(-0.62);
		private static final Shape TWIG_BASE = new QuadCurve2D.Double(-1.1, 0, -0.95, 0.1, -0.8, 0);
		private final boolean sprig;
		private final boolean snowy;
		/** How far apart the two needles are at their tips. */
		private final double open;

		/** A pair of needles, or a sprig from a yew. */
		Needles(HdField field, TreeLook look, double x, double y, double z)
		{
			super(field, x, y, z);
			sprig = look.drop == TreeLook.Drop.SPRIG;
			snowy = look == TreeLook.SNOWY_PINE && field.chance(0.5);
			rgb = look.colour(field);
			open = field.between(0.12, 0.34);
			if (sprig)
			{
				size = look.size;
				drop = field.between(42, 58);
				shadow = 7;
				return;
			}
			size = field.between(3.6, 4.8);
			drop = field.between(62, 84);
			reach = field.between(10, 22);
			light = 0.45;
			spinRate = field.near(2.6);
			shadow = 5;
			stay = field.between(2.5, 4);
		}

		/** One side of a sprig's needles, pointing out this far. */
		private static Shape row(double out)
		{
			Path2D path = new Path2D.Double();
			for (int i = 0; i < 6; i++)
			{
				double x = -0.7 + i * 0.3;
				double tip = out - Math.signum(out) * i * 0.05;
				path.moveTo(x, 0);
				path.quadTo(x + 0.15, tip / 2 + 0.1, x + 0.3, tip);
			}
			return path;
		}

		/** A pair of needles, some with a dusting of snow. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double k = at.scale * size;
			double shown = shown();
			if (!canvas.open(at.x, at.y, spin, k, k * flatness()))
			{
				return;
			}
			if (sprig)
			{
				canvas.line(TWIG_STEM, 0.13, TWIG_COLOUR, shown);
				canvas.line(NEAR_ROW, 0.17, Colours.shade(rgb, 1.05), shown);
				canvas.line(FAR_ROW, 0.17, Colours.shade(rgb, 0.82), shown);
			}
			else
			{
				canvas.line(new QuadCurve2D.Double(-1, 0, 0, open / 2 + 0.1, 1, open), 0.17, rgb, shown);
				canvas.line(new QuadCurve2D.Double(-1, 0, -0.04, 0.1 - open / 2, 0.92, -open), 0.17,
					Colours.shade(rgb, 0.78), shown);
				canvas.line(TWIG_BASE, 0.26, JOINT_COLOUR, shown);
				if (snowy && !resting)
				{
					canvas.dot(0.1, -0.1, 0.24, SNOW_COLOUR, 0.95 * shown);
				}
			}
			canvas.close();
		}
	}

	/** A palm frond: a long rib with leaflets down both sides that droop as it swings. */
	static final class Frond extends Falling
	{
		private static final int RIB_COLOUR = 0xC9B56A;
		private static final int LEAFLET_COUNT = 15;
		private final int secondRgb;

		/** A frond from a palm or a tropical tree. */
		Frond(HdField field, TreeLook look, double x, double y, double z)
		{
			super(field, x, y, z);
			size = field.between(34, 44);
			drop = field.between(62, 80);
			reach = field.between(40, 62);
			pace = field.between(1.6, 2);
			light = 0.6;
			flipRate = field.between(0.5, 1) * field.side();
			spinRate = field.near(0.5);
			shadow = 24;
			stay = 5;
			rgb = look.colour(field);
			secondRgb = field.pick(0x3F8430, 0x8E9A44);
		}

		/** Lands heavily, puffing up a ring of dust. */
		@Override
		void land(HdField field)
		{
			super.land(field);
			for (int i = 0; i < 5; i++)
			{
				double out = i * 2 * Math.PI / 5;
				Roll puff = new Roll(field, x + Math.cos(out) * 16, y + Math.sin(out) * 16, out, 26, Paints.SAND_DUST);
				puff.alpha = 0.26;
				puff.last = 17;
				field.add(puff);
			}
		}

		/** Too heavy for the wind to move. */
		@Override
		double shuffle()
		{
			return 0;
		}

		/** A long, drooping frond. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double k = at.perUnit * size;
			double droop = resting ? 0.04 : 0.16 * Math.cos(swing);
			double tall = resting ? 0.55 : 0.5 + 0.4 * Math.abs(Math.cos(flip));
			double shown = shown();
			if (!canvas.open(at.x, at.y, spin, k, k * tall))
			{
				return;
			}
			for (int side = -1; side <= 1; side += 2)
			{
				Path2D main = new Path2D.Double();
				Path2D third = new Path2D.Double();
				for (int i = 1; i <= LEAFLET_COUNT; i++)
				{
					leaflet(i % 3 == 0 ? third : main, 0.1 + i * 0.9 / LEAFLET_COUNT, side, droop);
				}
				double lit = side < 0 ? 1.08 : 0.78;
				canvas.fill(main, Colours.shade(rgb, lit), shown);
				canvas.fill(third, Colours.shade(secondRgb, lit), shown);
			}
			Path2D rib = new Path2D.Double();
			rib.moveTo(-1, 0);
			for (int i = 1; i <= 10; i++)
			{
				double u = i / 10.0;
				rib.lineTo(-1 + 2 * u, ribAt(u, droop));
			}
			canvas.line(rib, 0.035, RIB_COLOUR, shown);
			canvas.close();
		}

		/** How far the rib hangs, u of the way along it. */
		private static double ribAt(double u, double droop)
		{
			return droop * Math.sin(u * Math.PI) - 0.1 * u * u;
		}

		/** Adds one leaflet, u of the way along the rib. */
		private static void leaflet(Path2D path, double u, int side, double droop)
		{
			double x = -1 + 2 * u;
			double y = ribAt(u, droop);
			double length = 0.42 * Math.sin(Math.PI * Math.min(1, 0.18 + u * 0.8)) + 0.05;
			path.moveTo(x - 0.02, y);
			path.quadTo(x + length * 0.3 - 0.03, y + side * length * 0.72, x + length * 0.62,
				y + side * length + droop * 0.3);
			path.quadTo(x + length * 0.3 + 0.05, y + side * length * 0.45, x + 0.04, y);
			path.closePath();
		}
	}

	/** The rare one: a cone, acorn or coconut drops straight, bounces, rolls a little and lies there. */
	static final class Nut extends Bit
	{
		/** The slowest it can hit the ground and still bounce. */
		private static final double BOUNCE_SPEED = 110;
		private static final int MAX_BOUNCES = 3;
		private static final Point2D LEAF_MIDDLE = new Point2D.Double(0, 0);
		private static final Point2D SHINE_SPOT = new Point2D.Double(-0.25, -0.4);
		private static final int CUP_COLOUR = 0x6B4A24;
		private static final int CUP_LINES = 0x4A3216;
		private static final Shape ROUND_SHAPE = new Ellipse2D.Double(-1, -1, 2, 2);
		private static final Shape CONE_SHAPE = coneOutline();
		private static final Shape CONE_SCALES = inside(coneScales(false), CONE_SHAPE);
		private static final Shape CONE_TIPS = inside(coneScales(true), CONE_SHAPE);
		private static final Shape ACORN_CUP = inside(new Rectangle2D.Double(-1.1, -1.2, 0.85, 2.4), ROUND_SHAPE);
		private static final Shape ACORN_LINES = inside(acornLines(), ROUND_SHAPE);
		private static final Shape HUSK_LINES = inside(huskLines(), ROUND_SHAPE);
		private final Kind kind;
		private final int dust;
		private int bounces;

		/** What fell. */
		enum Kind
		{
			CONE(0x7A4E28, 7.4, 0.68, 1, 0.34), ACORN(0xA87A34, 3.9, 0.7, 0.55, 0.34),
			COCONUT(0x6A4628, 6, 0.92, 0.9, 0.2);

			private final int rgb;
			private final double size;
			private final double fat;
			private final double shadow;
			private final double bounce;

			/** Stores its colour, size, how fat it is for its length, its shadow and how well it bounces. */
			Kind(int rgb, double size, double fat, double shadow, double bounce)
			{
				this.rgb = rgb;
				this.size = size;
				this.fat = fat;
				this.shadow = shadow;
				this.bounce = bounce;
			}
		}

		/** One falling from a spot in a tree, onto ground this colour. */
		Nut(HdField field, Kind kind, double x, double y, double z, int dust)
		{
			super(field, x, y, z);
			this.kind = kind;
			this.dust = dust;
			rgb = kind.rgb;
			size = kind.size;
			gravity = 620;
			life = 9;
			spinRate = field.between(3, 5);
		}

		/** A pine cone's outline. */
		private static Shape coneOutline()
		{
			Path2D path = new Path2D.Double();
			path.moveTo(1.12, 0);
			path.curveTo(0.7, 0.85, -0.5, 1.15, -0.95, 0.4);
			path.quadTo(-1.05, 0, -0.95, -0.4);
			path.curveTo(-0.5, -1.15, 0.7, -0.85, 1.12, 0);
			path.closePath();
			return path;
		}

		/** Rows of overlapping scales, or the pale tip of each. */
		private static Shape coneScales(boolean tips)
		{
			Path2D path = new Path2D.Double();
			for (int i = 0; i < 6; i++)
			{
				for (int j = -2; j <= 2; j++)
				{
					double x = -0.8 + i * 0.34;
					double y = (j + i % 2 / 2.0) * 0.46 * (1 - Math.max(0, x) * 0.4);
					path.append(tips ? new Ellipse2D.Double(x + 0.125, y - 0.075, 0.15, 0.15)
						: new Arc2D.Double(x - 0.27, y - 0.27, 0.54, 0.54, -72, 144, Arc2D.OPEN), false);
				}
			}
			return tips ? path : outlined(path);
		}

		/** The pattern on an acorn's cup. */
		private static Shape acornLines()
		{
			Path2D path = new Path2D.Double();
			for (int i = 0; i < 7; i++)
			{
				double y = -1 + i * 0.32;
				path.moveTo(-1, y);
				path.lineTo(-0.3, y + 0.3);
			}
			return outlined(path);
		}

		/** The fibres round a coconut. */
		private static Shape huskLines()
		{
			Path2D path = new Path2D.Double();
			for (int i = 0; i < 7; i++)
			{
				double y = -0.8 + i * 0.28;
				path.moveTo(-1, y * 0.5);
				path.quadTo(0, y * 1.2, 1, y * 0.5);
			}
			return outlined(path);
		}

		/** Turns thin lines into a shape that can be filled. */
		private static Shape outlined(Shape lines)
		{
			return new BasicStroke(0.09f).createStrokedShape(lines);
		}

		/** The part of a shape inside an outline. Worked out once, so nothing is clipped while drawing. */
		private static Shape inside(Shape shape, Shape outline)
		{
			Area area = new Area(shape);
			area.intersect(new Area(outline));
			return area;
		}

		/** Bounces a few times, lower each time, then rolls to a stop. */
		@Override
		void land(HdField field)
		{
			if (bounces < MAX_BOUNCES && -vz > BOUNCE_SPEED)
			{
				bounces++;
				z = -z * kind.bounce;
				vz = -vz * kind.bounce;
				vx *= 0.72;
				vy *= 0.72;
				spinRate *= 0.55;
				thud(field, 1);
				return;
			}
			super.land(field);
			thud(field, 0.4);
		}

		/** Puffs a little dust, and a cone knocks a few old needles up off the ground. */
		private void thud(HdField field, double strength)
		{
			for (int i = 0; i < 5; i++)
			{
				Roll puff = new Roll(field, x, y, i * 2 * Math.PI / 5, 26 * strength, dust);
				puff.alpha = 0.28 * strength;
				puff.last = 15;
				field.add(puff);
			}
			for (int i = 0; kind == Kind.CONE && i < 4 * strength; i++)
			{
				Blade needle = new Blade(field, x, y, field.pick(0x9A7A3C, 0x708A3E));
				needle.going(field.near(45), field.near(45), field.between(50, 100));
				needle.size = 4;
				needle.life = 1.4;
				field.add(needle);
			}
		}

		/** Its shadow is only drawn on High. */
		@Override
		boolean marksGround(HdCanvas canvas)
		{
			return canvas.isDetailed();
		}

		/** Its shadow, fainter the higher it is. */
		@Override
		void drawGround(HdCanvas canvas)
		{
			canvas.shadow(x, y, 13 * kind.shadow, 0.5 * restFade() * (1 - Motion.clamp(z / 500)));
		}

		/** A cone, an acorn or a coconut, turning as it goes. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double k = at.scale * size;
			double shown = restFade();
			if (!canvas.open(at.x, at.y - k * 0.55, spin, k, k * kind.fat))
			{
				return;
			}
			canvas.fillRound(kind == Kind.CONE ? CONE_SHAPE : ROUND_SHAPE, LEAF_MIDDLE, 1.05, SHINE_SPOT,
				Colours.shade(rgb, 1.45), rgb, Colours.shade(rgb, 0.55), shown);
			if (kind == Kind.ACORN)
			{
				canvas.fill(ACORN_CUP, CUP_COLOUR, shown);
				canvas.fill(ACORN_LINES, CUP_LINES, shown);
			}
			else if (kind == Kind.CONE)
			{
				canvas.fill(CONE_SCALES, Colours.shade(rgb, 0.45), 0.9 * shown);
				canvas.fill(CONE_TIPS, Colours.shade(rgb, 1.7), 0.9 * shown);
			}
			else
			{
				canvas.fill(HUSK_LINES, Colours.shade(rgb, 0.6), 0.7 * shown);
			}
			canvas.close();
		}
	}

	/** One blade of grass, flicked up by a boot, or an old needle knocked up by a cone. */
	static final class Blade extends Bit
	{
		/** A blade just leaving the ground. */
		Blade(HdField field, double x, double y, int rgb)
		{
			super(field, x, y, 2);
			this.rgb = rgb;
			gravity = 430;
			drag = 0.8;
			life = field.between(1.2, 1.8);
			size = field.between(3.6, 5.2);
			spinRate = field.near(9);
			flipRate = field.between(3, 8);
		}

		/** A curved blade of grass, spinning. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double k = at.scale * size;
			if (canvas.open(at.x, at.y, spin, k, k * Math.max(0.2, Math.abs(Math.cos(flip))) * 0.3))
			{
				canvas.fill(PLAIN_LEAF, rgb, restFade());
				canvas.close();
			}
		}
	}
}
