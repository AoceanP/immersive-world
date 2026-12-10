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
package com.immersiveworld;

import java.awt.AlphaComposite;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/**
 * WHAT: The painter for soft puffs and glowing lights, drawn from small pictures baked once per colour.
 * FUNCTION: The first time a colour is asked for, bake() paints a SPRITE_SIZE square: clear at the edge, solid at
 * the centre, with a smooth bell-shaped falloff in between. A light also turns white towards its middle, so it
 * looks hot. After that, soft() and light() just stretch the right picture over the spot at the alpha asked for.
 * Pictures are kept in a small cache that starts over once it holds MAX_SPRITES.
 * WHY: Building a radial gradient for every particle every frame was the slowest part of drawing, and its straight
 * falloff left a hard rim. A baked picture is quicker to draw and softer to look at.
 * PRE: Client thread. Screen spots and radii are in pixels; colours are 0xRRGGBB.
 * POST: Not applicable.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class Glow
{
	/** The width and height of a baked picture, in pixels; it's stretched to any size when drawn. */
	static final int SPRITE_SIZE = 64;
	/** The most pictures kept at once. */
	static final int MAX_SPRITES = 128;
	/** How steeply the bell falls away from the centre; higher keeps more of the picture faint. */
	static final double FALLOFF_STEEPNESS = 2;
	/** Keeps the top five bits of each colour channel, so near-identical colours share one picture. */
	static final int COLOUR_KEY_MASK = 0xF8F8F8;
	/** Marks a light's key apart from a puff's of the same colour. */
	static final int LIGHT_KEY_FLAG = 1 << 24;
	/** A light's white heart reaches this part of its radius. */
	static final double LIGHT_CORE = 0.35;
	/** How far a light's very centre is pushed towards white, from 0 (none) to 1 (pure white). */
	static final double LIGHT_WHITENESS = 0.75;
	/** Pure white, as 0xRRGGBB; also keeps just the colour bits of a value. */
	static final int WHITE_RGB = 0xFFFFFF;
	/** Fully solid, as an alpha from 0 to 255. */
	static final int OPAQUE_ALPHA = 255;
	/** Bit offsets of alpha, red and green in 0xAARRGGBB, and one 8-bit channel. */
	static final int ALPHA_SHIFT = 24;
	static final int RED_SHIFT = 16;
	static final int GREEN_SHIFT = 8;
	static final int CHANNEL_MASK = 0xFF;
	/** Half a pixel, so each pixel is measured from its middle. */
	static final double HALF_PIXEL = 0.5;

	/** The baked pictures, by colour key. */
	private final Map<Integer, BufferedImage> sprites = new HashMap<>();

	/**
	 * WHAT: Draws a soft round puff, solid in the middle and fading smoothly to nothing at radius r.
	 * FUNCTION: Stretches the colour's puff picture over the square around (x, y) at the given alpha.
	 * WHY: Dust, powder, smoke, mist and breath, and the halos around lights.
	 * PRE: Client thread, while rendering. r is in pixels; alpha is 0 to 1.
	 * POST: The puff is drawn; g's settings are as they were.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void soft(Graphics2D g, double x, double y, double r, int rgb, double alpha)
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
	void light(Graphics2D g, double x, double y, double r, int rgb, double alpha)
	{
		draw(g, x, y, r, sprite(rgb, true), alpha);
	}

	/**
	 * WHAT: How many pictures are baked right now.
	 * FUNCTION: The cache's size.
	 * WHY: Tests check the cache shares and limits pictures.
	 * PRE: Client thread.
	 * POST: Nothing changes.
	 * RETURN: the count
	 * THROWS: Nothing.
	 */
	int size()
	{
		return sprites.size();
	}

	/**
	 * WHAT: Stretches one picture over a square at an alpha.
	 * FUNCTION: Skips anything clear or with no size; otherwise sets an alpha composite, draws the picture from
	 * (x - r, y - r), 2r wide and tall, rounded to whole pixels, and puts the old composite back.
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
		if (!(strength > 0) || !(r > 0))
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
	 * WHAT: The picture for a colour, baked the first time it's needed.
	 * FUNCTION: Keys the colour by its top bits (plus LIGHT_KEY_FLAG for a light) and, on a miss, bakes the exact
	 * colour first asked for. A miss with MAX_SPRITES already kept empties the cache first.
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
			if (sprites.size() >= MAX_SPRITES)
			{
				sprites.clear();
			}
			picture = bake(rgb & WHITE_RGB, light);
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
	 * PRE: rgb is 0xRRGGBB.
	 * POST: Nothing changes.
	 * RETURN: a SPRITE_SIZE square picture with see-through edges
	 * THROWS: Nothing.
	 */
	static BufferedImage bake(int rgb, boolean light)
	{
		BufferedImage picture = new BufferedImage(SPRITE_SIZE, SPRITE_SIZE, BufferedImage.TYPE_INT_ARGB);
		double half = SPRITE_SIZE / 2.0;
		for (int px = 0; px < SPRITE_SIZE; px++)
		{
			for (int py = 0; py < SPRITE_SIZE; py++)
			{
				double reach = Math.hypot(px + HALF_PIXEL - half, py + HALF_PIXEL - half) / half;
				int alpha = (int) Math.round(OPAQUE_ALPHA * falloff(reach));
				int colour = light ? blend(rgb, WHITE_RGB, LIGHT_WHITENESS * falloff(reach / LIGHT_CORE)) : rgb;
				picture.setRGB(px, py, alpha << ALPHA_SHIFT | colour);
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
	static double falloff(double reach)
	{
		if (reach >= 1)
		{
			return 0;
		}
		double rim = Math.exp(-FALLOFF_STEEPNESS);
		return Motion.clamp((Math.exp(-FALLOFF_STEEPNESS * reach * reach) - rim) / (1 - rim));
	}

	/**
	 * WHAT: A colour part way between two others.
	 * FUNCTION: Mixes each channel, from all of from at t = 0 to all of to at t = 1 (t is clamped).
	 * WHY: Lights turn white at the heart, and particles change colour as they age.
	 * PRE: Colours are 0xRRGGBB.
	 * POST: Nothing changes.
	 * RETURN: the mixed colour, 0xRRGGBB
	 * THROWS: Nothing.
	 */
	static int blend(int from, int to, double t)
	{
		double mix = Motion.clamp(t);
		int red = channel(from >> RED_SHIFT, to >> RED_SHIFT, mix);
		int green = channel(from >> GREEN_SHIFT, to >> GREEN_SHIFT, mix);
		int blue = channel(from, to, mix);
		return red << RED_SHIFT | green << GREEN_SHIFT | blue;
	}

	/**
	 * WHAT: One 8-bit channel part way between two others.
	 * FUNCTION: Keeps the low eight bits of each and mixes them.
	 * WHY: Keeps blend() short.
	 * PRE: mix is 0 to 1.
	 * POST: Nothing changes.
	 * RETURN: 0 to 255
	 * THROWS: Nothing.
	 */
	private static int channel(int from, int to, double mix)
	{
		int a = from & CHANNEL_MASK;
		int b = to & CHANNEL_MASK;
		return (int) Math.round(a + (b - a) * mix);
	}
}
