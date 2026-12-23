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

import com.immersiveworld.kit.core.Motion;
import java.awt.AlphaComposite;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * WHAT: The painter for soft puffs and glowing lights, drawn from small pictures baked once per colour.
 * FUNCTION: The first time a colour is asked for, bake() paints a SPRITE_SIZE square: clear at the edge, solid at
 * the centre, with a smooth bell-shaped falloff in between. A light also turns white towards its middle, so it
 * looks hot. After that, soft() and light() just stretch the right picture over the spot at the alpha asked for;
 * stretched() draws one as a turned oval (a streak or a pillar of steam), and onGround() maps a soft one onto the
 * slanted square a circle on the ground makes on the screen. Pictures are kept in a small cache of MAX_SPRITES;
 * past that, the one used longest ago makes way.
 * WHY: Building a radial gradient for every particle every frame was the slowest part of drawing, and its straight
 * falloff left a hard rim. A baked picture is quicker to draw and softer to look at. Taken from Immersive World,
 * where it was proven first.
 * PRE: Client thread. Screen spots and radii are in pixels; colours are 0xRRGGBB.
 * POST: Not applicable.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
public final class Glow
{
	/** How wide and tall each baked picture is, in pixels. */
	public static final int SPRITE_SIZE = 64;
	/** How many pictures the cache keeps before it starts over. */
	public static final int MAX_SPRITES = 128;
	/** How steep the bell curve is: higher means a smaller bright middle. */
	public static final double FALLOFF_STEEPNESS = 2;
	/** Which bits of a colour pick its picture: the low three bits of each channel are ignored. */
	public static final int COLOUR_KEY_MASK = 0xF8F8F8;
	/** Marks a light's key, so a light and a puff of the same colour get different pictures. */
	public static final int LIGHT_KEY_FLAG = 1 << 24;
	/** How much of a light's radius its white-hot heart takes up. */
	public static final double LIGHT_CORE = 0.35;
	/** How far a light's heart is pushed toward white. */
	public static final double LIGHT_WHITENESS = 0.75;
	/** Half a pixel, so distances are measured from each pixel's middle. */
	public static final double HALF_PIXEL = 0.5;
	/** The bell curve's height at the rim, before falloff() stretches it to 0: e to the minus FALLOFF_STEEPNESS. */
	private static final double RIM_LEVEL = Math.exp(-FALLOFF_STEEPNESS);
	/** The width of a picture in the unit square a transform maps it onto: from -1 to 1. */
	private static final double UNIT_WIDTH = 2;
	/** How full the cache map may get before it grows (the usual HashMap default). */
	private static final float CACHE_LOAD_FACTOR = 0.75f;

	/** The baked pictures, by colour key, the one used longest ago first. */
	private final Map<Integer, BufferedImage> sprites;
	/** The transform drawMapped() builds each picture's placement in, reused for every call (client thread only). */
	private final AffineTransform mapped = new AffineTransform();

	/**
	 * WHAT: An empty Glow.
	 * FUNCTION: Makes the picture cache: a map kept in order of use that drops its oldest picture once it would
	 * hold more than MAX_SPRITES.
	 * WHY: Colours that change with age (an ember cooling) keep asking for new pictures. Dropping only the oldest
	 * one, rather than all of them, means a busy frame rebakes one picture, not a hundred.
	 * PRE: None.
	 * POST: The cache is empty.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	public Glow()
	{
		sprites = new LinkedHashMap<Integer, BufferedImage>(MAX_SPRITES, CACHE_LOAD_FACTOR, true)
		{
			/**
			 * WHAT: Whether to drop the oldest picture after a new one is added.
			 * FUNCTION: True once the cache holds more than MAX_SPRITES.
			 * WHY: Keeps the cache at MAX_SPRITES.
			 * PRE: Called by LinkedHashMap after each put.
			 * POST: Nothing changes here; the map drops the entry if this returns true.
			 * RETURN: true to drop the oldest
			 * THROWS: Nothing.
			 */
			@Override
			protected boolean removeEldestEntry(Map.Entry<Integer, BufferedImage> eldest)
			{
				return size() > MAX_SPRITES;
			}
		};
	}

	/**
	 * WHAT: Draws a soft round puff, solid in the middle and fading smoothly to nothing at radius r.
	 * FUNCTION: Stretches the colour's puff picture over the square around (x, y) at the given alpha.
	 * WHY: Dust, powder, smoke, mist and breath, and the halos around lights.
	 * PRE: Client thread, while rendering. r is in pixels; alpha is 0 to 1.
	 * POST: The puff is drawn; g's settings are as they were.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	public void soft(Graphics2D g, double x, double y, double r, int rgb, double alpha)
	{
		draw(g, x, y, r, sprite(rgb, false), alpha);
	}

	/**
	 * WHAT: Draws a glowing light: the colour at its rim and a white-hot heart.
	 * FUNCTION: Like soft(), with the colour's light picture.
	 * WHY: Embers, fireflies, motes and glints should look lit, not painted.
	 * PRE: As soft().
	 * POST: As soft().
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	public void light(Graphics2D g, double x, double y, double r, int rgb, double alpha)
	{
		draw(g, x, y, r, sprite(rgb, true), alpha);
	}

	/**
	 * WHAT: Draws a puff or a light stretched into an oval and turned.
	 * FUNCTION: Skips anything clear or not a real size; otherwise moves to (x, y), turns by angle, and stretches the
	 * colour's picture (a light's if light is true) to rx across and ry down, at the alpha asked for.
	 * WHY: A flame's glow is taller than it is wide, a pillar of light is a tall thin oval, and steam stretches as it
	 * rises; a round puff can't make any of them.
	 * PRE: Client thread, while rendering. rx and ry are half-widths in pixels; angle is radians, clockwise on the
	 * screen; alpha is 0 to 1.
	 * POST: The picture is drawn; g's composite and transform are as they were.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	public void stretched(Graphics2D g, double x, double y, double rx, double ry, double angle, int rgb, double alpha,
		boolean light)
	{
		if (!(rx > 0) || !(ry > 0) || !Double.isFinite(x + y + rx + ry + angle))
		{
			return;
		}
		AffineTransform place = AffineTransform.getTranslateInstance(x, y);
		place.rotate(angle);
		place.scale(rx, ry);
		drawMapped(g, place, sprite(rgb, light), alpha);
	}

	/**
	 * WHAT: Draws a soft puff onto a slanted square: the shape a circle on the ground takes on the screen.
	 * FUNCTION: Maps the picture's middle to (centreX, centreY), its right edge's middle to (rightX, rightY) and its
	 * bottom edge's middle to (downX, downY), so it lies along those two screen directions, and draws it at alpha.
	 * Skips anything clear or not a real number.
	 * WHY: A glow on the ground under a fire, or the shadow of a falling leaf, must tilt and squash with the ground as
	 * the camera turns and tips, not stay a flat oval stuck to the screen.
	 * PRE: Client thread, while rendering. The three spots are the screen spots of a ground circle's middle and of
	 * two points one radius away from it along two directions at right angles; alpha is 0 to 1.
	 * POST: The picture is drawn; g's composite and transform are as they were.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	public void onGround(Graphics2D g, double centreX, double centreY, double rightX, double rightY, double downX,
		double downY, int rgb, double alpha)
	{
		if (!Double.isFinite(centreX + centreY + rightX + rightY + downX + downY))
		{
			return;
		}
		AffineTransform place = new AffineTransform(rightX - centreX, rightY - centreY, downX - centreX,
			downY - centreY, centreX, centreY);
		drawMapped(g, place, sprite(rgb, false), alpha);
	}

	/**
	 * WHAT: Stretches one picture over a square at an alpha.
	 * FUNCTION: Skips anything clear, with no size, or with a spot or radius that isn't a real number (NaN or
	 * infinite); otherwise sets an alpha composite (replacing any alpha composite already on g, not multiplying
	 * it), draws the picture from (x - r, y - r), 2r wide and tall, rounded to whole pixels, and then
	 * puts the old composite back.
	 * WHY: soft() and light() differ only in their picture. Putting the composite back matters: a spark's solid
	 * core is drawn right after its glow and would otherwise come out faded.
	 * PRE: Client thread, while rendering.
	 * POST: The picture is drawn; g's composite is as it was.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void draw(Graphics2D g, double x, double y, double r, BufferedImage picture, double alpha)
	{
		double strength = Motion.clamp(alpha);
		if (!(strength > 0) || !(r > 0) || !Double.isFinite(x + y + r))
		{
			return;
		}
		int width = Math.max(1, (int) Math.round(r + r));
		Composite before = g.getComposite();
		g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) strength));
		g.drawImage(picture, (int) Math.round(x - r), (int) Math.round(y - r), width, width, null);
		g.setComposite(before);
	}

	/**
	 * WHAT: Draws one picture through a transform that maps the square from -1 to 1 onto the screen.
	 * FUNCTION: Skips anything clear; otherwise scales the picture from its own pixels down to that unit square,
	 * sets an alpha composite (replacing any alpha composite already on g), draws it through the transform (on top
	 * of g's own, which is never changed), and puts the composite back.
	 * WHY: stretched() and onGround() differ only in their transform. One scratch transform is reused, so a busy
	 * frame makes no garbage here.
	 * PRE: Client thread, while rendering. place is not null.
	 * POST: The picture is drawn; g's composite and transform are as they were.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawMapped(Graphics2D g, AffineTransform place, BufferedImage picture, double alpha)
	{
		double strength = Motion.clamp(alpha);
		if (!(strength > 0))
		{
			return;
		}
		AffineTransform image = mapped;
		image.setTransform(place);
		image.translate(-1, -1);
		image.scale(UNIT_WIDTH / SPRITE_SIZE, UNIT_WIDTH / SPRITE_SIZE);
		Composite before = g.getComposite();
		g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) strength));
		g.drawImage(picture, image, null);
		g.setComposite(before);
	}

	/**
	 * WHAT: The picture for a colour, baked the first time it's needed.
	 * FUNCTION: Keys the colour by its top bits (plus LIGHT_KEY_FLAG for a light) and, on a miss, bakes the exact
	 * colour first asked for. Adding past MAX_SPRITES drops the picture used longest ago.
	 * WHY: One picture serves every particle of that colour, and colours that change with age can't keep baking
	 * new pictures without end.
	 * PRE: Client thread.
	 * POST: The picture may be added to the cache.
	 * RETURN: the picture
	 * THROWS: Nothing.
	 */
	private BufferedImage sprite(int rgb, boolean light)
	{
		int key = (rgb & COLOUR_KEY_MASK) | (light ? LIGHT_KEY_FLAG : 0);
		BufferedImage picture = sprites.get(key);
		if (picture == null)
		{
			picture = bake(rgb, light);
			sprites.put(key, picture);
		}
		return picture;
	}

	/**
	 * WHAT: Paints one picture.
	 * FUNCTION: For every pixel, measures its distance from the middle as a part of the radius and sets its alpha by
	 * falloff(). For a light, it also pushes the colour towards white by LIGHT_WHITENESS times the falloff of that
	 * distance over LIGHT_CORE.
	 * WHY: Painted once, drawn thousands of times.
	 * PRE: rgb is 0xRRGGBB; any top byte is ignored.
	 * POST: Nothing changes.
	 * RETURN: a SPRITE_SIZE square picture with see-through edges
	 * THROWS: Nothing.
	 */
	public static BufferedImage bake(int rgb, boolean light)
	{
		int colourOnly = rgb & Colours.WHITE_RGB;
		BufferedImage picture = new BufferedImage(SPRITE_SIZE, SPRITE_SIZE, BufferedImage.TYPE_INT_ARGB);
		double half = SPRITE_SIZE / 2.0;
		for (int px = 0; px < SPRITE_SIZE; px++)
		{
			for (int py = 0; py < SPRITE_SIZE; py++)
			{
				double reach = Math.hypot(px + HALF_PIXEL - half, py + HALF_PIXEL - half) / half;
				int alpha = (int) Math.round(Colours.OPAQUE_ALPHA * falloff(reach));
				int colour = light
					? Colours.blend(colourOnly, Colours.WHITE_RGB, LIGHT_WHITENESS * falloff(reach / LIGHT_CORE))
					: colourOnly;
				picture.setRGB(px, py, alpha << Colours.ALPHA_SHIFT | colour);
			}
		}
		return picture;
	}

	/**
	 * WHAT: How solid a soft shape is at a distance from its middle.
	 * FUNCTION: A bell curve, e to the minus FALLOFF_STEEPNESS times the distance squared, shifted and stretched so
	 * it's exactly 1 at the middle and 0 at the rim.
	 * WHY: A bell has no hard edge and no flat top, so puffs blend into each other.
	 * PRE: reach is the distance as a part of the radius (0 at the middle, 1 at the rim).
	 * POST: Nothing changes.
	 * RETURN: 0 to 1; 0 at the rim and beyond
	 * THROWS: Nothing.
	 */
	public static double falloff(double reach)
	{
		if (reach >= 1)
		{
			return 0;
		}
		return Motion.clamp((Math.exp(-FALLOFF_STEEPNESS * reach * reach) - RIM_LEVEL) / (1 - RIM_LEVEL));
	}
}
