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
package com.immersiveworld.kit.paint;

import com.immersiveworld.kit.core.Checks;
import java.awt.BasicStroke;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Paint;
import java.awt.Stroke;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;

/**
 * WHAT: The shared particle painter: the drawing pieces every Immersive overlay is built from.
 * FUNCTION: Holds a Glow (the baked soft and lit pictures), and its methods each draw one piece: a light, a soft
 * puff, a solid dot and a fading streak. lensScale() lets a plugin size pixel-drawn shapes with the camera's zoom.
 * WHY: The plugins each drew these pieces their own way, so the same spark looked different in each and a fix in
 * one never reached the rest. The kinds and which pieces they use stay in each plugin, so moving a plugin onto the
 * painter changes nothing players see; new HD effects are built from these same pieces. Taken from Immersive
 * World, where it was proven first.
 * PRE: Client thread, while rendering. Unless a method says otherwise, g is in plain screen pixels (no scaling).
 * Hiding behind walls stays the plugin's own check, made before it calls a piece, as World does.
 * POST: Not applicable.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
public final class ParticlePainter
{
	/** A streak shorter than this, in pixels, isn't drawn: it would be a blot. */
	public static final double TRAIL_MIN_PIXELS = 1;
	/** Pixels per local unit at which lensScale() returns 1. */
	public static final double LENS_REFERENCE = 0.35;
	/** The smallest lensScale(), however far the camera is zoomed out. */
	public static final double LENS_MIN = 0.6;
	/** The largest lensScale(), however far the camera is zoomed in. */
	public static final double LENS_MAX = 1.8;

	/** The baked soft and lit pictures. */
	private final Glow glow;

	/**
	 * WHAT: A painter sharing a Glow with others.
	 * FUNCTION: Keeps it.
	 * WHY: Two overlays in one plugin can share one cache of pictures.
	 * PRE: glow is not null.
	 * POST: The painter is ready.
	 * RETURN: Not applicable.
	 * THROWS: NullPointerException if glow is null.
	 */
	public ParticlePainter(Glow glow)
	{
		this.glow = Checks.notNull(glow, "glow");
	}

	/**
	 * WHAT: A glowing light at a spot.
	 * FUNCTION: Glow.light().
	 * WHY: Embers, motes, fireflies and the halos of sparks.
	 * PRE: r in pixels; alpha 0 to 1.
	 * POST: The light is drawn; g's settings are as they were.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	public void light(Graphics2D g, double x, double y, double r, int rgb, double alpha)
	{
		glow.light(g, x, y, r, rgb, alpha);
	}

	/**
	 * WHAT: A soft round puff at a spot.
	 * FUNCTION: Glow.soft().
	 * WHY: Dust, smoke, steam and mist.
	 * PRE: r in pixels; alpha 0 to 1.
	 * POST: The puff is drawn; g's settings are as they were.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	public void soft(Graphics2D g, double x, double y, double r, int rgb, double alpha)
	{
		glow.soft(g, x, y, r, rgb, alpha);
	}

	/**
	 * WHAT: A solid round dot.
	 * FUNCTION: Fills a circle of radius r in the colour at the alpha, then puts g's paint back.
	 * WHY: The hard cores of sparks and embers, droplets and grit.
	 * PRE: r in pixels; alpha 0 to 1.
	 * POST: The dot is drawn; g's paint is as it was.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	public void dot(Graphics2D g, double x, double y, double r, int rgb, double alpha)
	{
		if (!(r > 0) || !(alpha > 0))
		{
			return;
		}
		Paint before = g.getPaint();
		g.setColor(Colours.colour(rgb, alpha));
		g.fill(new Ellipse2D.Double(x - r, y - r, r + r, r + r));
		g.setPaint(before);
	}

	/**
	 * WHAT: A streak that fades from clear at its tail to the colour at its head.
	 * FUNCTION: Skips a streak shorter than TRAIL_MIN_PIXELS, or with a line width below 0 or NaN; otherwise draws
	 * a round-capped line with a gradient from fully clear at (tailX, tailY) to the colour at alpha
	 * at (headX, headY).
	 * WHY: Sparks, embers and anything fast leave a trail; a gradient makes it read as motion, not a stick.
	 * PRE: line in pixels, 0 or more; alpha 0 to 1.
	 * POST: The streak is drawn; g's paint and stroke are as they were.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	public void streak(Graphics2D g, double tailX, double tailY, double headX, double headY, float line, int rgb,
		double alpha)
	{
		if (!(alpha > 0) || !(line >= 0) || !(Math.hypot(headX - tailX, headY - tailY) >= TRAIL_MIN_PIXELS))
		{
			return;
		}
		Paint paint = g.getPaint();
		Stroke stroke = g.getStroke();
		g.setStroke(new BasicStroke(line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setPaint(new GradientPaint((float) tailX, (float) tailY, Colours.colour(rgb, 0), (float) headX,
			(float) headY, Colours.colour(rgb, alpha)));
		g.draw(new Line2D.Double(tailX, tailY, headX, headY));
		g.setStroke(stroke);
		g.setPaint(paint);
	}

	/**
	 * WHAT: How much to scale a shape drawn in pixels so it keeps its size in the world as the camera zooms.
	 * FUNCTION: pixelsPerUnit over LENS_REFERENCE, kept between LENS_MIN and LENS_MAX. With no reading (0, below
	 * or NaN) it's 1.
	 * WHY: A leaf drawn at a fixed pixel size looks huge zoomed out and tiny zoomed in; the bounds stop it going
	 * unreadable at either end.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the scale, LENS_MIN to LENS_MAX
	 * THROWS: Nothing.
	 */
	public static double lensScale(double pixelsPerUnit)
	{
		if (!(pixelsPerUnit > 0))
		{
			return 1;
		}
		return Math.max(LENS_MIN, Math.min(LENS_MAX, pixelsPerUnit / LENS_REFERENCE));
	}
}
