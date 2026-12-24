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

import com.immersiveworld.kit.core.Checks;
import com.immersiveworld.kit.core.Motion;
import com.immersiveworld.kit.paint.Colours;
import com.immersiveworld.kit.paint.HdPainter;
import com.immersiveworld.kit.paint.ParticlePainter;
import com.immersiveworld.kit.particles.PathMemory;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;

/**
 * What the HD kinds draw on: the kit's painter, the camera, and the strength everything is drawn at. It leaves out
 * what's hidden behind walls and fades things near the edge of your range, so no kind has to think about either.
 */
public final class HdCanvas
{
	/** Things keep full strength up to this share of the way to their edge. */
	static final double EDGE_FADE_FROM = 0.8;
	/** How far apart, in local units, the spots are that show how the ground is tilted. */
	private static final double GROUND_STEP = 64;
	/** Where the ground must be in view for a light to show, as shares of the way from its middle to its edge. */
	private static final double[] LIGHT_SPOTS =
	{
		0.4, 0.8
	};
	/** How far ahead, in local units, facing() looks. */
	private static final double FACING_STEP = 40;
	/** A thread() is drawn through every this many of the spots it remembers. */
	private static final int THREAD_STEP = 3;
	/** A circle one unit across the middle each way, stretched into rings on the ground. */
	private static final Shape UNIT_CIRCLE = new Ellipse2D.Double(-1, -1, 2, 2);

	private final Eye eye;
	private final HdPainter painter;
	private final ParticlePainter base;
	/** Where helper spots are seen, kept between calls so drawing makes no garbage. */
	private final Seen helper = new Seen();
	private final Seen right = new Seen();
	private final Seen down = new Seen();
	/** Where the spots of a thread() show. */
	private final double[] threadX = new double[PathMemory.MAX_SPOTS];
	private final double[] threadY = new double[PathMemory.MAX_SPOTS];
	/** What's being drawn on, and how it was turned before a kind turned it. */
	private Graphics2D pen;
	private AffineTransform straight = new AffineTransform();
	/** What the Particle quality setting allows: glowing lights from Medium, then the finest things on High. */
	private boolean lit;
	private boolean detailed;
	/** Where you stand, which the edge fade is measured from. */
	private double hereX;
	private double hereY;
	/** How strong the thing being drawn is, 0 to 1, from the edge fade. */
	private double strength = 1;
	private double clock;

	/** A canvas seen through this eye. */
	public HdCanvas(Eye eye)
	{
		this.eye = Checks.notNull(eye, "eye");
		painter = new HdPainter(this::project);
		base = painter.getBase();
	}

	/** Gets ready for a frame: what to draw on, how finely, and where you stand. */
	public void begin(Graphics2D g, boolean glow, boolean details, double x, double y, double seconds)
	{
		pen = Checks.notNull(g, "g");
		straight = g.getTransform();
		lit = glow;
		detailed = details;
		hereX = x;
		hereY = y;
		clock = seconds;
		strength = 1;
	}

	/** Draws what a thing leaves on the ground, unless it's hidden or too far. */
	void layDown(Bit bit)
	{
		strength = strengthOf(bit);
		double height = bit.groundSight();
		if (strength > 0 && eye.see(bit.x, bit.y, height, helper) && !eye.hides(bit.x, bit.y, height, helper))
		{
			bit.drawGround(this);
		}
	}

	/** Finds where a thing shows on screen. Returns false when it's hidden, too far or behind the camera. */
	boolean sees(Bit bit)
	{
		return strengthOf(bit) > 0 && eye.see(bit.x, bit.y, bit.z, bit.seen) && !isCovered(bit);
	}

	/** Whether something stands in front of a thing. Raindrops keep the answer a moment, as there are so many. */
	private boolean isCovered(Bit bit)
	{
		if (bit.checkEvery <= 0 || bit.checkedAt < 0 || bit.age - bit.checkedAt >= bit.checkEvery)
		{
			bit.covered = eye.hides(bit.x, bit.y, bit.z, bit.seen);
			bit.checkedAt = bit.age;
		}
		return bit.covered;
	}

	/** Draws a thing where sees() found it. */
	void standUp(Bit bit)
	{
		strength = strengthOf(bit);
		bit.draw(this, bit.seen);
	}

	/** How strong a thing is where it stands: full up to EDGE_FADE_FROM of its edge, gone at the edge. */
	private double strengthOf(Bit bit)
	{
		if (!(bit.edge > 0))
		{
			return 1;
		}
		double dx = Math.abs(bit.x - hereX);
		double dy = Math.abs(bit.y - hereY);
		double out = (bit.round ? Math.hypot(dx, dy) : Math.max(dx, dy)) / bit.edge;
		return 1 - Motion.clamp((out - EDGE_FADE_FROM) / (1 - EDGE_FADE_FROM));
	}

	/** Where a spot shows on screen, for the kit's painter. */
	private Point2D project(double x, double y, double z)
	{
		return eye.see(x, y, z, helper) ? new Point2D.Double(helper.x, helper.y) : null;
	}

	/** Finds where a helper spot shows, such as the tip of a streak. */
	boolean find(double x, double y, double z, Seen seen)
	{
		return eye.see(x, y, z, seen);
	}

	/** Whether the ground on your side of a light is in view, so its glow never lands on a wall before it. */
	boolean groundShows(double x, double y, double radius)
	{
		if (!eye.see(x, y, 0, helper) || !eye.see(x + GROUND_STEP, y, 0, right)
			|| !eye.see(x, y + GROUND_STEP, 0, down))
		{
			return false;
		}
		double nearerX = helper.depth - right.depth;
		double nearerY = helper.depth - down.depth;
		double steep = Math.hypot(nearerX, nearerY);
		for (double share : LIGHT_SPOTS)
		{
			double out = steep > 0 ? radius * share / steep : 0;
			double spotX = x + nearerX * out;
			double spotY = y + nearerY * out;
			if (!eye.see(spotX, spotY, 0, helper) || eye.hides(spotX, spotY, 0, helper))
			{
				return false;
			}
		}
		return true;
	}

	/** Whether lights glow; not on Low. */
	boolean isLit()
	{
		return lit;
	}

	/** Whether the finest things are drawn, such as shadows and the veins of a leaf; only on High. */
	boolean isDetailed()
	{
		return detailed;
	}

	/** Seconds since the plugin started, for shimmer. */
	double getClock()
	{
		return clock;
	}

	/** How strong the thing being drawn is, 0 to 1, for painters that make their own colours. */
	double getStrength()
	{
		return strength;
	}

	/** What's being drawn on. */
	Graphics2D getPen()
	{
		return pen;
	}

	/** A colour at a strength, already faded for distance. */
	Color colour(int rgb, double alpha)
	{
		return Colours.colour(rgb, alpha * strength);
	}

	/** The direction on screen of a heading in the world, in radians. */
	double facing(double x, double y, double z, double heading)
	{
		if (!eye.see(x, y, z, helper)
			|| !eye.see(x + Math.cos(heading) * FACING_STEP, y + Math.sin(heading) * FACING_STEP, z, right))
		{
			return heading;
		}
		return Math.atan2(right.y - helper.y, right.x - helper.x);
	}

	/** A white-hot light, or a plain soft one on Low. */
	void light(double x, double y, double r, int rgb, double alpha)
	{
		if (lit)
		{
			painter.light(pen, x, y, r, rgb, alpha * strength);
			return;
		}
		painter.soft(pen, x, y, r, rgb, alpha * strength);
	}

	/** A soft round puff. */
	void soft(double x, double y, double r, int rgb, double alpha)
	{
		painter.soft(pen, x, y, r, rgb, alpha * strength);
	}

	/** A solid dot. */
	void dot(double x, double y, double r, int rgb, double alpha)
	{
		painter.dot(pen, x, y, r, rgb, alpha * strength);
	}

	/** A soft puff stretched into an oval and turned. */
	void stretched(double x, double y, double wide, double tall, double angle, int rgb, double alpha)
	{
		painter.stretched(pen, x, y, wide, tall, angle, rgb, alpha * strength, false);
	}

	/** A sliver of light lying flat, for water. */
	void sliver(double x, double y, double wide, double tall, int rgb, double alpha)
	{
		painter.stretched(pen, x, y, wide, tall, 0, rgb, alpha * strength, lit);
	}

	/** An eight-pointed glint. Below High it's a plain point of light. */
	void star(double x, double y, double arm, double shine, int rgb, double angle)
	{
		if (detailed)
		{
			painter.star(pen, x, y, arm, shine * strength, rgb, angle);
			return;
		}
		light(x, y, arm * 0.6, rgb, shine);
	}

	/** A small flame that leans. */
	void tongue(double x, double y, double half, double height, double lean, int rgb, double alpha)
	{
		painter.tongue(pen, x, y, half, height, lean, rgb, alpha * strength);
	}

	/** A line that fades away at its tail. */
	void streak(double tailX, double tailY, double headX, double headY, double line, int rgb, double alpha)
	{
		base.streak(pen, tailX, tailY, headX, headY, (float) line, rgb, alpha * strength);
	}

	/** A cheap streak() for rain: two plain lines, faint then strong, look like one that fades. */
	void dash(double tailX, double tailY, double headX, double headY, double line, int rgb, double alpha)
	{
		double middleX = (tailX + headX) / 2;
		double middleY = (tailY + headY) / 2;
		pen.setStroke(new BasicStroke((float) line, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
		pen.setColor(Colours.colour(rgb, alpha * strength * 0.32));
		pen.draw(new Line2D.Double(tailX, tailY, middleX, middleY));
		pen.setColor(Colours.colour(rgb, alpha * strength * 0.8));
		pen.draw(new Line2D.Double(middleX, middleY, headX, headY));
	}

	/** A short trail behind something fast, the way it came; with a faint wide one around it on High. */
	void trail(Bit bit, Seen at, double seconds, double line, double alpha)
	{
		if (detailed)
		{
			trailOnce(bit, at, seconds * 1.3, line * 3, alpha * 0.3);
		}
		trailOnce(bit, at, seconds, line, alpha);
	}

	/** One line of a trail(). */
	private void trailOnce(Bit bit, Seen at, double seconds, double line, double alpha)
	{
		if (eye.see(bit.x - bit.vx * seconds, bit.y - bit.vy * seconds, bit.z - bit.vz * seconds, helper))
		{
			streak(helper.x, helper.y, at.x, at.y, line, bit.rgb, alpha * 0.7);
		}
	}

	/** A ribbon along the way something came, thinning to its tail. Only drawn on High. */
	void ribbon(PathMemory path, Seen at, double width, int rgb, double alpha)
	{
		if (detailed)
		{
			painter.pathRibbon(pen, path, at.x, at.y, width, rgb, alpha * strength);
		}
	}

	/** A soft pool of colour lying flat on the ground, for light. Not drawn on Low. */
	void pool(double x, double y, double z, double radius, int rgb, double alpha)
	{
		if (lit)
		{
			painter.groundGlow(pen, x, y, z, radius, rgb, alpha * strength);
		}
	}

	/** A soft shadow on the ground. Only drawn on High. */
	void shadow(double x, double y, double radius, double alpha)
	{
		if (detailed)
		{
			painter.groundGlow(pen, x, y, 0, radius, Paints.PURE_BLACK, alpha * strength);
		}
	}

	/** How to draw flat on the ground at a spot: turns local units around it into pixels. Null behind the camera. */
	AffineTransform groundAt(double x, double y, double z)
	{
		if (!eye.see(x, y, z, helper) || !eye.see(x + GROUND_STEP, y, z, right)
			|| !eye.see(x, y + GROUND_STEP, z, down))
		{
			return null;
		}
		return new AffineTransform((right.x - helper.x) / GROUND_STEP, (right.y - helper.y) / GROUND_STEP,
			(down.x - helper.x) / GROUND_STEP, (down.y - helper.y) / GROUND_STEP, helper.x, helper.y);
	}

	/** A ring lying flat, so it narrows with the camera's tilt. */
	void ring(double x, double y, double z, double radius, double line, int rgb, double alpha)
	{
		if (!(radius > 0) || !(alpha * strength > 0))
		{
			return;
		}
		AffineTransform ground = groundAt(x, y, z);
		if (ground == null)
		{
			return;
		}
		ground.scale(radius, radius);
		pen.setStroke(new BasicStroke((float) line));
		pen.setColor(colour(rgb, alpha));
		pen.draw(ground.createTransformedShape(UNIT_CIRCLE));
	}

	/** Fills a shape lying flat on the ground, with its middle at a spot and its front along a heading. */
	void fillGround(Shape shape, double x, double y, double heading, double grow, int rgb, double alpha)
	{
		AffineTransform ground = groundAt(x, y, 0);
		if (ground == null)
		{
			return;
		}
		ground.rotate(heading);
		ground.scale(grow, grow);
		pen.setColor(colour(rgb, alpha));
		pen.fill(ground.createTransformedShape(shape));
	}

	/** Moves, turns and stretches the pen, so a kind can draw around 0, 0. Returns false when it's too small. */
	boolean open(double x, double y, double turn, double wide, double tall)
	{
		if (wide == 0 || tall == 0 || !Double.isFinite(x + y + turn + wide + tall))
		{
			return false;
		}
		pen.translate(x, y);
		pen.rotate(turn);
		pen.scale(wide, tall);
		return true;
	}

	/** Puts the pen back after open(). */
	void close()
	{
		pen.setTransform(straight);
	}

	/** Fills a shape with one colour. */
	void fill(Shape shape, int rgb, double alpha)
	{
		pen.setColor(colour(rgb, alpha));
		pen.fill(shape);
	}

	/** Fills a shape with one colour turning into another between two spots. */
	void fillAcross(Shape shape, Point2D from, int first, Point2D to, int last, double alpha)
	{
		pen.setPaint(new GradientPaint(from, colour(first, alpha), to, colour(last, alpha)));
		pen.fill(shape);
	}

	/** Fills a round shape, brightest at a spot of light, then its own colour, then dark at the rim. */
	void fillRound(Shape shape, Point2D middle, double radius, Point2D shine, int bright, int body, int rim,
		double alpha)
	{
		if (!detailed)
		{
			fill(shape, body, alpha);
			return;
		}
		float[] stops =
		{
			0, 0.62f, 1
		};
		Color[] colours =
		{
			colour(bright, alpha), colour(body, alpha), colour(rim, alpha)
		};
		pen.setPaint(new RadialGradientPaint(middle, (float) radius, shine, stops, colours,
			RadialGradientPaint.CycleMethod.NO_CYCLE));
		pen.fill(shape);
	}

	/** Draws a line with round ends. */
	void line(Shape shape, double width, int rgb, double alpha)
	{
		pen.setStroke(new BasicStroke((float) width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		pen.setColor(colour(rgb, alpha));
		pen.draw(shape);
	}

	/** Draws a wide faint line that's strongest near its middle and gone at both ends. */
	void waver(Shape shape, Point2D from, Point2D to, double width, int rgb, double alpha)
	{
		if (from.distance(to) < 1)
		{
			return;
		}
		float[] stops =
		{
			0, 0.45f, 1
		};
		Color[] colours =
		{
			colour(rgb, 0), colour(rgb, alpha), colour(rgb, 0)
		};
		pen.setPaint(new LinearGradientPaint(from, to, stops, colours));
		pen.setStroke(new BasicStroke((float) width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		pen.draw(shape);
	}

	/** Draws the way something came as one long sliver, thin at both ends and widest in the middle. */
	void thread(PathMemory path, double width, int rgb, double alpha)
	{
		int count = 0;
		for (int i = 0; i < path.size(); i += THREAD_STEP)
		{
			if (!eye.see(path.x(i), path.y(i), path.z(i), helper))
			{
				return;
			}
			threadX[count] = helper.x;
			threadY[count] = helper.y;
			count++;
		}
		if (count < 3)
		{
			return;
		}
		Path2D sliver = new Path2D.Double();
		sliver.moveTo(threadX[0], threadY[0]);
		for (int i = 1; i < count - 1; i++)
		{
			edge(sliver, i, count, width);
		}
		sliver.lineTo(threadX[count - 1], threadY[count - 1]);
		for (int i = count - 2; i > 0; i--)
		{
			edge(sliver, i, count, -width);
		}
		sliver.closePath();
		fill(sliver, rgb, alpha);
	}

	/** Adds the edge of a thread() beside one of its spots; a width below 0 is the other side. */
	private void edge(Path2D sliver, int i, int count, double width)
	{
		double alongX = threadX[i + 1] - threadX[i - 1];
		double alongY = threadY[i + 1] - threadY[i - 1];
		double length = Math.max(Math.hypot(alongX, alongY), 1e-6);
		double out = width / 2 * Math.sin(Math.PI * i / (count - 1)) / length;
		sliver.lineTo(threadX[i] - alongY * out, threadY[i] + alongX * out);
	}
}
