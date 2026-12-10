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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import net.runelite.api.Perspective;
import org.junit.Test;

/**
 * WHAT: Tests the look from 1.1.0 on: the glow painter, quality limits, aging colours, leaves, Lens and range.
 * FUNCTION: Paints glows into a picture and checks their shape and cache, fills particles to each quality's limit,
 * checks embers and smoke change colour as they age, drops leaves, and checks the Lens scale, the edge fade and how
 * far the ambience and scenery reach.
 * WHY: These are the parts of the new look that can be checked without a running game.
 * PRE: None; no client is needed.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class LookTest
{
	/** How close two decimals must be to count as equal. */
	private static final double FLOAT_TOLERANCE = 1e-6;
	/** A seed for the particle dice. */
	private static final long DICE_SEED = 3;
	/** More particles than any limit allows. */
	private static final int FLOOD_COUNT = 5000;
	/** A plain blue, and one so close to it they share a picture. */
	private static final int PURE_BLUE = 0x0000FF;
	private static final int NEARLY_BLUE = 0x0001FE;
	/** Black, white and the grey halfway between, as 0xRRGGBB. */
	private static final int PURE_BLACK = 0x000000;
	private static final int PURE_WHITE = 0xFFFFFF;
	private static final int MIDDLE_GREY = 0x808080;
	/** An ember's colour as it's born. */
	private static final int EMBER_START = 0xFF9A3C;
	/** How bright a pixel must be to count as solid. */
	private static final int NEARLY_OPAQUE = 250;
	/** Steps between colours that land in different pictures: one past the bits COLOUR_KEY_MASK drops. */
	private static final int COLOUR_STEP = 8;
	/** How many steps fit in one colour channel. */
	private static final int STEPS_PER_CHANNEL = 32;
	/** Extra colours past the cache's limit. */
	private static final int PAST_LIMIT = 10;
	/** The size of the picture the glows are drawn into, and a radius that fits inside it. */
	private static final int CANVAS_SIZE = 32;
	private static final double GLOW_RADIUS = 8;
	/** How high a test leaf starts and how fast it falls, in local units and units per second. */
	private static final double LEAF_DROP = 300;
	private static final double LEAF_SPEED = 50;
	/** How fast the test leaf drifts sideways as it falls, in units per second. */
	private static final double LEAF_SIDEWAYS = 10;
	/** One test frame, in seconds. */
	private static final double TEST_FRAME = 0.05;
	/** How close a leaf's fade must be, allowing for the frame it lands part way through. */
	private static final double FADE_TOLERANCE = 0.02;
	/** Halfway: half the radius for falloff(), half the mix for blend(). */
	private static final double HALFWAY_POINT = 0.5;
	/** Lens readings far past either end of the scale's bounds, in pixels per local unit. */
	private static final double ZOOMED_FAR_IN = 100;
	private static final double ZOOMED_FAR_OUT = 0.01;
	/** Twice the range's reach: well past the edge fade. */
	private static final double PAST_EDGE = 2;
	/** A full camera turn in the game's camera unit, and a step that samples every quarter and the angles between. */
	private static final int CAMERA_TURN = 16384;
	private static final int CAMERA_STEP = 1000;
	/** Perspective's sine tables are fixed point: this is 1. */
	private static final double FIXED_ONE = 65536.0;
	/** How close an angle's sine must be to Perspective's table. */
	private static final double ANGLE_TOLERANCE = 1e-3;
	/** A doubled and a halved Particle range, as scales. */
	private static final double WIDE_RANGE = 2;
	private static final double NARROW_RANGE = 0.5;
	/** Where the test player stands, in local units; well inside the scene. */
	private static final double PLAYER_SPOT = 6400;
	/** How long the snow test runs, as frames of TEST_FRAME. */
	private static final int SNOW_FRAMES = 200;

	/**
	 * WHAT: Glow pictures are solid in the middle, clear at the rim, and lights are white-hot.
	 * FUNCTION: Checks falloff() at the middle, halfway and the rim, then bakes a blue puff and a blue light and
	 * checks the centre and corner pixels.
	 * WHY: A hard rim or a dull light would undo the point of the painter.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void glowsAreSoftAndLightsAreHot()
	{
		assertEquals(1, Glow.falloff(0), FLOAT_TOLERANCE);
		assertEquals(0, Glow.falloff(1), FLOAT_TOLERANCE);
		double halfway = Glow.falloff(HALFWAY_POINT);
		assertTrue(halfway > 0 && halfway < 1);
		int middle = Glow.SPRITE_SIZE / 2;
		BufferedImage puff = Glow.bake(PURE_BLUE, false);
		BufferedImage light = Glow.bake(PURE_BLUE, true);
		assertTrue((puff.getRGB(middle, middle) >>> Glow.ALPHA_SHIFT) >= NEARLY_OPAQUE);
		assertEquals(0, puff.getRGB(0, 0) >>> Glow.ALPHA_SHIFT);
		assertEquals(0, (puff.getRGB(middle, middle) >> Glow.RED_SHIFT) & Glow.CHANNEL_MASK);
		assertTrue(((light.getRGB(middle, middle) >> Glow.RED_SHIFT) & Glow.CHANNEL_MASK) > 0);
	}

	/**
	 * WHAT: Near-identical colours share a picture, and the cache never grows past MAX_SPRITES.
	 * FUNCTION: Draws blue and nearly-blue puffs and a blue light into a small picture, counts the cache and checks
	 * the picture's composite is put back, then draws more distinct colours than the limit and checks the count
	 * stays within it.
	 * WHY: Colours that change with age must not bake pictures forever, and a composite left behind would fade the
	 * solid core drawn after a glow.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void glowPicturesAreSharedAndLimited()
	{
		Glow glow = new Glow();
		BufferedImage canvas = new BufferedImage(CANVAS_SIZE, CANVAS_SIZE, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = canvas.createGraphics();
		try
		{
			Composite before = g.getComposite();
			glow.soft(g, CANVAS_SIZE / 2.0, CANVAS_SIZE / 2.0, GLOW_RADIUS, PURE_BLUE, HALFWAY_POINT);
			glow.soft(g, CANVAS_SIZE / 2.0, CANVAS_SIZE / 2.0, GLOW_RADIUS, NEARLY_BLUE, 1);
			assertEquals(1, glow.size());
			glow.light(g, CANVAS_SIZE / 2.0, CANVAS_SIZE / 2.0, GLOW_RADIUS, PURE_BLUE, HALFWAY_POINT);
			assertEquals(2, glow.size());
			assertSame(before, g.getComposite());
			for (int i = 0; i < Glow.MAX_SPRITES + PAST_LIMIT; i++)
			{
				int rgb = (i % STEPS_PER_CHANNEL) * COLOUR_STEP
					| (i / STEPS_PER_CHANNEL) * COLOUR_STEP << Glow.GREEN_SHIFT;
				glow.soft(g, CANVAS_SIZE / 2.0, CANVAS_SIZE / 2.0, GLOW_RADIUS, rgb, 1);
			}
			assertTrue(glow.size() > 0 && glow.size() <= Glow.MAX_SPRITES);
		}
		finally
		{
			g.dispose();
		}
	}

	/**
	 * WHAT: Colours blend from one end to the other.
	 * FUNCTION: Checks black to white at the start, the end, halfway and past the end.
	 * WHY: Lights and ageing colours are built on it.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void coloursBlend()
	{
		assertEquals(PURE_BLACK, Glow.blend(PURE_BLACK, PURE_WHITE, 0));
		assertEquals(PURE_WHITE, Glow.blend(PURE_BLACK, PURE_WHITE, 1));
		assertEquals(MIDDLE_GREY, Glow.blend(PURE_BLACK, PURE_WHITE, HALFWAY_POINT));
		assertEquals(PURE_WHITE, Glow.blend(PURE_BLACK, PURE_WHITE, 2));
	}

	/**
	 * WHAT: Each quality keeps to its particle limit, and ambience keeps its share.
	 * FUNCTION: Floods a LOW system and checks the count stops at LOW_LIMIT and ambience has no room, then raises the
	 * limit to HIGH and checks ambience has room again. Also checks what each quality draws and that a limit below
	 * 1 is refused.
	 * WHY: The quality setting is how slower computers stay smooth.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void qualityLimitsParticles()
	{
		Particles particles = new Particles(DICE_SEED);
		particles.setLimit(ImmersiveWorldConfig.Quality.LOW.limit);
		particles.burst(Particles.Kind.DUST, 0, 0, 0, FLOOD_COUNT, 1, PURE_WHITE);
		assertEquals(ImmersiveWorldConfig.LOW_LIMIT, particles.getLive().size());
		assertFalse(Ambience.hasAmbientRoom(particles));
		particles.setLimit(ImmersiveWorldConfig.Quality.HIGH.limit);
		assertTrue(Ambience.hasAmbientRoom(particles));
		assertFalse(ImmersiveWorldConfig.Quality.LOW.glow);
		assertTrue(ImmersiveWorldConfig.Quality.MEDIUM.glow && ImmersiveWorldConfig.Quality.HIGH.glow);
		assertFalse(ImmersiveWorldConfig.Quality.LOW.details || ImmersiveWorldConfig.Quality.MEDIUM.details);
		assertTrue(ImmersiveWorldConfig.Quality.HIGH.details);
		boolean refused = false;
		try
		{
			particles.setLimit(0);
		}
		catch (IllegalArgumentException e)
		{
			refused = true;
		}
		assertTrue(refused);
	}

	/**
	 * WHAT: Embers cool and smoke thins as they age; other kinds keep their colour.
	 * FUNCTION: Checks an ember at birth and death, smoke at death and a flake at death.
	 * WHY: The colour shift is part of the new look.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void coloursAgeByKind()
	{
		assertEquals(EMBER_START, WorldOverlay.tint(Particles.Kind.EMBER, EMBER_START, 0));
		assertEquals(WorldOverlay.EMBER_COOLED, WorldOverlay.tint(Particles.Kind.EMBER, EMBER_START, 1));
		assertEquals(WorldOverlay.SMOKE_THINNED, WorldOverlay.tint(Particles.Kind.SMOKE, PURE_BLACK, 1));
		assertEquals(PURE_WHITE, WorldOverlay.tint(Particles.Kind.FLAKE, PURE_WHITE, 1));
	}

	/**
	 * WHAT: Leaves are shaped for their tree, land, lie on the ground and fade.
	 * FUNCTION: Checks which colours get the maple shape and narrower leaves, then drops a drifting leaf and a
	 * snowflake from LEAF_DROP and checks the leaf fades in, is solid while falling, lands, stays still on the
	 * ground and fades out before it goes, while the flake is removed as it lands.
	 * WHY: A leaf that vanished the moment it touched the ground looked like it fell through it.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void leavesLandAndFade()
	{
		assertTrue(WorldOverlay.isMaple(Scenery.MAPLE_LEAF) && WorldOverlay.isMaple(Scenery.MAPLE_GOLD));
		assertFalse(WorldOverlay.isMaple(Scenery.GREEN_LEAF));
		assertEquals(1, WorldOverlay.narrowness(Scenery.GREEN_LEAF), FLOAT_TOLERANCE);
		assertTrue(WorldOverlay.narrowness(Scenery.YEW_LEAF) < WorldOverlay.narrowness(Scenery.WILLOW_LEAF));
		assertTrue(WorldOverlay.narrowness(Scenery.WILLOW_LEAF) < 1);
		assertEquals(WorldOverlay.narrowness(Scenery.WILLOW_LEAF), WorldOverlay.narrowness(Scenery.WILLOW_DARK),
			FLOAT_TOLERANCE);
		assertEquals(WorldOverlay.narrowness(Scenery.YEW_LEAF), WorldOverlay.narrowness(Scenery.YEW_LIGHT),
			FLOAT_TOLERANCE);
		Particles particles = new Particles(DICE_SEED);
		double fallSeconds = LEAF_DROP / LEAF_SPEED;
		particles.drift(Particles.Kind.LEAF, 0, 0, LEAF_DROP, LEAF_SIDEWAYS, 0, -LEAF_SPEED,
			fallSeconds + Scenery.LEAF_REST_SECONDS, Scenery.LEAF_SIZE, Scenery.GREEN_LEAF);
		Particles.Particle leaf = particles.getLive().get(0);
		particles.drift(Particles.Kind.FLAKE, 0, 0, LEAF_DROP, 0, 0, -LEAF_SPEED,
			fallSeconds + Scenery.LEAF_REST_SECONDS, Scenery.LEAF_SIZE, PURE_WHITE);
		assertEquals(0, WorldOverlay.leafFade(leaf), FLOAT_TOLERANCE);
		advance(particles, fallSeconds * HALFWAY_POINT);
		assertEquals(1, WorldOverlay.leafFade(leaf), FLOAT_TOLERANCE);
		advance(particles, fallSeconds * HALFWAY_POINT + Scenery.LEAF_REST_SECONDS * HALFWAY_POINT);
		assertEquals(1, particles.getLive().size());
		assertSame(leaf, particles.getLive().get(0));
		assertEquals(0, leaf.z, FLOAT_TOLERANCE);
		assertEquals(HALFWAY_POINT, WorldOverlay.leafFade(leaf), FADE_TOLERANCE);
		double landedAt = leaf.x;
		advance(particles, Scenery.LEAF_REST_SECONDS * HALFWAY_POINT * HALFWAY_POINT);
		assertEquals(landedAt, leaf.x, FLOAT_TOLERANCE);
	}

	/**
	 * WHAT: Lens grows and shrinks pixel-tuned kinds within bounds, and weather fades out at the range's edge.
	 * FUNCTION: Checks lensScale() at the reference, past both bounds and with no reading; which kinds are sized in
	 * pixels; edgeFade() inside, at the start of the fade, halfway through it, at the edge and past it; and that
	 * cameraAngle() matches Perspective's own tables all the way round.
	 * WHY: A runaway scale would make far snow vanish or a near leaf fill the screen; a hard edge shows the square.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void lensAndEdgeFadeStayInBounds()
	{
		assertEquals(1, WorldOverlay.lensScale(WorldOverlay.LENS_REFERENCE), FLOAT_TOLERANCE);
		assertEquals(WorldOverlay.LENS_MAX, WorldOverlay.lensScale(ZOOMED_FAR_IN), FLOAT_TOLERANCE);
		assertEquals(WorldOverlay.LENS_MIN, WorldOverlay.lensScale(ZOOMED_FAR_OUT), FLOAT_TOLERANCE);
		assertEquals(1, WorldOverlay.lensScale(0), FLOAT_TOLERANCE);
		assertEquals(1, WorldOverlay.lensScale(Double.NaN), FLOAT_TOLERANCE);
		assertTrue(WorldOverlay.sizedInPixels(Particles.Kind.LEAF));
		assertTrue(WorldOverlay.sizedInPixels(Particles.Kind.GLINT));
		assertFalse(WorldOverlay.sizedInPixels(Particles.Kind.SMOKE));
		assertFalse(WorldOverlay.sizedInPixels(Particles.Kind.WISP));
		assertEquals(1, WorldOverlay.edgeFade(0), FLOAT_TOLERANCE);
		assertEquals(1, WorldOverlay.edgeFade(WorldOverlay.EDGE_FADE_FROM), FLOAT_TOLERANCE);
		double middle = (WorldOverlay.EDGE_FADE_FROM + 1) * HALFWAY_POINT;
		assertEquals(HALFWAY_POINT, WorldOverlay.edgeFade(middle), FLOAT_TOLERANCE);
		assertEquals(0, WorldOverlay.edgeFade(1), FLOAT_TOLERANCE);
		assertEquals(0, WorldOverlay.edgeFade(PAST_EDGE), FLOAT_TOLERANCE);
		for (int yaw = 0; yaw < CAMERA_TURN; yaw += CAMERA_STEP)
		{
			double angle = WorldOverlay.cameraAngle(yaw);
			assertEquals(Perspective.COSINE14[yaw] / FIXED_ONE, Math.cos(angle), ANGLE_TOLERANCE);
			assertEquals(Perspective.SINE14[yaw] / FIXED_ONE, Math.sin(angle), ANGLE_TOLERANCE);
		}
	}

	/**
	 * WHAT: The Particle range widens the ambience and scenery, and snow fills the wider square.
	 * FUNCTION: Checks every reach at a doubled and a halved range, that a range of 0 is refused, then snows at the
	 * doubled range for SNOW_FRAMES and checks every flake stays in the wider square and some pass the normal one.
	 * WHY: A wider range that only moved the edge, without more particles, would leave the air thin.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void rangeWidensTheWorld()
	{
		Ambience ambience = new Ambience();
		ambience.setRange(WIDE_RANGE);
		assertEquals(Ambience.SURVEY_RADIUS * (int) WIDE_RANGE, ambience.surveyRadius());
		assertEquals(Ambience.SPAWN_AREA * WIDE_RANGE, ambience.spawnArea(), FLOAT_TOLERANCE);
		assertEquals(WIDE_RANGE * WIDE_RANGE, ambience.area(), FLOAT_TOLERANCE);
		assertEquals(Ambience.MAX_PER_FRAME * (int) (WIDE_RANGE * WIDE_RANGE), ambience.perFrame());
		Scenery scenery = new Scenery(null);
		scenery.setRange(NARROW_RANGE);
		assertEquals(Math.round(Scenery.SCENERY_RADIUS * NARROW_RANGE), scenery.radius());
		assertThrows(IllegalArgumentException.class, () -> ambience.setRange(0));
		ambience.set(1, 0, 0, new ArrayList<>(), new ArrayList<>());
		Ambience.Switches on = new Ambience.Switches();
		on.snow = true;
		Particles particles = new Particles(DICE_SEED);
		boolean pastNormal = false;
		for (int i = 0; i < SNOW_FRAMES; i++)
		{
			ambience.spawn(particles, on, PLAYER_SPOT, PLAYER_SPOT, TEST_FRAME, 1);
			for (Particles.Particle p : particles.getLive())
			{
				double away = Math.max(Math.abs(p.x - PLAYER_SPOT), Math.abs(p.y - PLAYER_SPOT));
				assertTrue(away <= ambience.spawnArea() + Ambience.FLAKE_DRIFT * SNOW_FRAMES * TEST_FRAME);
				pastNormal |= away > Ambience.SPAWN_AREA;
			}
			particles.update(TEST_FRAME);
		}
		assertTrue(pastNormal);
	}

	/**
	 * WHAT: Moves particles on by some seconds, a frame at a time.
	 * FUNCTION: Calls update() with TEST_FRAME until the time is used up, then once more with what's left.
	 * WHY: update() caps each step at Particles.MAX_STEP, so one big step would lose time.
	 * PRE: particles isn't null; seconds is 0 or more.
	 * POST: The particles have moved and aged by that many seconds.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void advance(Particles particles, double seconds)
	{
		double left = seconds;
		while (left > TEST_FRAME)
		{
			particles.update(TEST_FRAME);
			left -= TEST_FRAME;
		}
		particles.update(left);
	}
}
