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
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;

/** The small lives: butterflies, fireflies, ghostlights, bats and leaping fish. */
final class Creatures
{
	/** Not used: this only holds the kinds. */
	private Creatures()
	{
	}

	/** Two pairs of wings with dark edges and spots, and a beat that pauses to glide. It rests on the grass. */
	static final class Butterfly extends Bit
	{
		/** How far from where it started it flies before it turns back, in local units. */
		private static final double HOME_REACH = 330;
		private static final int BODY_COLOUR = 0x2B2522;
		private static final Shape HIND_WING = hindWing();
		private static final Shape FORE_WING = foreWing();
		private static final Point2D WING_MIDDLE = new Point2D.Double(0.5, -0.2);
		private static final Point2D WING_ROOT = new Point2D.Double(0, 0);
		private static final Shape BODY_LINE = new Line2D.Double(0, -0.42, 0, 0.55);
		private static final Shape FEELER_LINES = feelers();
		private final double homeX;
		private final double homeY;
		private final double high;
		private final double speed;
		private final int rim;
		private double heading;
		private double goal;
		private double beat;
		private double sit;
		private double tired;

		/** One with wings of this colour and rims of another. */
		Butterfly(HdField field, double x, double y, double z, int rgb, int rim)
		{
			super(field, x, y, z);
			homeX = x;
			homeY = y;
			this.rgb = rgb;
			this.rim = rim;
			high = field.between(45, 95);
			goal = field.between(45, 95);
			heading = field.turn();
			speed = field.between(42, 66);
			tired = field.between(2, 6);
			life = field.between(10, 15);
			size = field.between(6.4, 8);
		}

		/** A wing at the back. */
		private static Shape hindWing()
		{
			Path2D path = new Path2D.Double();
			path.moveTo(0, 0.05);
			path.curveTo(0.5, 0.05, 0.95, 0.25, 0.8, 0.65);
			path.curveTo(0.65, 1.02, 0.2, 0.9, 0, 0.2);
			path.closePath();
			return path;
		}

		/** A wing at the front. */
		private static Shape foreWing()
		{
			Path2D path = new Path2D.Double();
			path.moveTo(0, 0.1);
			path.curveTo(0.2, -0.6, 0.75, -1.1, 1.12, -0.85);
			path.curveTo(1.25, -0.5, 0.95, 0.1, 0, 0.12);
			path.closePath();
			return path;
		}

		/** Its two feelers. */
		private static Shape feelers()
		{
			Path2D path = new Path2D.Double();
			path.append(new QuadCurve2D.Double(0, -0.4, 0.1, -0.75, 0.28, -0.9), false);
			path.append(new QuadCurve2D.Double(0, -0.4, -0.1, -0.75, -0.28, -0.9), false);
			return path;
		}

		/** Flutters and glides about on the wind, resting now and then, until it tires and settles for good. */
		@Override
		void move(HdField field, double dt)
		{
			if (sit > 0)
			{
				sit -= dt;
				beat += dt * 2.2;
				goal = sit > 0 ? 0 : high;
				return;
			}
			boolean landing = goal <= 0;
			heading += Math.sin(age * 1.7 + phase) * 1.5 * dt;
			boolean gliding = Math.sin(age * 1.1 + phase * 2) > 0.65 && !landing;
			beat += dt * (gliding ? 3 : 21);
			if (age > tired)
			{
				goal = 0;
			}
			Wind wind = field.getWind();
			double pace = speed * (0.8 + 0.4 * Math.sin(age * 2.3));
			double carried = 18 * wind.gust(x, y);
			x += (Math.cos(heading) * pace + wind.alongX() * carried) * dt;
			y += (Math.sin(heading) * pace + wind.alongY() * carried) * dt;
			z += ((goal - z) * 0.9 + (landing ? 0 : Math.sin(age * 6 + phase) * 26)) * dt;
			if (landing && z < 7)
			{
				z = 5;
				sit = field.between(1.6, 2.6);
				tired = age + sit + field.between(3, 5);
			}
			if (Math.hypot(x - homeX, y - homeY) > HOME_REACH)
			{
				heading = Math.atan2(homeY - y, homeX - x) + field.near(0.5);
			}
		}

		/** Its shadow is only drawn on High. */
		@Override
		boolean marksGround(HdCanvas canvas)
		{
			return canvas.isDetailed();
		}

		/** Its shadow, fainter the higher it flies. */
		@Override
		void drawGround(HdCanvas canvas)
		{
			canvas.shadow(x, y, 11, 0.4 * Fades.fade(done(), 0.06, 0.92) * (1 - Motion.clamp(z / 260)));
		}

		/** Both pairs of wings, opening and closing as it beats them. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double k = at.scale * size;
			double shown = Fades.fade(done(), 0.06, 0.92);
			double open = 0.18 + 0.82 * Math.abs(Math.sin(beat));
			double turn = Math.cos(canvas.facing(x, y, z, heading)) * 0.45;
			for (int side = -1; side <= 1; side += 2)
			{
				if (canvas.open(at.x, at.y, turn, k * side * open, k))
				{
					wing(canvas, HIND_WING, Colours.shade(rgb, 0.85), shown);
					wing(canvas, FORE_WING, rgb, shown);
					canvas.dot(0.86, -0.62, 0.13, rim, 0.9 * shown);
					canvas.dot(0.5, 0.55, 0.11, rim, 0.8 * shown);
					canvas.close();
				}
			}
			if (canvas.open(at.x, at.y, turn, k, k))
			{
				canvas.line(BODY_LINE, 0.2, BODY_COLOUR, shown);
				canvas.line(FEELER_LINES, 0.06, BODY_COLOUR, shown);
				canvas.close();
			}
		}

		/** Draws one wing, bright at the body and dark at its edge. */
		private void wing(HdCanvas canvas, Shape shape, int colour, double shown)
		{
			canvas.fillRound(shape, WING_MIDDLE, 1.3, WING_ROOT, Colours.blend(colour, Paints.PURE_WHITE, 0.35), colour,
				Colours.shade(colour, 0.45), shown);
			canvas.line(shape, 0.1, rim, 0.9 * shown);
		}
	}

	/** A firefly that wanders round its spot, blinks slowly, trails light and lights the ground under it. */
	static final class Firefly extends Bit
	{
		private static final double HOME_REACH = 190;
		private final double homeX;
		private final double homeY;
		private final double homeZ;
		private final double speed;
		private double heading;
		private double turning;
		private double blink;
		private double on;
		private double off;
		private double bright;

		/** One flying near a spot. */
		Firefly(HdField field, double x, double y)
		{
			super(field, x, y, field.between(20, 90));
			homeX = x;
			homeY = y;
			homeZ = field.between(24, 95);
			speed = field.between(20, 36);
			heading = field.turn();
			blink = field.between(0, 3);
			on = field.between(0.6, 1.2);
			off = field.between(0.8, 2.4);
			life = field.between(6, 10);
			remember(14);
		}

		/** Wanders near home, turning back when it strays, and lights up now and then. */
		@Override
		void move(HdField field, double dt)
		{
			turning = (turning + field.near(4) * dt) * Math.exp(-1.5 * dt);
			double backX = homeX - x;
			double backY = homeY - y;
			if (Math.hypot(backX, backY) > HOME_REACH)
			{
				double aside = Math.atan2(backY, backX) - heading;
				turning += Math.atan2(Math.sin(aside), Math.cos(aside)) * 1.6 * dt;
			}
			turning = Math.max(-1.6, Math.min(1.6, turning));
			heading += turning * dt;
			x += Math.cos(heading) * speed * dt;
			y += Math.sin(heading) * speed * dt;
			z = Math.max(15, z + (Math.sin(age * 1.3 + phase) * 16 + (homeZ - z) * 0.8) * dt);
			blink += dt;
			if (blink > on + off)
			{
				blink = 0;
				on = field.between(0.6, 1.2);
				off = field.between(0.8, 2.6);
			}
			bright = blink < on ? Fades.flash(blink / on) : 0;
		}

		/** Fades in when it appears and out before it goes. */
		private double shown()
		{
			return Motion.clamp(age / 0.8) * Motion.clamp((life - age) / 0.8);
		}

		/** Its glow on the ground is only drawn on High, while it is lit. */
		@Override
		boolean marksGround(HdCanvas canvas)
		{
			return canvas.isDetailed() && bright > 0;
		}

		/** Its glow on the ground, fainter the higher it flies. */
		@Override
		void drawGround(HdCanvas canvas)
		{
			canvas.pool(x, y, 0, 50, 0xC8F060, 0.18 * bright * shown() * (1 - Motion.clamp(z / 400)));
		}

		/** A trail while it glows, then its light. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double k = at.scale;
			double shown = shown();
			double glow = bright * shown;
			if (glow > 0.05)
			{
				canvas.ribbon(path, at, 1.6 * k, 0xD8FF70, 0.35 * glow);
			}
			canvas.soft(at.x, at.y, 13 * k, 0xB8F050, 0.24 * glow);
			canvas.light(at.x, at.y, 3.4 * k, 0xE2FF7A, 0.12 * shown + 0.88 * glow);
		}
	}

	/** A ghostlight: a small cold flame with a tail, that lights the ground as it wanders. */
	static final class Ghost extends Bit
	{
		private final double height;
		private final double bend;
		private final double speed;
		private double heading;
		private double bright;

		/** One wandering at this height. */
		Ghost(HdField field, double x, double y, double height, int rgb)
		{
			super(field, x, y, height);
			this.height = height;
			this.rgb = rgb;
			heading = field.turn();
			bend = field.between(0.8, 1.8);
			speed = field.between(14, 26);
			life = field.between(6, 9);
			remember(34);
		}

		/** Drifts along a slow bend, bobbing and flickering. */
		@Override
		void move(HdField field, double dt)
		{
			heading += Math.sin(age * 0.9 + phase) * bend * dt;
			x += Math.cos(heading) * speed * dt;
			y += Math.sin(heading) * speed * dt;
			z = Math.max(8, height + Math.sin(age * 1.4 + phase) * 9);
			bright = Fades.swell(done()) * (0.72 + 0.28 * Math.sin(age * 3.1 + phase));
		}

		/** Lights the ground, except on Low. */
		@Override
		boolean marksGround(HdCanvas canvas)
		{
			return canvas.isLit();
		}

		/** Its cold light on the ground under it. */
		@Override
		void drawGround(HdCanvas canvas)
		{
			canvas.pool(x, y, 0, 70, rgb, 0.26 * bright * (1 - Motion.clamp(z / 320)));
		}

		/** A trail, a glow and a small cold flame. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double k = at.scale;
			double flicker = Math.sin(age * 9 + phase) * 0.12;
			canvas.ribbon(path, at, 3 * k, rgb, 0.3 * bright);
			canvas.light(at.x, at.y, 17 * k, rgb, 0.4 * bright);
			canvas.tongue(at.x, at.y, 3.3 * k, 12 * k, flicker, rgb, 0.75 * bright);
			canvas.tongue(at.x, at.y + 0.5 * k, 1.7 * k, 6.5 * k, flicker, Paints.PURE_WHITE, 0.85 * bright);
		}
	}

	/** A bat with skin wings on finger bones that fold on the way up. It dips and swoops as it goes. */
	static final class Bat extends Bit
	{
		private static final int DARK_SKIN = 0x3A2E35;
		private static final int PALE_SKIN = 0x6A555E;
		private static final int BONE_COLOUR = 0xA89AA0;
		private static final int FUR_COLOUR = 0x2E2429;
		private static final Point2D WING_JOINT = new Point2D.Double(0, 0);
		private static final Shape BODY_SHAPE = body();
		private final double height;
		private final double speed;
		private double heading;

		/** One flying along a heading at about this height. */
		Bat(HdField field, double x, double y, double height, double heading)
		{
			super(field, x, y, height);
			this.height = height;
			this.heading = heading;
			speed = field.between(270, 340);
			life = 3.1;
			size = field.between(9, 12);
		}

		/** Its body, head and ears. */
		private static Shape body()
		{
			Path2D path = new Path2D.Double(Path2D.WIND_NON_ZERO);
			path.append(new Ellipse2D.Double(-0.2, -0.28, 0.4, 0.68), false);
			path.append(new Ellipse2D.Double(-0.17, -0.45, 0.34, 0.34), false);
			for (int side = -1; side <= 1; side += 2)
			{
				path.moveTo(side * 0.16, -0.34);
				path.lineTo(side * 0.15, -0.62);
				path.lineTo(side * 0.02, -0.4);
				path.closePath();
			}
			return path;
		}

		/** Flies on in a weaving line, rising and dipping. */
		@Override
		void move(HdField field, double dt)
		{
			heading += Math.sin(age * 2.1 + phase) * 1.4 * dt;
			x += Math.cos(heading) * speed * dt;
			y += Math.sin(heading) * speed * dt;
			z = height + Math.sin(age * 3 + phase) * 34;
		}

		/** Its shadow is only drawn on High. */
		@Override
		boolean marksGround(HdCanvas canvas)
		{
			return canvas.isDetailed();
		}

		/** Its shadow on the ground under it. */
		@Override
		void drawGround(HdCanvas canvas)
		{
			canvas.shadow(x, y, 34, 0.34 * Fades.fade(done(), 0.12, 0.85));
		}

		/** A body with two wings that flap. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double k = at.scale * size;
			double shown = Fades.fade(done(), 0.12, 0.85);
			double beat = Math.sin(age * 19 + phase);
			double fold = 0.8 + 0.2 * Math.cos(age * 19 + phase);
			if (!canvas.open(at.x, at.y, Math.cos(canvas.facing(x, y, z, heading)) * 0.22, k, k))
			{
				return;
			}
			for (int side = -1; side <= 1; side += 2)
			{
				wing(canvas, side * fold, beat, shown);
			}
			canvas.fill(BODY_SHAPE, FUR_COLOUR, shown);
			canvas.close();
		}

		/** Draws one wing, folded in this far, with the beat raising or lowering it. */
		private static void wing(HdCanvas canvas, double fold, double beat, double shown)
		{
			Point2D wrist = joint(0.62, -0.36, fold, beat);
			Point2D elbow = joint(0.3, -0.34, fold, beat);
			Point2D reach = joint(1, -0.36, fold, beat);
			Point2D[] tips =
			{
				joint(1.3, -0.12, fold, beat), joint(1.02, 0.42, fold, beat), joint(0.62, 0.52, fold, beat),
				joint(0.14, 0.3, fold, beat)
			};
			Path2D skin = new Path2D.Double();
			skin.moveTo(0, -0.12);
			skin.quadTo(elbow.getX(), elbow.getY(), wrist.getX(), wrist.getY());
			skin.quadTo(reach.getX(), reach.getY(), tips[0].getX(), tips[0].getY());
			for (int i = 1; i < tips.length; i++)
			{
				skin.quadTo((tips[i - 1].getX() + tips[i].getX()) / 2,
					(tips[i - 1].getY() + tips[i].getY()) / 2 - 0.14, tips[i].getX(), tips[i].getY());
			}
			skin.closePath();
			canvas.fillAcross(skin, WING_JOINT, DARK_SKIN, new Point2D.Double(Math.signum(fold) * 1.3, 0), PALE_SKIN,
				shown);
			if (canvas.isDetailed())
			{
				Path2D bones = new Path2D.Double();
				for (int i = 0; i < tips.length - 1; i++)
				{
					bones.append(new Line2D.Double(wrist, tips[i]), false);
				}
				canvas.line(bones, 0.05, BONE_COLOUR, 0.7 * shown);
			}
		}

		/** Where a joint of the wing is, the further out the more it moves. */
		private static Point2D joint(double x, double y, double fold, double beat)
		{
			return new Point2D.Double(x * fold, y - beat * 0.62 * x * (0.6 + 0.4 * x));
		}
	}

	/** A fish that leaps out of the water, sheds drops on the way and lands with a proper splash. */
	static final class Leap extends Bit
	{
		private static final double LEAP_SECONDS = 0.8;
		static final double LEAP_DISTANCE = 80;
		private static final double LEAP_HEIGHT = 62;
		private static final double LEAP_TILT = 0.7;
		private final double fromX;
		private final double fromY;
		private final double heading;
		private final Portrait portrait;

		/** A fish leaping from a spot along a heading, painted by portrait. */
		Leap(HdField field, double x, double y, double heading, double size, Portrait portrait)
		{
			super(field, x, y, 0);
			fromX = x;
			fromY = y;
			this.heading = heading;
			this.size = size;
			this.portrait = portrait;
			life = 2;
		}

		/** Follows one arc from the water and back in, dripping on the way and splashing at the end. */
		@Override
		void move(HdField field, double dt)
		{
			double way = Math.min(1, age / LEAP_SECONDS);
			x = fromX + Math.cos(heading) * LEAP_DISTANCE * way;
			y = fromY + Math.sin(heading) * LEAP_DISTANCE * way;
			z = 4 * LEAP_HEIGHT * way * (1 - way);
			if (way >= 1)
			{
				dead = true;
				Waters.plop(field, x, y, 1);
			}
			else if (field.chance(dt * 26))
			{
				Waters.Drop drop = new Waters.Drop(field, x, y, z, 1.3, Paints.SPLASH_COLOUR);
				drop.going(field.near(18), field.near(18), field.between(0, 40));
				field.add(drop);
			}
		}

		/** The fish itself, painted by the plugin and turned the way it is going. */
		@Override
		void draw(HdCanvas canvas, Seen at)
		{
			double way = Math.min(1, age / LEAP_SECONDS);
			double facing = canvas.facing(x, y, z, heading);
			boolean left = Math.cos(facing) < 0;
			double tilt = -LEAP_TILT * (1 - 2 * way);
			double turn = left ? facing + Math.PI - tilt : facing + tilt;
			if (canvas.open(at.x, at.y, turn, (left ? -1 : 1) * at.scale, at.scale))
			{
				portrait.paint(canvas.getPen(), size, age, phase, canvas.getStrength());
				canvas.close();
			}
		}
	}
}
