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

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.Paint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * WHAT: Draws everything Immersive World shows: marks on the ground, then the particles above them.
 * FUNCTION: Each frame, render():
 * 1. works out how much real time passed;
 * 2. lets Footsteps play this frame's steps, Ambience add this frame's weather and breath, Caves add drips, bats,
 *    mist and pool fish underground, Weather add rain, and Scenery add its leaves, smoke, mist, spores and torch
 *    dust;
 * 3. moves the particles and ages the marks;
 * 4. gathers the walls, objects, roofs, raised ground and boats nearby (Occlusion), then lays each mark flat on
 *    the ground in perspective and draws each particle in its kind's style, skipping anything hidden behind them.
 * Soft puffs and lights come from Glow's baked pictures. The Particle quality setting picks the extras: LOW draws
 * plain soft puffs, MEDIUM adds white-hot lights, glint halos and colours that change with age, and HIGH adds
 * shadows under leaves and butterflies, fireflies' glow on the ground, spark trails and eight-point glints.
 * Every piece is drawn through guardedDraw(), so one that fails is skipped and the rest still show.
 * WHY: One overlay keeps the frame order right: ground marks under the dust, dust under the snow.
 * PRE: Added by the plugin. Client thread.
 * POST: Draws only; nothing in the game changes.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
class WorldOverlay extends Overlay
{
	/** Debug log only, as the Plugin Hub asks. */
	private static final Logger LOG = LoggerFactory.getLogger(WorldOverlay.class);
	/** Nanoseconds in a second. */
	private static final double NANOS_PER_SECOND = 1e9;
	/** A fixed seed, so the dice are the same each run (handy for tests and screenshots). */
	private static final long PARTICLE_SEED = 7;
	/** A whole 100 percent; Particle density and range are divided by it to get a scale, so 100% is 1. */
	static final double FULL_PERCENT = 100.0;
	/** The edge of the view counts for rain out to this far from you, in local units (Weather.MAX_RAIN_TILES). */
	static final double MAX_RAIN_REACH = Weather.MAX_RAIN_TILES * Ground.TILE_SIZE;
	/** The edge of the view is looked for in rings this far apart, in local units (two tiles). */
	private static final double VIEW_RING_STEP = 2 * Ground.TILE_SIZE;
	/** How many directions each ring is looked along. */
	private static final int VIEW_DIRECTIONS = 24;
	/** How many flat strips the sky tint is drawn in; a smooth blend over the whole view costs far more. */
	private static final int VEIL_BANDS = 96;
	/** How fast the rain's reach shrinks back towards a nearer edge, as a share of the gap a second. */
	private static final double REACH_EASE = 1.5;
	/** A ground spot counts as on screen this many pixels past the canvas, so rain never stops short of its edge. */
	private static final int SIGHT_MARGIN = 40;
	/** Fully solid, as an alpha from 0 to 255. */
	private static final int OPAQUE_ALPHA = 255;
	/** Bit offsets of red and green in 0xRRGGBB. */
	private static final int RED_SHIFT = 16;
	private static final int GREEN_SHIFT = 8;
	/** Keeps one 8-bit colour channel. */
	private static final int CHANNEL_MASK = 0xFF;

	// Colours that change with age, from MEDIUM quality up.
	/** An ember cools to this deep red as it dies. */
	static final int EMBER_COOLED = 0xB0301A;
	/** Smoke thins to this pale grey as it spreads. */
	static final int SMOKE_THINNED = 0xC9C6C0;

	/** A glint's halo radius, as times its arm, and how bright it is, from MEDIUM quality up. */
	private static final double GLINT_HALO = 1.6;
	private static final double GLINT_HALO_ALPHA = 0.35;

	// Details, for HIGH quality.
	/** A shadow's colour, how dark it is right on the ground, and the height where it's gone, in local units. */
	private static final int SHADOW_COLOUR = 0x000000;
	private static final double SHADOW_ALPHA = 0.45;
	private static final double SHADOW_HEIGHT = 400;
	/** A shadow's half-width as times the particle's size, and its height as a part of its width. */
	private static final double SHADOW_WIDTH = 1.6;
	private static final double SHADOW_FLAT = 0.4;
	/** A spark's trail length, as seconds of its own travel, its line width in pixels, and how solid it is. */
	private static final double TRAIL_SECONDS = 0.15;
	private static final float TRAIL_LINE = 1.2f;
	private static final double TRAIL_ALPHA = 0.7;
	/** A trail shorter than this, in pixels, isn't drawn. */
	private static final double TRAIL_MIN_PIXELS = 1;
	/** How far along each axis a star glint's diagonal arm reaches, as a part of a straight arm (about 0.7 as long). */
	private static final double GLINT_DIAGONAL = 0.5;

	// Fading.
	/** Every particle fades in over this part of its life. */
	private static final double FADE_IN = 0.08;
	/** Every particle starts fading out at this part of its life. */
	private static final double FADE_OUT_FROM = 0.6;

	// Footprints.
	/** A footprint's oval length and width, in local units. */
	private static final double FOOT_LENGTH = 13;
	private static final double FOOT_WIDTH = 6;
	/** Points used to draw a footprint's oval. */
	private static final int FOOT_POINTS = 10;
	/** A footprint stays at full strength for this part of its life, then fades. */
	private static final double PRINT_HOLD = 0.3;

	// Ripples.
	/** A ripple ring's radius as it starts and as it ends, in local units. */
	private static final double RIPPLE_START = 8;
	private static final double RIPPLE_END = 70;
	/** Points used to draw a ripple ring, enough to look round at full size. */
	private static final int RIPPLE_POINTS = 32;
	/** A ripple ring's line width, in pixels. */
	private static final float RIPPLE_LINE = 1.5f;
	/** The inner ring is this size of the outer one, and this bright. */
	private static final double INNER_RING = 0.55;
	private static final double INNER_ALPHA = 0.5;

	// Particle looks.
	/** A puff starts at this fraction of its radius and grows by this further fraction over its life. */
	private static final double DUST_START = 0.6;
	private static final double DUST_GROW = 0.8;
	/** How solid dust and powder are at their strongest. */
	private static final double DUST_ALPHA = 0.4;
	private static final double POWDER_ALPHA = 0.65;
	/** The smallest a soft puff is drawn, in pixels. */
	private static final double MIN_PUFF_PIXELS = 2;
	/** A grass fleck's length and line width, in pixels. */
	private static final double FLECK_LENGTH = 4;
	private static final float FLECK_LINE = 1.6f;
	/** How far a flake sways either way, in pixels. */
	private static final double FLAKE_SWAY_PIXELS = 3;
	/** How fast a flake sways, in radians per second. */
	private static final double FLAKE_SWAY_SPEED = 2;
	/** A flake's soft edge, as times its size, how solid that edge is, and its solid centre, as a part of its size. */
	private static final double FLAKE_SOFT = 2.2;
	private static final double FLAKE_SOFT_ALPHA = 0.6;
	private static final double FLAKE_CORE = 0.6;
	/** A wisp's streak length, as seconds of its own travel. */
	private static final double WISP_TAIL_SECONDS = 0.3;
	/** A wisp's line width in pixels, and how solid it is at its strongest. */
	private static final float WISP_LINE = 1.6f;
	private static final double WISP_ALPHA = 0.55;
	/** A mote's halo and core radius, in pixels. */
	private static final double MOTE_GLOW_RADIUS = 4;
	private static final double MOTE_CORE_RADIUS = 1.2;
	/** An ember's glow radius, as times its size, and how bright the glow is at most. */
	private static final double EMBER_GLOW = 3;
	private static final double EMBER_GLOW_ALPHA = 0.6;
	/** How fast an ember flickers, in radians per second, and how much of its brightness the flicker takes. */
	private static final double EMBER_FLICKER_SPEED = 20;
	private static final double EMBER_FLICKER = 0.4;
	/** A glint's smallest arm and its line width, in pixels. */
	private static final double GLINT_MIN_ARM = 1;
	private static final float GLINT_LINE = 1.2f;
	/** How far a leaf sways either way, in pixels, and how fast, in radians per second. */
	private static final double LEAF_SWAY_PIXELS = 4;
	private static final double LEAF_SWAY_SPEED = 2.2;
	/** How fast a leaf spins and flips over as it falls, in radians per second. */
	private static final double LEAF_SPIN = 1.8;
	private static final double LEAF_FLIP = 4;
	/** A leaf's thinnest, edge on, in pixels, and how long it takes to fade in as it leaves the tree, in seconds. */
	private static final double LEAF_MIN_WIDTH = 0.6;
	private static final double LEAF_FADE_IN_SECONDS = 0.5;
	/** How narrow willow and yew leaves are, as a part of an everyday leaf's width. */
	private static final double WILLOW_NARROW = 0.55;
	private static final double YEW_NARROW = 0.35;
	/** A leaf vein's colour, mixed into the leaf's own. */
	private static final int LEAF_VEIN_COLOUR = 0x000000;
	/** How much paler a leaf's underside is, and how much darker its middle vein, as a mix from 0 to 1. */
	private static final double LEAF_UNDERSIDE = 0.25;
	private static final double LEAF_VEIN_DARK = 0.35;
	/** A leaf vein's thickness and how far its stalk reaches past the base, as parts of its half-length. */
	private static final float LEAF_VEIN_LINE = 0.16f;
	private static final double LEAF_STALK = 1.3;
	/** Where a leaf's vein stops short of its tip, as a part of its half-length. */
	private static final double LEAF_VEIN_END = 0.75;
	/** An everyday leaf: 2 long (base at x = -1, tip at x = 1) and about 1 wide. */
	private static final Path2D BROAD_LEAF = broadLeaf();
	/** A maple leaf: from its base at x = -0.7 to its tip at x = 1, and about 1.6 wide across its side lobes. */
	private static final Path2D MAPLE_SHAPE = mapleLeaf();
	/** A smoke puff starts at this fraction of its radius and grows by this further fraction, and how solid it is. */
	private static final double SMOKE_START = 0.4;
	private static final double SMOKE_GROW = 1.2;
	private static final double SMOKE_ALPHA = 0.42;
	/** How far smoke curls either way by the end of its life, in pixels, and how fast, in radians per second. */
	private static final double SMOKE_CURL_PIXELS = 8;
	private static final double SMOKE_CURL_SPEED = 1.3;
	/** A mist puff starts at this fraction of its radius and grows by this further fraction, and how solid it is. */
	private static final double MIST_START = 0.7;
	private static final double MIST_GROW = 0.6;
	private static final double MIST_ALPHA = 0.26;
	/** A breath puff starts at this fraction of its radius and grows by this further fraction, and how solid it is. */
	private static final double BREATH_START = 0.4;
	private static final double BREATH_GROW = 1.2;
	private static final double BREATH_ALPHA = 0.6;
	/** How fast a butterfly flaps, in radians per second, and its wings' narrowest, as a part of their width. */
	private static final double FLAP_SPEED = 18;
	private static final double FLAP_LOW = 0.2;
	/** A butterfly wing's height, as a part of its length. */
	private static final double WING_HEIGHT = 0.8;
	/** Where the fore wings start above the body and how tall they are, as parts of the wing height. */
	private static final double FORE_WING_TOP = 0.75;
	private static final double FORE_WING_TALL = 0.85;
	/** The hind wings' size, as a part of the fore wings', where they start, and how much darker they are. */
	private static final double HIND_WING_SIZE = 0.7;
	private static final double HIND_WING_TOP = 0.05;
	private static final double HIND_WING_DARK = 0.3;
	/** A butterfly's body length, as a part of the wing height. */
	private static final double BODY_LENGTH = 0.9;
	/** How far a butterfly bobs up and down, in pixels, and how fast, in radians per second. */
	private static final double BOB_PIXELS = 3;
	private static final double BOB_SPEED = 3;
	/** A butterfly's body radius, in pixels, and colour. */
	private static final double BODY_RADIUS = 0.9;
	private static final int BODY_COLOUR = 0x2B2522;
	/** How fast a firefly blinks, in radians per second, its glow radius as times its size, and the glow's strength. */
	private static final double BLINK_SPEED = 2.4;
	private static final double FIREFLY_GLOW = 4;
	private static final double FIREFLY_GLOW_ALPHA = 0.6;
	/** At HIGH quality, a firefly's glow on the ground below it, as times its size, and how bright it is. */
	private static final double FIREFLY_POOL = 7;
	private static final double FIREFLY_POOL_ALPHA = 0.45;
	/** Your orientation's unit: 2048 make a full turn, so one is this many radians. */
	private static final double ORIENTATION_UNIT = Math.PI / 1024;

	// Cave life.
	/** A falling drip's streak length, in pixels (its width is the drip's size), and a ripple ring's line width. */
	private static final double DRIP_STREAK_PIXELS = 6;
	private static final float DRIP_LINE = 1.2f;
	/** A splash ring: its radius at landing and how much it grows, in pixels, and its strength at landing. */
	private static final double SPLASH_RING_START = 1.5;
	private static final double SPLASH_RING_GROW = 7;
	private static final double SPLASH_RING_ALPHA = 0.7;
	/** How much bigger a fish's splash ring is than a drip's. */
	private static final double FISH_SPLASH_SIZE = 1.6;
	/**
	 * Spray from a fish's splash: how many drops, how long they fly (seconds), how far out and how high they go
	 * (pixels), their radius (pixels) and their strength.
	 */
	private static final int SPRAY_DROPS = 7;
	private static final double SPRAY_SECONDS = 0.35;
	private static final double SPRAY_REACH = 9;
	private static final double SPRAY_LIFT = 7;
	private static final double SPRAY_DROP_SIZE = 0.9;
	private static final double SPRAY_ALPHA = 0.85;
	/** A spray drop shrinks to this part of its size by the end of its flight. */
	private static final double SPRAY_SHRINK = 0.5;
	/** A rise: its second ring starts this far through its life, and the dimple in the middle lasts this long. */
	private static final double RISE_SECOND_RING = 0.3;
	private static final double RISE_DIMPLE_LIFE = 0.2;
	/** The dimple: its radius (times the rise's size, in pixels), colour and strength. */
	private static final double RISE_DIMPLE_SIZE = 1.2;
	private static final int RISE_DIMPLE_COLOUR = 0x0A1418;
	private static final double RISE_DIMPLE_ALPHA = 0.5;
	/** A fish under the water: how much darker than its back it looks, and how strong. */
	private static final double SWIMMER_DARK = 0.45;
	private static final double SWIMMER_ALPHA = 0.7;
	/** A glowfish's spots still glow faintly through the water: this strong. */
	private static final double SWIMMER_GLOW_ALPHA = 0.5;
	/** How far a fish's tail swings either way (radians), and how fast for a swimmer and a leaper (radians/s). */
	private static final double TAIL_WAG = 0.3;
	private static final double SWIM_TAIL_SPEED = 6;
	private static final double LEAP_TAIL_SPEED = 18;
	// Fish drawing. Point tables hold along, across pairs: along is times its half length (nose at 1), across is
	// times its half height (back at minus 1, belly at 1). Widths are times its size.
	/** The body: a start point, then cubic curves of BODY_CURVE_POINTS points each, round from the nose. */
	private static final double[] FISH_BODY =
	{
		1, 0,
		0.9, -1, 0.2, -1.1, -0.2, -0.9, -0.5, -0.7, -0.7, -0.35, -0.8, -0.25,
		-0.8, -0.08, -0.8, 0.08, -0.8, 0.25, -0.7, 0.35, -0.5, 0.75, -0.2, 0.95,
		0.2, 1.1, 0.9, 1, 1, 0
	};
	/** How many points each of the body's cubic curves takes. */
	private static final int BODY_CURVE_POINTS = 3;
	/** The forked tail, the fin along the back and the small fin under the belly, as outlines. */
	private static final double[] FISH_TAIL =
	{
		-0.72, 0, -1.5, -1.35, -1.25, 0, -1.5, 1.35
	};
	private static final double[] FISH_BACK_FIN =
	{
		0.2, -0.95, -0.2, -1.85, -0.5, -0.75
	};
	private static final double[] FISH_BELLY_FIN =
	{
		-0.25, 0.9, -0.5, 1.45, -0.6, 0.7
	};
	/** Fin rays, RAY_POINTS points each (from, to): the tail's six, which swing with it, then the back fin's three. */
	private static final double[] FISH_RAYS =
	{
		-0.72, 0, -1.5, -1.35,
		-0.72, 0, -1.42, -0.75,
		-0.72, 0, -1.3, -0.2,
		-0.72, 0, -1.3, 0.2,
		-0.72, 0, -1.42, 0.75,
		-0.72, 0, -1.5, 1.35,
		0.1, -0.95, -0.15, -1.7,
		-0.1, -0.9, -0.28, -1.5,
		-0.3, -0.82, -0.42, -1.15
	};
	/** How many points each ray takes, and how many of the first rays are the tail's. */
	private static final int RAY_POINTS = 2;
	private static final int FISH_TAIL_RAYS = 6;
	/** How dark the rays are against the fin, how strong, and how wide. */
	private static final double FISH_RAY_DARK = 0.35;
	private static final double FISH_RAY_ALPHA = 0.5;
	private static final double FISH_RAY_WIDTH = 0.04;
	/** Fins are this see-through. */
	private static final double FISH_FIN_ALPHA = 0.85;
	/** Scales: rows from the back down to the belly, from the tail to just behind the head, this far apart. */
	private static final double FISH_SCALE_FROM = -0.7;
	private static final double FISH_SCALE_TO = 0.45;
	private static final double FISH_SCALE_STEP = 0.16;
	private static final double FISH_SCALE_TOP = -0.8;
	private static final double FISH_SCALE_BOTTOM = 0.8;
	private static final double FISH_SCALE_ROW = 0.3;
	/**
	 * Each scale is a half circle this big (times the half length), this dark against the back, this strong, and
	 * its line this thin (times its size).
	 */
	private static final double FISH_SCALE_SIZE = 0.1;
	private static final double FISH_SCALE_DARK = 0.3;
	private static final double FISH_SCALE_ALPHA = 0.22;
	private static final double FISH_SCALE_WIDTH = 0.035;
	/** A scale's arc: it starts at the top and sweeps half a turn round the tail side, in degrees. */
	private static final double SCALE_ARC_START = 90;
	private static final double SCALE_ARC_SWEEP = 180;
	/** The sheen band along the side: where it starts, peaks and ends (across), and its strength at the peak. */
	private static final double FISH_BAND_TOP = -0.35;
	private static final double FISH_BAND_BOTTOM = 0.45;
	private static final float BAND_PEAK = 0.5f;
	private static final double FISH_BAND_ALPHA = 0.4;
	/** Spots for spotted and glowing fish, SPOT_VALUES numbers each: along, across, radius (times its half length). */
	private static final double[] FISH_SPOTS =
	{
		0.3, -0.55, 0.06, 0.05, -0.7, 0.07, -0.2, -0.6, 0.06, -0.45, -0.45, 0.05, 0.15, -0.3, 0.05,
		-0.35, -0.2, 0.05, 0.45, -0.25, 0.05
	};
	/** How many numbers each spot takes. */
	private static final int SPOT_VALUES = 3;
	/** A catfish's mottled blotches: the spots, this many times bigger, this strong. */
	private static final double FISH_BLOTCH_SIZE = 2;
	private static final double FISH_BLOTCH_ALPHA = 0.35;
	/** A carp's scales are this many times bigger, and this strong in its marking colour. */
	private static final double FISH_BIG_SCALE = 1.6;
	private static final double FISH_BIG_SCALE_ALPHA = 0.35;
	/** A catfish's whiskers, WHISKER_POINTS points each (from, bend, to), and their width. */
	private static final double[] FISH_WHISKERS =
	{
		0.95, 0, 1.05, 0.7, 0.55, 1.1,
		0.95, 0.05, 1.15, 0.45, 0.85, 1.35,
		0.85, 0.2, 0.9, 0.7, 0.75, 0.95,
		0.8, 0.25, 0.75, 0.7, 0.6, 0.85
	};
	private static final int WHISKER_POINTS = 3;
	private static final double FISH_WHISKER_WIDTH = 0.04;
	/** A glowing spot's halo is this many times its radius: big enough to show as a soft glow, not one pixel. */
	private static final double FISH_GLOW_SIZE = 8;
	/**
	 * Bars on barred fish: where each sits along, how wide (along), where it ends (this part of the half height
	 * below the middle; each runs down from the back), and how strong.
	 */
	private static final double[] FISH_BARS =
	{
		0.3, 0.05, -0.2, -0.45
	};
	private static final double FISH_BAR_WIDTH = 0.12;
	private static final double FISH_BAR_BOTTOM = 0.2;
	private static final double FISH_BAR_ALPHA = 0.45;
	/** The lateral line down its side, and its strength. */
	private static final double[] FISH_LATERAL =
	{
		0.45, -0.05, -0.75, 0
	};
	private static final double FISH_LATERAL_ALPHA = 0.35;
	/** The gill line (start, bend, end), the shine along the back (start, end) and the mouth (start, end). */
	private static final double[] FISH_GILL =
	{
		0.48, -0.6, 0.36, 0, 0.48, 0.6
	};
	private static final double[] FISH_SHINE =
	{
		0.45, -0.4, -0.45, -0.35
	};
	private static final double[] FISH_MOUTH =
	{
		1, 0.08, 0.86, 0.16
	};
	/** The highlight on its head: where, half its length and height (along and across), and its strength. */
	private static final double[] FISH_HEAD_SHINE =
	{
		0.62, -0.5, 0.12, 0.18
	};
	private static final double FISH_HEAD_SHINE_ALPHA = 0.3;
	/** The eye: where it sits and its radius (times the half height), its colour, and a blind fish's milky eye. */
	private static final double[] FISH_EYE =
	{
		0.68, -0.2, 0.24
	};
	private static final int FISH_EYE_COLOUR = 0x101418;
	private static final int FISH_BLIND_EYE_COLOUR = 0xE8D8D8;
	/** How dark its outline is against its back, how strong and how wide; and how strong its back's shine is. */
	private static final double FISH_OUTLINE_DARK = 0.4;
	private static final double FISH_OUTLINE_ALPHA = 0.6;
	private static final double FISH_LINE_WIDTH = 0.05;
	private static final double FISH_SHINE_ALPHA = 0.55;
	/**
	 * Droplets trailing off a fish: how many, the first one's spot (along, across), the step between them, the
	 * first one's radius as times its size (each next one DROPLET_SHRINK smaller) and their strength.
	 */
	private static final int FISH_DROPLETS = 3;
	private static final double[] FISH_DROPLET_START =
	{
		-1.6, 0.4
	};
	private static final double[] FISH_DROPLET_STEP =
	{
		-0.5, 0.5
	};
	private static final double FISH_DROPLET_SIZE = 0.14;
	private static final double DROPLET_SHRINK = 0.25;
	private static final double FISH_DROPLET_ALPHA = 0.8;
	/** How far a fish tilts nose up as it leaves the water and nose down as it dives back, in radians. */
	private static final double FISH_TILT = 0.7;
	/** How fast a bat flaps, in radians per second. */
	private static final double BAT_FLAP_SPEED = 22;
	/** How far a bat's wingtips rise and fall, as times its size. */
	private static final double BAT_WING_LIFT = 0.6;
	/** Where a bat's wing scallops in at the back, as parts of its half span and its size. */
	private static final double BAT_SCALLOP_SPAN = 0.5;
	private static final double BAT_SCALLOP_DEPTH = 0.35;
	/** A bat's pale rim, so it shows against dark rock: its colour, strength and line width. */
	private static final int BAT_RIM_COLOUR = 0xA89AA0;
	private static final double BAT_RIM_ALPHA = 0.45;
	private static final float BAT_RIM_LINE = 0.8f;
	/** A bat's body: half its width and half its length, as times its size. */
	private static final double BAT_BODY_WIDTH = 0.28;
	private static final double BAT_BODY_LENGTH = 0.45;
	/** A spore's glow radius as times its size, and the glow's strength. */
	private static final double SPORE_GLOW = 3.5;
	private static final double SPORE_GLOW_ALPHA = 0.55;

	// Will-o'-wisps at dead trees.
	/** A wisp's glow radius as times its size, and the glow's strength. */
	private static final double GHOSTLIGHT_GLOW = 5;
	private static final double GHOSTLIGHT_GLOW_ALPHA = 0.5;
	/** How much a wisp's light dips as it pulses, from 0 to 1, and how fast, in radians per second. */
	private static final double GHOSTLIGHT_PULSE = 0.35;
	private static final double GHOSTLIGHT_PULSE_SPEED = 3.1;
	/** How far a wisp bobs up and down, in pixels, and how fast, in radians per second. */
	private static final double GHOSTLIGHT_BOB_PIXELS = 4;
	private static final double GHOSTLIGHT_BOB_SPEED = 1.7;
	/** A wisp's flame tip: how far above the core it sits and its radius, as times its size, and its strength. */
	private static final double GHOSTLIGHT_TIP_RISE = 1.4;
	private static final double GHOSTLIGHT_TIP_SIZE = 0.6;
	private static final double GHOSTLIGHT_TIP_ALPHA = 0.55;
	/** How much white is mixed into a wisp's core, so its middle burns brightest. */
	private static final double GHOSTLIGHT_CORE_WHITE = 0.5;

	/** The camera's angle unit in radians: unlike your orientation, 16384 of them make a full turn. */
	private static final double CAMERA_UNIT = Perspective.UNIT14;

	// Lens: things tuned in pixels follow the zoom and how near they are.
	/** How far to the side, in local units, a second point is projected to measure the zoom (one tile). */
	private static final double LENS_STEP = Ground.TILE_SIZE;
	/** Pixels per local unit at which a size tuned in pixels is drawn as tuned: a tile about 45 pixels wide. */
	static final double LENS_REFERENCE = 0.35;
	/** The smallest and largest Lens scale, so far specks never vanish and near ones never balloon. */
	static final double LENS_MIN = 0.6;
	static final double LENS_MAX = 1.8;

	// Edge fade: weather spread around you fades out near the edge of the Particle range.
	/** Weather fades out from this part of the range's reach to its edge; kept near the rim so it stays full. */
	static final double EDGE_FADE_FROM = 0.8;
	/** How tall you are when the game doesn't say, in local units. */
	private static final int DEFAULT_HEIGHT = 200;

	// Weather: rain.
	/** A raindrop's streak runs back along its path this many seconds, at this width and strength. */
	private static final double RAIN_STREAK_SECONDS = 0.045;
	private static final float RAIN_LINE = 1.2f;
	private static final double RAIN_ALPHA = 0.5;
	/** How strong the two halves of a raindrop's streak are, and how long a drop's cover is trusted, in seconds. */
	private static final double RAIN_TAIL_SHARE = 0.32;
	private static final double RAIN_HEAD_SHARE = 0.8;
	private static final double COVER_SECONDS = 0.05;
	/** A streak shorter than this many pixels is too short to shade along. */
	private static final double RAIN_MIN_PIXELS = 0.5;
	/** A raindrop's splash ring is this part of a drip's. */
	private static final double RAIN_RING_SIZE = 0.45;
	/** Splash crowns, from Medium quality up: this many droplets hop this many pixels out and up, this big. */
	private static final int CROWN_DROPS = 3;
	private static final double CROWN_REACH = 5;
	private static final double CROWN_HOP = 4;
	private static final double CROWN_DOT = 0.9;
	/** Rain on water rings this many times wider than a splash, with a fainter second ring starting this far in. */
	private static final double POOL_RING_GROW = 1.8;
	private static final double POOL_RING_LAG = 0.35;
	private static final double POOL_INNER_ALPHA = 0.6;

	// Weather: puddles.
	/** A puddle's dark water, and the sky's pale sheen on it, this share of its size and nudged this far back. */
	private static final int PUDDLE_COLOUR = 0x2B353E;
	private static final double PUDDLE_ALPHA = 0.3;
	private static final int SHEEN_COLOUR = 0xA9B8C6;
	private static final double SHEEN_ALPHA = 0.16;
	private static final double SHEEN_SIZE = 0.6;
	private static final double SHEEN_SHIFT = 0.2;
	/** Points around a puddle's oval. */
	private static final int PUDDLE_POINTS = 16;

	private final Client client;
	private final ImmersiveWorldConfig config;
	private final Footsteps footsteps;
	private final Ambience ambience;
	private final Scenery scenery;
	private final Caves caves;
	private final Weather weather;
	private final SnowPiles snowPiles;
	/** Says when you're somewhere PvP is possible, where the sky tint is capped. */
	private final PvpGuard pvpGuard;
	private final Particles particles = new Particles(PARTICLE_SEED);
	private final Marks marks = new Marks();
	private final Ambience.Switches ambienceSwitches = new Ambience.Switches();
	private final Scenery.Switches scenerySwitches = new Scenery.Switches();

	// The frame clock, and the view and plane used for projecting this frame.
	private long lastNanos;
	private WorldView view;
	private int plane;
	/** Hides effects behind walls and objects. */
	private final Occlusion occlusion;
	/** Everything the HD look shows; empty while it's off. */
	private final HdWorld hdWorld;
	/** Which look the last frame drew. */
	private boolean hdShown = true;
	/** Paints soft puffs and lights from baked pictures. */
	private final Glow glow = new Glow();
	/** This frame's Particle quality. */
	private ImmersiveWorldConfig.Quality quality = ImmersiveWorldConfig.Quality.HIGH;
	/** The camera's turn this frame: a step along (yawCos, yawSin) moves a point across the screen only. */
	private double yawCos = 1;
	private double yawSin;
	/** The canvas this frame, widened by SIGHT_MARGIN, for onScreen(). */
	private final Rectangle sightBox = new Rectangle();
	/** The rain's reach, in local units: it grows at once and shrinks gently, so it doesn't flicker as you turn. */
	private double rainReach;
	/** Where you stand this frame, in local units, for fading weather at the edge of the range. */
	private double hereX;
	private double hereY;
	/** g's transform as a particle starts drawing, so ground patches are drawn in screen space. */
	private AffineTransform screen = new AffineTransform();

	/**
	 * WHAT: Makes the overlay.
	 * FUNCTION: Stores what it needs and draws above the scene, under the game's interface.
	 * WHY: Injected by RuneLite.
	 * PRE: None of the arguments are null.
	 * POST: Ready to draw; no particles yet.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	@Inject
	WorldOverlay(Client client, ImmersiveWorldConfig config, Footsteps footsteps, Ambience ambience,
		Scenery scenery, Caves caves, Weather weather, SnowPiles snowPiles, PvpGuard pvpGuard)
	{
		this.client = client;
		this.config = config;
		this.footsteps = footsteps;
		this.ambience = ambience;
		this.scenery = scenery;
		this.caves = caves;
		this.weather = weather;
		this.snowPiles = snowPiles;
		this.pvpGuard = pvpGuard;
		this.occlusion = new Occlusion(client);
		this.hdWorld = new HdWorld(new GameEye(client, occlusion), this::paintFish);
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	/**
	 * WHAT: Removes every particle and mark, in both looks.
	 * FUNCTION: Clears the lists, the HD world, what can hide them, the frame clock and the rain's reach.
	 * WHY: For logging out, hopping or a new area, where old positions mean nothing.
	 * PRE: Client thread.
	 * POST: Nothing is drawn until new effects start.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void clear()
	{
		particles.clear();
		marks.clear();
		hdWorld.clear();
		occlusion.clear();
		lastNanos = 0;
		rainReach = 0;
	}

	/**
	 * WHAT: Draws one frame.
	 * FUNCTION:
	 * 1. Works out dt from the last frame. When the HD look was just switched, everything is cleared first.
	 * 2. Plays footsteps, then spawns ambience, breath, caves, weather and scenery around you (around your boat when
	 *    sailing). In the HD look HdWorld does the spawning, from the same surveys and switches.
	 * 3. Moves particles and the HD world, and ages marks.
	 * 4. Gathers the walls, objects, roofs, raised ground and boats nearby (Occlusion), out to the scenery's reach
	 *    (or the rain's while it rains, at most Occlusion.MAX_OCCLUDER_RADIUS),
	 *    then draws the sky tint and puddles (drawVeil(), drawPuddles()), marks, then particles, each through
	 *    guardedDraw(), and last the HD world; anything behind them is skipped. With Show occluders on, outlines what
	 *    was gathered on top.
	 * The Particle quality sets the particle limit and how much is drawn.
	 * WHY: RuneLite calls this every frame. Moving things by real time keeps motion smooth at any frame rate.
	 * PRE: Client thread. g is the game's graphics.
	 * POST: Effects have moved and been drawn.
	 * RETURN: null, because this overlay doesn't take up a box of its own
	 * THROWS: Nothing; anything unexpected is caught and logged by guardedDraw().
	 */
	@Override
	public Dimension render(Graphics2D g)
	{
		long nanos = System.nanoTime();
		double dt = lastNanos == 0 ? 0 : (nanos - lastNanos) / NANOS_PER_SECOND;
		lastNanos = nanos;
		view = client.getTopLevelWorldView();
		Player player = client.getLocalPlayer();
		if (view == null || player == null)
		{
			return null;
		}
		plane = view.getPlane();
		quality = config.particleQuality();
		particles.setLimit(quality.limit);
		double amount = config.effectSize() / FULL_PERCENT;
		boolean hd = config.hdLook();
		if (hd != hdShown)
		{
			// The two looks never mix, and the other look's survey may lack what this one needs.
			hdShown = hd;
			clear();
			scenery.clear();
		}
		HdWorld fancy = hd ? hdWorld : null;
		guardedDraw(g, () ->
		{
			hdWorld.begin(quality, ambience);
			footsteps.frame(particles, marks, fancy, dt, amount);
		});
		// spotOnTop() catches its own errors, so this can't escape render().
		LocalPoint here = ImmersiveWorldPlugin.spotOnTop(player, view);
		if (here == null)
		{
			occlusion.clear();
			return null;
		}
		guardedDraw(g, () ->
		{
			ambienceSwitches.snow = config.snowfall();
			ambienceSwitches.wisps = config.sandWisps();
			ambienceSwitches.pollen = config.pollen();
			ambienceSwitches.embers = config.embers();
			ambienceSwitches.glints = config.waterGlints();
			ambienceSwitches.ash = config.fallingAsh();
			ambienceSwitches.butterflies = config.butterflies();
			ambienceSwitches.swampLife = config.swampLife();
			ambienceSwitches.dust = config.indoorDust();
			ambienceSwitches.breath = config.coldBreath();
			if (hd)
			{
				hdWorld.air(ambience, ambienceSwitches, here.getX(), here.getY(), dt, amount);
				hdWorld.breath(ambience, ambienceSwitches, here.getX(), here.getY(), heightOf(player),
					facingOf(player), dt, amount);
				hdWorld.caves(caves, config.caveLife(), ambience, here.getX(), here.getY(), dt, amount);
				caves.swimmers(particles, config.caveLife(), ambience, here.getX(), here.getY(), dt, amount);
				return;
			}
			ambience.spawn(particles, ambienceSwitches, here.getX(), here.getY(), dt, amount);
			ambience.breath(particles, ambienceSwitches, here.getX(), here.getY(), heightOf(player), facingOf(player),
				dt, amount);
			caves.spawn(particles, config.caveLife(), ambience, here.getX(), here.getY(), dt, amount);
		});
		guardedDraw(g, () ->
		{
			sightBox.setBounds(-SIGHT_MARGIN, -SIGHT_MARGIN, client.getCanvasWidth() + 2 * SIGHT_MARGIN,
				client.getCanvasHeight() + 2 * SIGHT_MARGIN);
			weather.setDensity(Math.max(ImmersiveWorldConfig.MIN_WEATHER,
				Math.min(ImmersiveWorldConfig.MAX_WEATHER, config.weatherDensity())) / FULL_PERCENT);
			snowPiles.tread(here.getX(), here.getY());
			if (weather.isRaining())
			{
				double edge = viewReach(here.getX(), here.getY());
				rainReach = edge >= rainReach ? edge : rainReach + (edge - rainReach) * Math.min(1, dt * REACH_EASE);
				weather.setReach(rainReach);
			}
			weather.frame(particles, fancy, ambience, this::rainShows, here.getX(), here.getY(), dt, amount);
			if (hd)
			{
				hdWorld.rainMist(weather, ambience, here.getX(), here.getY(), dt, amount);
			}
		});
		guardedDraw(g, () ->
		{
			scenerySwitches.leaves = config.fallingLeaves();
			scenerySwitches.deadTrees = config.deadTrees();
			scenerySwitches.smoke = config.fireSmoke();
			scenerySwitches.mist = config.fountainMist();
			scenerySwitches.spores = config.caveLife() && caves.isUnderground();
			scenerySwitches.torchDust = scenerySwitches.spores;
			scenerySwitches.wet = weather.wetness();
			if (hd)
			{
				hdWorld.scenery(scenery, scenerySwitches, dt, amount);
				return;
			}
			scenery.spawn(particles, scenerySwitches, dt, amount);
		});
		guardedDraw(g, () -> particles.update(dt));
		guardedDraw(g, () -> marks.update(dt));
		guardedDraw(g, () -> hdWorld.update(dt));
		boolean outlines = config.showOccluders();
		boolean empty = particles.getLive().isEmpty() && marks.getLive().isEmpty() && hdWorld.isEmpty();
		if (!outlines && empty && !weather.showing())
		{
			occlusion.clear();
			return null;
		}
		int reach = weather.isRaining()
			? Math.max(scenery.radius(), (int) Math.ceil(weather.reach(ambience) / Ground.TILE_SIZE))
			: Math.max(scenery.radius(), weather.showing() ? Weather.PUDDLE_TILES + 1 : 0);
		guardedDraw(g, () -> occlusion.collect(view, plane, here.getSceneX(), here.getSceneY(), reach,
			scenery.radius()));
		double yaw = cameraAngle(client.getCameraYaw());
		yawCos = Math.cos(yaw);
		yawSin = Math.sin(yaw);
		hereX = here.getX();
		hereY = here.getY();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		guardedDraw(g, () -> drawVeil(g));
		guardedDraw(g, () -> drawPuddles(g));
		for (Marks.Mark mark : marks.getLive())
		{
			guardedDraw(g, () -> drawMark(g, mark));
		}
		for (Particles.Particle p : particles.getLive())
		{
			guardedDraw(g, () -> drawParticle(g, p));
		}
		if (hd)
		{
			guardedDraw(g, () -> hdWorld.draw(g, quality, view, plane, hereX, hereY, work -> guardedDraw(g, work)));
		}
		if (outlines)
		{
			guardedDraw(g, () -> occlusion.paint(g));
		}
		return null;
	}

	/**
	 * WHAT: How far from (x, y) the ground is still on screen, for rain that fills the view.
	 * FUNCTION: Starting at the normal rain reach, looks one VIEW_RING_STEP further out each time along
	 * VIEW_DIRECTIONS directions; while any spot on a ring is on screen, the reach grows to it. Stops at the first
	 * ring with nothing on screen, or at MAX_RAIN_REACH.
	 * WHY: On a big window with a long draw distance, a fixed circle of rain left an edge you could see (World #4).
	 * PRE: Client thread, while rendering, after sightBox is set this frame; (x, y) are local units.
	 * POST: Nothing changes.
	 * RETURN: the reach in local units, at least the normal reach
	 * THROWS: Nothing.
	 */
	private double viewReach(double x, double y)
	{
		double reach = ambience.spawnArea() * Weather.RAIN_REACH;
		for (double ring = reach + VIEW_RING_STEP; ring <= MAX_RAIN_REACH; ring += VIEW_RING_STEP)
		{
			boolean seen = false;
			for (int d = 0; d < VIEW_DIRECTIONS && !seen; d++)
			{
				double angle = Particles.FULL_CIRCLE * d / VIEW_DIRECTIONS;
				seen = onScreen(x + Math.cos(angle) * ring, y + Math.sin(angle) * ring);
			}
			if (!seen)
			{
				break;
			}
			reach = ring;
		}
		return reach;
	}

	/**
	 * WHAT: Whether a ground spot shows on screen.
	 * FUNCTION: onScreen(x, y, 0).
	 * WHY: viewReach() uses it to find the edge of the view, and rainShows() for where a drop lands.
	 * PRE: Client thread, while rendering, after sightBox is set this frame; (x, y) are local units.
	 * POST: Nothing changes.
	 * RETURN: true when it's on screen
	 * THROWS: Nothing.
	 */
	private boolean onScreen(double x, double y)
	{
		return onScreen(x, y, 0);
	}

	/**
	 * WHAT: Whether a spot some height above the ground shows on screen.
	 * FUNCTION: Projects the spot height local units above the ground on this frame's floor and checks it against
	 * sightBox; spots outside the scene never show.
	 * WHY: Shared by onScreen() and rainShows().
	 * PRE: Client thread, while rendering, after sightBox is set this frame; (x, y) and height are local units.
	 * POST: Nothing changes.
	 * RETURN: true when it's on screen
	 * THROWS: Nothing.
	 */
	private boolean onScreen(double x, double y, int height)
	{
		LocalPoint spot = new LocalPoint((int) x, (int) y, view);
		if (!view.contains(spot))
		{
			return false;
		}
		Point at = Perspective.localToCanvas(client, spot, plane, height);
		return at != null && sightBox.contains(at.getX(), at.getY());
	}

	/**
	 * WHAT: Whether any of a raindrop landing at a spot shows on screen.
	 * FUNCTION: True when the spot, or the spot RAIN_HIGH above it, is on screen.
	 * WHY: A drop landing just below the screen still falls through it, so testing only where it lands left the bottom
	 * of the screen thin.
	 * PRE: Client thread, while rendering, after sightBox is set this frame; (x, y) are local units.
	 * POST: Nothing changes.
	 * RETURN: true when some of it shows
	 * THROWS: Nothing.
	 */
	private boolean rainShows(double x, double y)
	{
		return onScreen(x, y) || onScreen(x, y, (int) Weather.RAIN_HIGH);
	}

	/**
	 * WHAT: Runs one piece of work or drawing, and puts the drawing settings back afterwards even if it fails.
	 * FUNCTION: Saves g's transform, composite, paint and stroke, runs the work inside a try, and restores all four
	 * in finally. A RuntimeException is logged at debug level and that one piece is skipped.
	 * WHY: One bad particle shouldn't spoil the frame, and a failure in footsteps or ambience shouldn't stop drawing.
	 * PRE: Client thread, while rendering.
	 * POST: g's settings are as they were before.
	 * RETURN: Nothing.
	 * THROWS: Nothing; RuntimeExceptions are caught.
	 */
	private static void guardedDraw(Graphics2D g, Runnable work)
	{
		AffineTransform transform = g.getTransform();
		Composite composite = g.getComposite();
		Paint paint = g.getPaint();
		Stroke stroke = g.getStroke();
		try
		{
			work.run();
		}
		catch (RuntimeException e)
		{
			LOG.debug("Immersive World skipped one piece of a frame after an error", e);
		}
		finally
		{
			g.setTransform(transform);
			g.setComposite(composite);
			g.setPaint(paint);
			g.setStroke(stroke);
		}
	}

	/**
	 * WHAT: Turns a spot in the world into a spot on the screen.
	 * FUNCTION: Perspective.localToCanvas() with the height above the ground at that spot.
	 * WHY: Everything lives in the world but is painted on the flat screen.
	 * PRE: Client thread, while rendering. (x, y) are local units; z is the height above the ground.
	 * POST: Nothing changes.
	 * RETURN: the screen point, or null when it's off screen or behind the camera
	 * THROWS: Nothing.
	 */
	private Point project(double x, double y, double z)
	{
		return Perspective.localToCanvas(client, new LocalPoint((int) x, (int) y, view), plane, (int) z);
	}

	/**
	 * WHAT: Makes a see-through colour from a hex colour and an alpha.
	 * FUNCTION: Splits 0xRRGGBB into red, green and blue and turns alpha (0 to 1, clamped) into 0 to OPAQUE_ALPHA.
	 * WHY: Every particle and mark carries its own colour and fades.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the colour
	 * THROWS: Nothing.
	 */
	private static Color colour(int rgb, double alpha)
	{
		return new Color((rgb >> RED_SHIFT) & CHANNEL_MASK, (rgb >> GREEN_SHIFT) & CHANNEL_MASK, rgb & CHANNEL_MASK,
			(int) Math.round(OPAQUE_ALPHA * Motion.clamp(alpha)));
	}

	/**
	 * WHAT: A circle around (x, y) with radius r.
	 * FUNCTION: An Ellipse2D whose box runs r either side of the centre.
	 * WHY: Many particles are circles.
	 * PRE: r is 0 or more.
	 * POST: Nothing changes.
	 * RETURN: the circle
	 * THROWS: Nothing.
	 */
	private static Ellipse2D circle(double x, double y, double r)
	{
		return new Ellipse2D.Double(x - r, y - r, r + r, r + r);
	}

	/**
	 * WHAT: A glowing light with a white-hot heart.
	 * FUNCTION: From MEDIUM quality up, Glow draws its light picture; at LOW, a plain soft puff.
	 * WHY: Motes, embers and fireflies should look lit, not painted.
	 * PRE: Client thread, while rendering. r is in pixels; alpha is 0 to 1.
	 * POST: The light is drawn; g's settings are as they were.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void light(Graphics2D g, double x, double y, double r, int rgb, double alpha)
	{
		if (quality.glow)
		{
			glow.light(g, x, y, r, rgb, alpha);
			return;
		}
		glow.soft(g, x, y, r, rgb, alpha);
	}

	/**
	 * WHAT: How much a particle has swelled: 0 at birth, 1 halfway, 0 again at the end.
	 * FUNCTION: The first half of a sine wave over its life.
	 * WHY: Motes, glints, wisps and mist breathe in and out once as they live.
	 * PRE: life is 0..1.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	static double swell(double life)
	{
		return Math.sin(Motion.clamp(life) * Math.PI);
	}

	/**
	 * WHAT: How solid a particle is part way through its life.
	 * FUNCTION: Rises over FADE_IN, holds, then falls from FADE_OUT_FROM to 0 at the end.
	 * WHY: Nothing should pop in or blink out.
	 * PRE: life is 0..1.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	static double fade(double life)
	{
		double in = Math.min(1, life / FADE_IN);
		double out = life > FADE_OUT_FROM ? 1 - (life - FADE_OUT_FROM) / (1 - FADE_OUT_FROM) : 1;
		return Motion.clamp(in * out);
	}

	/**
	 * WHAT: How dark a footprint is part way through its life.
	 * FUNCTION: Full for PRINT_HOLD of its life, then fades smoothly to 0.
	 * WHY: A fresh print is crisp; an old one melts away.
	 * PRE: life is 0..1.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	static double printFade(double life)
	{
		return life <= PRINT_HOLD ? 1 : 1 - Motion.smooth((life - PRINT_HOLD) / (1 - PRINT_HOLD));
	}

	/**
	 * WHAT: An oval or ring laid flat on the ground, as a screen shape.
	 * FUNCTION: Projects points around the centre (a long radius along the heading and a short one across it) and
	 * joins them. A point that doesn't project (off screen) makes the whole shape null.
	 * WHY: Marks lie on the ground, so they must tilt and shrink with the camera like the ground does.
	 * PRE: Client thread, while rendering. Radii are local units; points is 3 or more.
	 * POST: Nothing changes.
	 * RETURN: the shape, or null when it can't be fully seen
	 * THROWS: Nothing.
	 */
	private Path2D groundOval(double x, double y, double along, double across, double heading, int points)
	{
		Path2D path = new Path2D.Double();
		double cos = Math.cos(heading);
		double sin = Math.sin(heading);
		for (int i = 0; i < points; i++)
		{
			double angle = Particles.FULL_CIRCLE * i / points;
			double a = Math.cos(angle) * along;
			double b = Math.sin(angle) * across;
			Point p = project(x + a * cos - b * sin, y + a * sin + b * cos, 0);
			if (p == null)
			{
				return null;
			}
			if (i == 0)
			{
				path.moveTo(p.getX(), p.getY());
			}
			else
			{
				path.lineTo(p.getX(), p.getY());
			}
		}
		path.closePath();
		return path;
	}

	/**
	 * WHAT: Draws one mark on the ground.
	 * FUNCTION:
	 * - FOOTPRINT: a small filled oval along the heading, fading by printFade();
	 * - RIPPLE: an outer and fainter inner ring, growing by easeOut() and fading as they spread.
	 * A mark behind a wall or object isn't drawn.
	 * WHY: Footprints and ripples stay on the ground after the particles are gone.
	 * PRE: Client thread, while rendering, after Occlusion.collect() this frame.
	 * POST: The mark is drawn, unless it's hidden.
	 * RETURN: Nothing.
	 * THROWS: Nothing; guardedDraw() catches anything that goes wrong.
	 */
	private void drawMark(Graphics2D g, Marks.Mark mark)
	{
		Point centre = project(mark.x, mark.y, 0);
		if (centre == null || occlusion.hides(mark.x, mark.y, centre.getX(), centre.getY()))
		{
			return;
		}
		double life = mark.progress();
		if (mark.kind == Marks.Kind.FOOTPRINT)
		{
			Path2D print = groundOval(mark.x, mark.y, FOOT_LENGTH, FOOT_WIDTH, mark.heading, FOOT_POINTS);
			if (print != null)
			{
				g.setColor(colour(mark.rgb, mark.strength * printFade(life)));
				g.fill(print);
			}
			return;
		}
		double radius = RIPPLE_START + (RIPPLE_END - RIPPLE_START) * Motion.easeOut(life);
		double alpha = mark.strength * (1 - life);
		g.setStroke(new BasicStroke(RIPPLE_LINE));
		Path2D outer = groundOval(mark.x, mark.y, radius, radius, 0, RIPPLE_POINTS);
		if (outer != null)
		{
			g.setColor(colour(mark.rgb, alpha));
			g.draw(outer);
		}
		Path2D inner = groundOval(mark.x, mark.y, radius * INNER_RING, radius * INNER_RING, 0, RIPPLE_POINTS);
		if (inner != null)
		{
			g.setColor(colour(mark.rgb, alpha * INNER_ALPHA));
			g.draw(inner);
		}
	}

	/**
	 * WHAT: Whether something stands in front of a particle.
	 * FUNCTION: Asks Occlusion. For a raindrop still falling, the answer is kept for COVER_SECONDS.
	 * WHY: Checking hundreds of drops against every wall each frame was most of the cost of rain, and a drop hardly
	 * moves between two frames.
	 * PRE: Client thread, while rendering, after Occlusion.collect() this frame; at is where p is on screen.
	 * POST: A raindrop remembers the answer.
	 * RETURN: true when it's hidden
	 * THROWS: Nothing.
	 */
	private boolean isCovered(Particles.Particle p, Point at)
	{
		boolean falling = (p.kind == Particles.Kind.RAIN || p.kind == Particles.Kind.POOL_RAIN) && p.z > 0;
		if (falling && p.checkedAt >= 0 && p.age - p.checkedAt < COVER_SECONDS)
		{
			return p.covered;
		}
		p.covered = occlusion.hides(p.x, p.y, p.z, at.getX(), at.getY());
		p.checkedAt = p.age;
		return p.covered;
	}

	/**
	 * WHAT: Draws one particle in the style of its kind.
	 * FUNCTION: Projects it, works out its fade and (from MEDIUM quality up) its colour for its age, draws HIGH
	 * quality's shadow and spark trail, then (kinds sizedInPixels() grown or shrunk by lensScale(), and weather faded
	 * near the range's edge by edgeFade()):
	 * - DUST and POWDER: a soft puff that grows, sized in local units so it shrinks with distance;
	 * - FLECK: a short tumbling blade;
	 * - GRAIN, GRIT and DROPLET: a small dot;
	 * - FLAKE: a soft-edged white flake that sways as it falls;
	 * - WISP: a faint streak along its travel;
	 * - MOTE: a soft breathing light;
	 * - EMBER: a flickering spark with a glow, cooling to deep red;
	 * - GLINT: a four-point twinkle, with a soft halo from MEDIUM quality up and eight points at HIGH;
	 * - SMOKE, MIST and BREATH: soft puffs that grow as they fade (smoke curls side to side and thins to pale grey);
	 * - LEAF: a leaf shaped for its tree that sways, spins and flips as it falls, then lies on the ground;
	 * - BUTTERFLY: fore and hind wings that flap, and a body, bobbing as it flies;
	 * - FIREFLY: a blinking glow, lighting the ground below it at HIGH;
	 * - DRIP: a short falling streak, then a splash ring spreading on the ground;
	 * - BAT: a dark body with pointed wings that flap fast;
	 * - SPORE: a small glowing speck (fungus spores, and dust in torch light);
	 * - FISH: a fish of its species on its leap, tilting nose up then down, with a splash ring and spray where it
	 *   leaves the water and where it lands;
	 * - SWIMMER: a dark fish shape under the water, its tail swinging (a glowfish's spots still glow);
	 * - RISE: two rings spreading where a fish took a fly, with a dimple at first;
	 * - GHOSTLIGHT: a will-o'-wisp, a pulsing pale glow with a flame tip that bobs as it drifts;
	 * - RAIN: a thin streak along its fall, then a splash ring with a crown from MEDIUM quality up;
	 * - POOL_RAIN: a streak, then two rings spreading on the water.
	 * A particle behind a wall or object isn't drawn.
	 * WHY: Each kind has its own look, so snow never looks like dust.
	 * PRE: Client thread, while rendering, after Occlusion.collect() this frame.
	 * POST: The particle is drawn, unless it's hidden; g's transform is left changed (guardedDraw() puts it back).
	 * RETURN: Nothing.
	 * THROWS: Nothing; guardedDraw() catches anything that goes wrong.
	 */
	private void drawParticle(Graphics2D g, Particles.Particle p)
	{
		Point at = project(p.x, p.y, p.z);
		if (at == null || isCovered(p, at))
		{
			return;
		}
		screen = g.getTransform();
		double life = p.progress();
		double edge = edgeFade(p);
		double alpha = (p.kind == Particles.Kind.LEAF ? leafFade(p) : fade(life)) * edge;
		int rgb = quality.glow ? tint(p.kind, p.rgb, life) : p.rgb;
		double x = at.getX();
		double y = at.getY();
		double scale = sizedInPixels(p.kind) ? lensScale(pixelsPerUnit(p.x, p.y, p.z, at)) : 1;
		if (quality.details)
		{
			shadow(g, p, alpha, scale);
			trail(g, p, x, y, rgb, alpha);
		}
		splash(g, p, alpha, scale);
		if (scale != 1)
		{
			g.translate(x, y);
			g.scale(scale, scale);
			x = 0;
			y = 0;
		}
		switch (p.kind)
		{
			case DUST:
			case POWDER:
			{
				double strength = p.kind == Particles.Kind.DUST ? DUST_ALPHA : POWDER_ALPHA;
				puff(g, p, x, y, rgb, DUST_START, DUST_GROW * Motion.easeOut(life), strength * alpha);
				break;
			}
			case SMOKE:
			{
				double curl = SMOKE_CURL_PIXELS * life * Math.sin(p.age * SMOKE_CURL_SPEED + p.phase);
				puff(g, p, x + curl, y, rgb, SMOKE_START, SMOKE_GROW * Motion.easeOut(life), SMOKE_ALPHA * alpha);
				break;
			}
			case MIST:
				puff(g, p, x, y, rgb, MIST_START, MIST_GROW * life, MIST_ALPHA * swell(life));
				break;
			case BREATH:
				puff(g, p, x, y, rgb, BREATH_START, BREATH_GROW * Motion.easeOut(life), BREATH_ALPHA * alpha);
				break;
			case LEAF:
				drawLeaf(g, p, x, y, rgb, alpha);
				break;
			case BUTTERFLY:
				drawButterfly(g, p, x, y, rgb, alpha);
				break;
			case DRIP:
				drawDrip(g, p, x, y, rgb, edge);
				break;
			case BAT:
				drawBat(g, p, x, y, rgb, alpha);
				break;
			case FISH:
				drawFish(g, p, x, y, alpha);
				break;
			case SWIMMER:
				drawSwimmer(g, p, x, y, alpha);
				break;
			case RISE:
				drawRise(g, p, x, y, edge);
				break;
			case GHOSTLIGHT:
				drawGhostlight(g, p, x, y, rgb, swell(life) * edge);
				break;
			case RAIN:
			case POOL_RAIN:
				drawRain(g, p, at, edge);
				break;
			case SPORE:
				light(g, x, y, p.size * SPORE_GLOW, rgb, alpha * SPORE_GLOW_ALPHA);
				g.setColor(colour(rgb, alpha));
				g.fill(circle(x, y, p.size));
				break;
			case FIREFLY:
			{
				double blink = Math.max(0, Math.sin(p.age * BLINK_SPEED + p.phase));
				double glowing = blink * blink * alpha;
				if (quality.details)
				{
					onGround(g, p, p.size * FIREFLY_POOL * scale, rgb, glowing * FIREFLY_POOL_ALPHA);
				}
				light(g, x, y, p.size * FIREFLY_GLOW, rgb, glowing * FIREFLY_GLOW_ALPHA);
				g.setColor(colour(rgb, glowing));
				g.fill(circle(x, y, p.size));
				break;
			}
			case FLECK:
			{
				double angle = p.spin * p.age;
				double dx = Math.cos(angle) * FLECK_LENGTH / 2;
				double dy = Math.sin(angle) * FLECK_LENGTH / 2;
				g.setStroke(new BasicStroke(FLECK_LINE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.setColor(colour(rgb, alpha));
				g.draw(new Line2D.Double(x - dx, y - dy, x + dx, y + dy));
				break;
			}
			case GRAIN:
			case GRIT:
			case DROPLET:
				g.setColor(colour(rgb, alpha));
				g.fill(circle(x, y, p.size));
				break;
			case FLAKE:
			{
				double swayed = x + FLAKE_SWAY_PIXELS * Math.sin(p.age * FLAKE_SWAY_SPEED + p.phase);
				glow.soft(g, swayed, y, p.size * FLAKE_SOFT, rgb, alpha * FLAKE_SOFT_ALPHA);
				g.setColor(colour(rgb, alpha));
				g.fill(circle(swayed, y, p.size * FLAKE_CORE));
				break;
			}
			case WISP:
			{
				Point tail = project(p.x - p.vx * WISP_TAIL_SECONDS, p.y - p.vy * WISP_TAIL_SECONDS, p.z);
				if (tail != null)
				{
					g.setStroke(new BasicStroke(WISP_LINE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
					g.setColor(colour(rgb, WISP_ALPHA * swell(life) * edge));
					g.draw(new Line2D.Double(tail.getX(), tail.getY(), x, y));
				}
				break;
			}
			case MOTE:
			{
				double shine = swell(life);
				light(g, x, y, MOTE_GLOW_RADIUS, rgb, shine * alpha);
				g.setColor(colour(rgb, shine * edge));
				g.fill(circle(x, y, MOTE_CORE_RADIUS));
				break;
			}
			case EMBER:
			{
				double flicker = 1 - EMBER_FLICKER + EMBER_FLICKER * Math.sin(p.age * EMBER_FLICKER_SPEED + p.phase);
				light(g, x, y, p.size * EMBER_GLOW, rgb, flicker * alpha * EMBER_GLOW_ALPHA);
				g.setColor(colour(rgb, flicker * alpha));
				g.fill(circle(x, y, p.size));
				break;
			}
			case GLINT:
				drawGlint(g, p, x, y, rgb, swell(life));
				break;
			default:
				// A kind with no drawing yet: draw nothing rather than guess.
				break;
		}
	}

	/**
	 * WHAT: Draws a will-o'-wisp.
	 * FUNCTION: Bobs it GHOSTLIGHT_BOB_PIXELS up and down and pulses its light by up to GHOSTLIGHT_PULSE, then draws
	 * a wide soft glow, a smaller flame tip just above, and a core paler than its colour.
	 * WHY: A ghost light should breathe and flicker, not sit still like a spore.
	 * PRE: Client thread, while rendering; (x, y) is the wisp's spot on screen; shine is 0 to 1.
	 * POST: The wisp is drawn.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawGhostlight(Graphics2D g, Particles.Particle p, double x, double y, int rgb, double shine)
	{
		double pulse = 1 - GHOSTLIGHT_PULSE + GHOSTLIGHT_PULSE * Math.sin(p.age * GHOSTLIGHT_PULSE_SPEED + p.phase);
		double bright = shine * pulse;
		double bobbed = y + GHOSTLIGHT_BOB_PIXELS * Math.sin(p.age * GHOSTLIGHT_BOB_SPEED + p.phase);
		light(g, x, bobbed, p.size * GHOSTLIGHT_GLOW, rgb, bright * GHOSTLIGHT_GLOW_ALPHA);
		glow.soft(g, x, bobbed - p.size * GHOSTLIGHT_TIP_RISE, p.size * GHOSTLIGHT_TIP_SIZE * GHOSTLIGHT_GLOW, rgb,
			bright * GHOSTLIGHT_TIP_ALPHA);
		g.setColor(colour(Glow.blend(rgb, Glow.WHITE_RGB, GHOSTLIGHT_CORE_WHITE), bright));
		g.fill(circle(x, bobbed, p.size));
	}

	/**
	 * WHAT: Draws a glint: a four-point twinkle that grows and shrinks once.
	 * FUNCTION: Draws a cross whose arms grow with shine. From MEDIUM quality up a soft halo glows behind it, and at
	 * HIGH shorter diagonal arms make it an eight-point star.
	 * WHY: Light catching on water should sparkle, not just blink.
	 * PRE: Client thread, while rendering; (x, y) is the glint's spot on screen; shine is 0 to 1.
	 * POST: The glint is drawn.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawGlint(Graphics2D g, Particles.Particle p, double x, double y, int rgb, double shine)
	{
		double arm = GLINT_MIN_ARM + p.size * shine;
		if (quality.glow)
		{
			glow.light(g, x, y, arm * GLINT_HALO, rgb, shine * GLINT_HALO_ALPHA);
		}
		g.setStroke(new BasicStroke(GLINT_LINE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(colour(rgb, shine));
		g.draw(new Line2D.Double(x - arm, y, x + arm, y));
		g.draw(new Line2D.Double(x, y - arm, x, y + arm));
		if (quality.details)
		{
			double slant = arm * GLINT_DIAGONAL;
			g.draw(new Line2D.Double(x - slant, y - slant, x + slant, y + slant));
			g.draw(new Line2D.Double(x - slant, y + slant, x + slant, y - slant));
		}
	}

	/**
	 * WHAT: Draws a falling leaf, shaped for its tree.
	 * FUNCTION: Works out how long it has been in the air (it stops swaying and spinning once it lands, and lies
	 * flat, top side up), then turns and squashes BROAD_LEAF or MAPLE_SHAPE to match: a flip shows the paler
	 * underside, and willow and yew leaves are narrower. A darker vein and stalk run down its middle.
	 * WHY: A plain oval read as a smudge; a pointed leaf with a vein reads as a leaf even when small.
	 * PRE: Client thread, while rendering; (x, y) is the leaf's spot on screen; alpha is from leafFade().
	 * POST: The leaf is drawn; g's transform, stroke and paint are left changed (guardedDraw() puts them back).
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawLeaf(Graphics2D g, Particles.Particle p, double x, double y, int rgb, double alpha)
	{
		double flying = Math.min(p.age, landingAge(p));
		double turn = p.age < landingAge(p) ? Math.cos(flying * LEAF_FLIP + p.phase) : 1;
		double wide = Math.max(LEAF_MIN_WIDTH / p.size, Math.abs(turn) * narrowness(p.rgb));
		int face = turn < 0 ? Glow.blend(rgb, Glow.WHITE_RGB, LEAF_UNDERSIDE) : rgb;
		g.translate(x + LEAF_SWAY_PIXELS * Math.sin(flying * LEAF_SWAY_SPEED + p.phase), y);
		g.rotate(flying * LEAF_SPIN + p.phase);
		g.scale(p.size, p.size * wide);
		g.setColor(colour(face, alpha));
		g.fill(isMaple(p.rgb) ? MAPLE_SHAPE : BROAD_LEAF);
		g.setStroke(new BasicStroke(LEAF_VEIN_LINE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(colour(Glow.blend(face, LEAF_VEIN_COLOUR, LEAF_VEIN_DARK), alpha));
		g.draw(new Line2D.Double(-LEAF_STALK, 0, LEAF_VEIN_END, 0));
	}

	/**
	 * WHAT: How long after it left the tree a leaf lands.
	 * FUNCTION: Its life less the LEAF_REST_SECONDS it lies on the ground (Scenery gives every leaf just that much
	 * more life than its fall takes).
	 * WHY: Lets drawLeaf() and leafFade() stop the leaf moving and start it fading at the moment it lands.
	 * PRE: p is a LEAF made by Scenery.
	 * POST: Nothing changes.
	 * RETURN: the landing age, in seconds
	 * THROWS: Nothing.
	 */
	private static double landingAge(Particles.Particle p)
	{
		return p.life - Scenery.LEAF_REST_SECONDS;
	}

	/**
	 * WHAT: How see-through a leaf is.
	 * FUNCTION: Fades in over LEAF_FADE_IN_SECONDS as it leaves the tree (or over its whole fall, if that's
	 * shorter), stays solid while it falls, then fades out over the LEAF_REST_SECONDS it lies on the ground.
	 * WHY: The usual fade starts part way through a life, which would fade a leaf while it's still in the air.
	 * PRE: p is a LEAF made by Scenery.
	 * POST: Nothing changes.
	 * RETURN: the alpha, 0 to 1
	 * THROWS: Nothing.
	 */
	static double leafFade(Particles.Particle p)
	{
		double landing = landingAge(p);
		if (p.age < landing)
		{
			return Motion.clamp(p.age / Math.min(LEAF_FADE_IN_SECONDS, landing));
		}
		return 1 - Motion.clamp((p.age - landing) / Scenery.LEAF_REST_SECONDS);
	}

	/**
	 * WHAT: Whether a leaf colour is a maple's.
	 * FUNCTION: Compares it with Scenery's two maple colours.
	 * WHY: Maple leaves get their own lobed shape.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true for MAPLE_LEAF and MAPLE_GOLD
	 * THROWS: Nothing.
	 */
	static boolean isMaple(int rgb)
	{
		return rgb == Scenery.MAPLE_LEAF || rgb == Scenery.MAPLE_GOLD;
	}

	/**
	 * WHAT: How wide a leaf of this colour is, as a part of an everyday leaf.
	 * FUNCTION: WILLOW_NARROW for both willow colours, YEW_NARROW for both yew colours, otherwise 1.
	 * WHY: Willows have long thin leaves and yews have needles.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the width, more than 0 and at most 1
	 * THROWS: Nothing.
	 */
	static double narrowness(int rgb)
	{
		if (rgb == Scenery.WILLOW_LEAF || rgb == Scenery.WILLOW_DARK)
		{
			return WILLOW_NARROW;
		}
		return rgb == Scenery.YEW_LEAF || rgb == Scenery.YEW_LIGHT ? YEW_NARROW : 1;
	}

	/**
	 * WHAT: Builds the everyday leaf shape.
	 * FUNCTION: Two curves from a rounded base at x = -1 to a pointed tip at x = 1, about 1 wide at its widest.
	 * WHY: Built once and reused for every leaf.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the shape
	 * THROWS: Nothing.
	 */
	private static Path2D broadLeaf()
	{
		Path2D leaf = new Path2D.Double();
		leaf.moveTo(-1, 0);
		leaf.curveTo(-0.75, -0.6, 0.3, -0.6, 1, 0);
		leaf.curveTo(0.3, 0.6, -0.75, 0.6, -1, 0);
		leaf.closePath();
		return leaf;
	}

	/**
	 * WHAT: Builds the maple leaf shape.
	 * FUNCTION: Five pointed lobes (tip, two sides and two lower ones) joined through notches, from the base at
	 * x = -0.7 to the tip at x = 1.
	 * WHY: Built once and reused for every maple leaf.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the shape
	 * THROWS: Nothing.
	 */
	private static Path2D mapleLeaf()
	{
		double[] half =
		{
			1, 0, 0.4, -0.2, 0.55, -0.8, 0.05, -0.38, -0.35, -0.72, -0.5, -0.15
		};
		Path2D leaf = new Path2D.Double();
		leaf.moveTo(-0.7, 0);
		for (int i = half.length - 2; i >= 0; i -= 2)
		{
			leaf.lineTo(half[i], half[i + 1]);
		}
		for (int i = 2; i < half.length; i += 2)
		{
			leaf.lineTo(half[i], -half[i + 1]);
		}
		leaf.closePath();
		return leaf;
	}

	/**
	 * WHAT: Draws a butterfly: fore and hind wings that flap, and a body, bobbing as it flies.
	 * FUNCTION: The wings narrow and widen with the flap. Each side has a fore wing reaching up and a smaller, darker
	 * hind wing below it; a thin dark body runs down the middle.
	 * WHY: Two round blobs read as a moth at best; fore and hind wings read as a butterfly.
	 * PRE: Client thread, while rendering; (x, y) is its spot on screen; alpha is its fade.
	 * POST: The butterfly is drawn.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawButterfly(Graphics2D g, Particles.Particle p, double x, double y, int rgb, double alpha)
	{
		double flap = FLAP_LOW + (1 - FLAP_LOW) * Math.abs(Math.sin(p.age * FLAP_SPEED + p.phase));
		double wing = p.size * flap;
		double height = p.size * WING_HEIGHT;
		double by = y + BOB_PIXELS * Math.sin(p.age * BOB_SPEED + p.phase);
		double hindWing = wing * HIND_WING_SIZE;
		double hindTall = height * HIND_WING_SIZE;
		g.setColor(colour(Glow.blend(rgb, BODY_COLOUR, HIND_WING_DARK), alpha));
		g.fill(new Ellipse2D.Double(x - hindWing, by - height * HIND_WING_TOP, hindWing, hindTall));
		g.fill(new Ellipse2D.Double(x, by - height * HIND_WING_TOP, hindWing, hindTall));
		g.setColor(colour(rgb, alpha));
		g.fill(new Ellipse2D.Double(x - wing, by - height * FORE_WING_TOP, wing, height * FORE_WING_TALL));
		g.fill(new Ellipse2D.Double(x, by - height * FORE_WING_TOP, wing, height * FORE_WING_TALL));
		double body = height * BODY_LENGTH;
		g.setColor(colour(BODY_COLOUR, alpha));
		g.fill(new Ellipse2D.Double(x - BODY_RADIUS, by - body / 2, BODY_RADIUS * 2, body));
	}

	/**
	 * WHAT: Draws a drip: a streak while it falls, then a splash ring on the ground.
	 * FUNCTION: Until it lands (DRIP_RING_SECONDS before the end of its life) it's a short vertical streak ending
	 * at its spot, as wide as the drip's size. After that it's a ripple() ring.
	 * WHY: A ring where each drop lands is what makes it read as water in a cave rather than falling sparks.
	 * PRE: Client thread, while rendering; (x, y) is its spot in g's current space; alpha is its edge fade only, as
	 * a drip shouldn't fade while it falls.
	 * POST: The drip is drawn; g's stroke and colour are changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawDrip(Graphics2D g, Particles.Particle p, double x, double y, int rgb, double alpha)
	{
		double landed = p.life - Caves.DRIP_RING_SECONDS;
		if (p.age < landed)
		{
			g.setStroke(new BasicStroke(p.size, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(colour(rgb, alpha));
			g.draw(new Line2D.Double(x, y - DRIP_STREAK_PIXELS, x, y));
			return;
		}
		ripple(g, x, y, (p.age - landed) / Caves.DRIP_RING_SECONDS, 1, rgb, alpha);
	}

	/**
	 * WHAT: Draws one ripple ring lying flat on the ground or water.
	 * FUNCTION: A ring squashed SHADOW_FLAT as tall that grows from SPLASH_RING_START by SPLASH_RING_GROW pixels,
	 * times size, as it fades from SPLASH_RING_ALPHA to nothing over its time.
	 * WHY: Drips and fish splashes use the same ring, so it's drawn one way.
	 * PRE: Client thread, while rendering; (x, y) is its middle in g's current space; time is 0 to 1 through the
	 * ring's life (clamped); size is 1 for a plain ring.
	 * POST: The ring is drawn; g's stroke and colour are changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void ripple(Graphics2D g, double x, double y, double time, double size, int rgb, double alpha)
	{
		double ring = Motion.clamp(time);
		double radius = (SPLASH_RING_START + SPLASH_RING_GROW * Motion.easeOut(ring)) * size;
		double tall = radius * SHADOW_FLAT;
		g.setStroke(new BasicStroke(DRIP_LINE));
		g.setColor(colour(rgb, alpha * SPLASH_RING_ALPHA * (1 - ring)));
		g.draw(new Ellipse2D.Double(x - radius, y - tall, radius * 2, tall * 2));
	}

	/**
	 * WHAT: Draws a raindrop: a streak while it falls, then a splash where it lands.
	 * FUNCTION: While in the air, a line RAIN_LINE wide from where it was RAIN_STREAK_SECONDS ago to where it is,
	 * both times its size so drops vary, clear at the old end and RAIN_ALPHA strong at the drop. Once landed, grown or
	 * shrunk by lensScale(): RAIN makes a ripple() ring RAIN_RING_SIZE of a drip's over Weather.SPLASH_SECONDS, and
	 * from MEDIUM quality up a crown of CROWN_DROPS droplets that hop out on a parabola; POOL_RAIN makes a ring
	 * POOL_RING_GROW wider over Weather.POOL_SECONDS, and a fainter one after POOL_RING_LAG of it.
	 * WHY: A thin streak reads as fast rain; the rings and crowns are what make the ground look wet, and rings on
	 * water look like rain on water.
	 * PRE: Client thread, while rendering; at is the drop's spot on screen; alpha is its edge fade.
	 * POST: The drop is drawn; guardedDraw() puts back the paint and stroke.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawRain(Graphics2D g, Particles.Particle p, Point at, double alpha)
	{
		double x = at.getX();
		double y = at.getY();
		if (p.z > 0)
		{
			double streak = RAIN_STREAK_SECONDS * p.size;
			Point tail = project(p.x - p.vx * streak, p.y - p.vy * streak, p.z - p.vz * streak);
			if (tail == null || Math.hypot(x - tail.getX(), y - tail.getY()) < RAIN_MIN_PIXELS)
			{
				return;
			}
			// Two plain lines, faint then full: they look like one that fades, at a third of the cost.
			double middleX = (x + tail.getX()) / 2;
			double middleY = (y + tail.getY()) / 2;
			g.setStroke(new BasicStroke(RAIN_LINE * p.size, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
			g.setColor(colour(p.rgb, RAIN_ALPHA * alpha * RAIN_TAIL_SHARE));
			g.draw(new Line2D.Double(tail.getX(), tail.getY(), middleX, middleY));
			g.setColor(colour(p.rgb, RAIN_ALPHA * alpha * RAIN_HEAD_SHARE));
			g.draw(new Line2D.Double(middleX, middleY, x, y));
			return;
		}
		boolean pool = p.kind == Particles.Kind.POOL_RAIN;
		double splash = pool ? Weather.POOL_SECONDS : Weather.SPLASH_SECONDS;
		double time = Motion.clamp((p.age - (p.life - splash)) / splash);
		double lens = lensScale(pixelsPerUnit(p.x, p.y, p.z, at));
		if (pool)
		{
			double size = RAIN_RING_SIZE * POOL_RING_GROW * lens;
			ripple(g, x, y, time, size, p.rgb, alpha);
			if (time > POOL_RING_LAG)
			{
				ripple(g, x, y, (time - POOL_RING_LAG) / (1 - POOL_RING_LAG), size, p.rgb, alpha * POOL_INNER_ALPHA);
			}
			return;
		}
		ripple(g, x, y, time, RAIN_RING_SIZE * lens, p.rgb, alpha);
		if (!quality.glow)
		{
			return;
		}
		double hop = Particles.PARABOLA_PEAK * time * (1 - time);
		g.setColor(colour(p.rgb, RAIN_ALPHA * alpha * (1 - time)));
		for (int i = 0; i < CROWN_DROPS; i++)
		{
			double angle = p.phase + i * Particles.FULL_CIRCLE / CROWN_DROPS;
			double out = CROWN_REACH * time * lens;
			g.fill(circle(x + Math.cos(angle) * out, y + Math.sin(angle) * out * SHADOW_FLAT - CROWN_HOP * hop * lens,
				CROWN_DOT * lens));
		}
	}

	/**
	 * WHAT: Tints the sky while rain falls, with a paler far curtain of rain haze.
	 * FUNCTION: With Sky tint on while rain falls (not over snow, where none does), takes Weather.veil() (halved on a
	 * roofed tile, capped in a PvP area) and fills the game's view with VEIL_BANDS flat bands that blend from the sky's
	 * colour at that strength at the top, through Weather.CURTAIN_COLOUR at Weather.CURTAIN_SHARE of it at
	 * Weather.CURTAIN_STOP down, to the sky's colour at Weather.VEIL_BOTTOM_SHARE of it at the bottom.
	 * WHY: Rain under a bright sky looks pasted on; a darker sky with haze in the distance makes it feel like weather.
	 * Java's own gradient took over twice as long to paint (World #8).
	 * PRE: Client thread, while rendering; hereX and hereY are this frame's.
	 * POST: The view may be tinted; guardedDraw() puts back the paint.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawVeil(Graphics2D g)
	{
		if (!config.skyTint() || !weather.isRaining())
		{
			return;
		}
		double top = weather.veil(weather.sheltered(hereX, hereY), pvpGuard.inPvpArea());
		int width = client.getViewportWidth();
		int height = client.getViewportHeight();
		if (top <= 0 || width <= 0 || height <= 0)
		{
			return;
		}
		int left = client.getViewportXOffset();
		int upper = client.getViewportYOffset();
		int sky = weather.veilColour();
		int from = 0;
		for (int band = 0; band < VEIL_BANDS; band++)
		{
			int to = height * (band + 1) / VEIL_BANDS;
			double down = (band + 0.5) / VEIL_BANDS;
			g.setColor(veilAt(down, sky, top));
			g.fillRect(left, upper + from, width, to - from);
			from = to;
		}
	}

	/** The tint this far down the view: the sky's colour at the top, haze at the curtain, thin sky at the bottom. */
	static Color veilAt(double down, int sky, double top)
	{
		boolean above = down < Weather.CURTAIN_STOP;
		double share = above ? down / Weather.CURTAIN_STOP : (1 - down) / (1 - Weather.CURTAIN_STOP);
		double edge = above ? 1 : Weather.VEIL_BOTTOM_SHARE;
		return colour(Glow.blend(sky, Weather.CURTAIN_COLOUR, share),
			top * (edge + (Weather.CURTAIN_SHARE - edge) * share));
	}

	/**
	 * WHAT: Draws the puddles near you while the ground is wet.
	 * FUNCTION: Each of Weather.getPuddles() at Weather.puddleFill() of its size, unless something stands in front
	 * of its middle: a dark oval of water PUDDLE_ALPHA strong, and a smaller pale sheen of the sky SHEEN_SIZE of it,
	 * nudged north-west by SHEEN_SHIFT so every sheen catches the light the same way, both faded by the wetness. None
	 * in PvP areas, so nothing is ever painted over another player.
	 * WHY: Puddles that fill in the rain and dry after make the weather linger on the ground.
	 * PRE: Client thread, while rendering, after the occluders are gathered.
	 * POST: Puddles may be drawn; guardedDraw() puts back the paint.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawPuddles(Graphics2D g)
	{
		double wet = weather.wetness();
		if (wet <= 0 || pvpGuard.inPvpArea())
		{
			return;
		}
		double fill = Weather.puddleFill(wet);
		for (double[] puddle : weather.getPuddles())
		{
			Point centre = project(puddle[0], puddle[1], 0);
			if (centre == null || occlusion.hides(puddle[0], puddle[1], centre.getX(), centre.getY()))
			{
				continue;
			}
			Path2D water = groundOval(puddle[0], puddle[1], puddle[2] * fill, puddle[3] * fill, puddle[4],
				PUDDLE_POINTS);
			double back = puddle[2] * fill * SHEEN_SHIFT;
			Path2D sheen = groundOval(puddle[0] - back, puddle[1] + back, puddle[2] * fill * SHEEN_SIZE,
				puddle[3] * fill * SHEEN_SIZE, puddle[4], PUDDLE_POINTS);
			if (water == null || sheen == null)
			{
				continue;
			}
			g.setColor(colour(PUDDLE_COLOUR, PUDDLE_ALPHA * wet));
			g.fill(water);
			g.setColor(colour(SHEEN_COLOUR, SHEEN_ALPHA * wet));
			g.fill(sheen);
		}
	}

	/**
	 * WHAT: Draws the splashes a leaping fish makes on the water.
	 * FUNCTION: Where it left the water at the start of its life, and again where it lands, a ring FISH_SPLASH_SIZE
	 * times a drip's that spreads over Caves.FISH_SPLASH_SECONDS, and a spray for the first SPRAY_SECONDS. Each
	 * spot is projected on the water and skipped when off screen or behind a wall. Other kinds get none.
	 * WHY: The splash in and out is half of what makes a leaping fish.
	 * PRE: Client thread, while rendering, before Lens scales g; alpha is the particle's fade; scale its Lens scale.
	 * POST: Any splashes are drawn.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void splash(Graphics2D g, Particles.Particle p, double alpha, double scale)
	{
		if (!Particles.leaps(p.kind))
		{
			return;
		}
		double last = Caves.FISH_SPLASH_SECONDS;
		double size = scale * FISH_SPLASH_SIZE;
		if (p.age < last)
		{
			splashAt(g, p, p.startX, p.startY, p.age, size, alpha);
		}
		double since = Particles.sinceLanding(p);
		if (since >= 0 && since < last)
		{
			splashAt(g, p, p.x, p.y, since, size, alpha);
		}
	}

	/**
	 * WHAT: Draws one splash at a spot on the water: a ring and, at first, spray.
	 * FUNCTION: Projects (x, y) at height 0, unless it's off screen or behind a wall, and draws ripple() there in
	 * Caves.DRIP_COLOUR for time over Caves.FISH_SPLASH_SECONDS. For the first SPRAY_SECONDS, SPRAY_DROPS drops fly
	 * out evenly round it (turned by the fish's heading), rising and falling, shrinking and fading.
	 * WHY: Keeps splash() short; the spray makes it a splash, not just a ripple.
	 * PRE: Client thread, while rendering, in screen space; time is seconds since the splash.
	 * POST: The splash may be drawn.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void splashAt(Graphics2D g, Particles.Particle p, double x, double y, double time, double size,
		double alpha)
	{
		Point spot = project(x, y, 0);
		if (spot == null || occlusion.hides(x, y, spot.getX(), spot.getY()))
		{
			return;
		}
		ripple(g, spot.getX(), spot.getY(), time / Caves.FISH_SPLASH_SECONDS, size, Caves.DRIP_COLOUR, alpha);
		if (time >= SPRAY_SECONDS)
		{
			return;
		}
		double flight = time / SPRAY_SECONDS;
		double out = SPRAY_REACH * size / FISH_SPLASH_SIZE * Motion.easeOut(flight);
		double up = SPRAY_LIFT * size / FISH_SPLASH_SIZE * Particles.PARABOLA_PEAK * flight * (1 - flight);
		double drop = SPRAY_DROP_SIZE * size / FISH_SPLASH_SIZE * (1 - SPRAY_SHRINK * flight);
		g.setColor(colour(Caves.DRIP_COLOUR, alpha * SPRAY_ALPHA * (1 - flight)));
		for (int i = 0; i < SPRAY_DROPS; i++)
		{
			double angle = p.phase + Particles.FULL_CIRCLE * i / SPRAY_DROPS;
			g.fill(circle(spot.getX() + Math.cos(angle) * out, spot.getY() + Math.sin(angle) * out * SHADOW_FLAT - up,
				drop));
		}
	}

	/**
	 * WHAT: Draws a rise: two rings spreading where a fish took a fly from the surface.
	 * FUNCTION: The first ring spreads over the whole life; the second starts RISE_SECOND_RING through it and
	 * spreads over the rest. For the first RISE_DIMPLE_LIFE a small dark dimple shows in the middle.
	 * WHY: Rises are the most common sign of fish in still water, far more than leaps.
	 * PRE: Client thread, while rendering; (x, y) is its spot in g's current space; edge is its edge fade.
	 * POST: The rise is drawn; g's stroke and colour are changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawRise(Graphics2D g, Particles.Particle p, double x, double y, double edge)
	{
		double life = p.progress();
		ripple(g, x, y, life, p.size, p.rgb, edge);
		if (life > RISE_SECOND_RING)
		{
			ripple(g, x, y, (life - RISE_SECOND_RING) / (1 - RISE_SECOND_RING), p.size, p.rgb, edge);
		}
		if (life < RISE_DIMPLE_LIFE)
		{
			double dimple = RISE_DIMPLE_SIZE * p.size;
			g.setColor(colour(RISE_DIMPLE_COLOUR, edge * RISE_DIMPLE_ALPHA * (1 - life / RISE_DIMPLE_LIFE)));
			g.fill(oval(x, y, dimple, dimple * SHADOW_FLAT));
		}
	}

	/**
	 * WHAT: Draws a fish swimming under the water: a dark shape with its tail swinging.
	 * FUNCTION: Turns g to face the way it's swimming (as drawFish() does, from its speed instead of its heading,
	 * with no tilt), then fills its tail (swinging by TAIL_WAG at SWIM_TAIL_SPEED) and body in its species' back
	 * colour darkened by SWIMMER_DARK at SWIMMER_ALPHA. A glowfish's spots still glow faintly.
	 * WHY: Seen through water, a fish is a moving shadow; that's what makes a pool look full of life.
	 * PRE: Client thread, while rendering; (x, y) is its spot in g's current space; alpha is 0 to 1.
	 * POST: The fish is drawn; g's transform is as it was and its colour is changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawSwimmer(Graphics2D g, Particles.Particle p, double x, double y, double alpha)
	{
		AffineTransform before = g.getTransform();
		if (!faceFish(g, p, x, y, p.vx, p.vy, 0))
		{
			return;
		}
		Caves.FishSpecies species = Caves.FishSpecies.of(p.variant);
		double along = p.size;
		double across = p.size * species.tall;
		double wag = TAIL_WAG * Math.sin(p.age * SWIM_TAIL_SPEED + p.phase);
		g.setColor(colour(Glow.blend(species.back, 0, SWIMMER_DARK), alpha * SWIMMER_ALPHA));
		g.fill(tail(along, across, wag));
		g.fill(body(along, across));
		if (species.markings == Caves.Markings.GLOW)
		{
			glowSpots(g, species, along, across, alpha * SWIMMER_GLOW_ALPHA);
		}
		g.setTransform(before);
	}

	/**
	 * WHAT: Turns g so a fish at (x, y) can be drawn nose along +x.
	 * FUNCTION: Projects its spot and one LENS_STEP further along (dx, dy) to find which way it faces on screen,
	 * then moves g's origin to (x, y), turns it that way plus tilt, and mirrors it when it faces left so it's never
	 * upside down (a mirrored fish's tilt is turned round to match).
	 * WHY: Shared by leaping and swimming fish; a fish must face its way on screen, whichever way the camera turns.
	 * PRE: Client thread, while rendering; (dx, dy) is the way it's going across the ground; tilt is radians, nose
	 * up being minus for a fish facing right.
	 * POST: g is turned when this returns true; unchanged when false.
	 * RETURN: false when either point is off screen, so nothing should be drawn
	 * THROWS: Nothing.
	 */
	private boolean faceFish(Graphics2D g, Particles.Particle p, double x, double y, double dx, double dy, double tilt)
	{
		Point at = project(p.x, p.y, p.z);
		Point ahead = project(p.x + dx * LENS_STEP, p.y + dy * LENS_STEP, p.z);
		if (at == null || ahead == null)
		{
			return false;
		}
		double facing = Math.atan2(ahead.getY() - at.getY(), ahead.getX() - at.getX());
		boolean left = Math.cos(facing) < 0;
		g.translate(x, y);
		g.rotate((left ? facing + Math.PI : facing) + (left ? -tilt : tilt));
		if (left)
		{
			g.scale(-1, 1);
		}
		return true;
	}

	/**
	 * WHAT: A fish's tail, swung to one side.
	 * FUNCTION: FISH_TAIL scaled by along and across, turned by wag radians about where it joins the body.
	 * WHY: A swinging tail is what makes a fish shape swim.
	 * PRE: along and across are its half length and half height in pixels.
	 * POST: Nothing changes.
	 * RETURN: the tail outline
	 * THROWS: Nothing.
	 */
	private static Shape tail(double along, double across, double wag)
	{
		double rootX = alongOf(FISH_TAIL, 0, along);
		double rootY = acrossOf(FISH_TAIL, 0, across);
		return AffineTransform.getRotateInstance(wag, rootX, rootY)
			.createTransformedShape(shape(FISH_TAIL, along, across));
	}

	/**
	 * WHAT: Draws a fish mid-leap in its species' colours, nose up as it leaves the water and down as it dives.
	 * FUNCTION: Projects a point ahead along its heading to find which way it faces on screen, turns g that way
	 * (mirrored when it faces left, so it's never upside down) and tilts it by FISH_TILT from nose up to nose down
	 * over the leap. Then, in its own space, draws droplets trailing behind, fading over the leap, and the fish with
	 * paintFish(). Nothing is drawn once it's back in the water.
	 * WHY: The tilt and droplets make the arc read as a leap.
	 * PRE: Client thread, while rendering; (x, y) is its spot in g's current space; alpha is 0 to 1; p.variant is
	 * its species (Caves.FishSpecies.of()).
	 * POST: The fish is drawn; g's transform and clip are as they were; its stroke, paint and colour are changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawFish(Graphics2D g, Particles.Particle p, double x, double y, double alpha)
	{
		double done = Particles.leapProgress(p);
		AffineTransform before = g.getTransform();
		if (done >= 1)
		{
			return;
		}
		double tilt = -FISH_TILT * (1 - 2 * done);
		if (!faceFish(g, p, x, y, Math.cos(p.phase), Math.sin(p.phase), tilt))
		{
			return;
		}
		Caves.FishSpecies species = Caves.FishSpecies.of(p.variant);
		droplets(g, p.size, p.size * species.tall, alpha * (1 - done));
		paintFish(g, species, p.size, p.age, p.phase, alpha);
		g.setTransform(before);
	}

	/**
	 * WHAT: Paints a fish in its species' colours, at g's origin, facing right.
	 * FUNCTION: The tail (swinging by TAIL_WAG) and fins in its fin colour with darker rays; the body shaded from its
	 * back colour to its belly; inside the body its sheen band, scales, markings, lateral line and a shine on its
	 * head; an outline; then its gill, mouth, back shine, a catfish's whiskers and the eye (milky for a blind fish).
	 * WHY: Shading, scales and markings make each species read as a real fish. Both looks paint the same one.
	 * PRE: Client thread, while rendering; size is half its length; age is seconds; alpha is 0 to 1.
	 * POST: The fish is drawn; g's transform and clip are as they were (the skin is drawn on a copy of g); its
	 * stroke, paint and colour are changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void paintFish(Graphics2D g, Caves.FishSpecies species, double size, double age, double phase,
		double alpha)
	{
		double along = size;
		double across = size * species.tall;
		g.setColor(colour(species.fin, alpha * FISH_FIN_ALPHA));
		double wag = TAIL_WAG * Math.sin(age * LEAP_TAIL_SPEED + phase);
		g.fill(tail(along, across, wag));
		g.fill(shape(FISH_BACK_FIN, along, across));
		g.fill(shape(FISH_BELLY_FIN, along, across));
		finRays(g, species, along, across, wag, alpha);
		Path2D.Double body = body(along, across);
		g.setPaint(new GradientPaint(0, (float) -across, colour(species.back, alpha), 0, (float) across,
			colour(species.belly, alpha)));
		g.fill(body);
		Graphics2D skin = (Graphics2D) g.create();
		try
		{
			skin.clip(body);
			fishSkin(skin, species, along, across, alpha);
		}
		finally
		{
			skin.dispose();
		}
		g.setStroke(new BasicStroke((float) (size * FISH_LINE_WIDTH), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(colour(Glow.blend(species.back, 0, FISH_OUTLINE_DARK), alpha * FISH_OUTLINE_ALPHA));
		g.draw(body);
		Path2D.Double gill = new Path2D.Double();
		gill.moveTo(alongOf(FISH_GILL, 0, along), acrossOf(FISH_GILL, 0, across));
		gill.quadTo(alongOf(FISH_GILL, 1, along), acrossOf(FISH_GILL, 1, across), alongOf(FISH_GILL, 2, along),
			acrossOf(FISH_GILL, 2, across));
		g.draw(gill);
		g.draw(line(FISH_MOUTH, along, across));
		g.setColor(colour(Glow.WHITE_RGB, alpha * FISH_SHINE_ALPHA));
		g.draw(line(FISH_SHINE, along, across));
		if (species.markings == Caves.Markings.WHISKERS)
		{
			whiskers(g, species, along, across, alpha);
		}
		fishEye(g, species, along, across, alpha);
	}

	/**
	 * WHAT: Draws the droplets trailing off a leaping fish.
	 * FUNCTION: FISH_DROPLETS drops in Caves.DRIP_COLOUR, from FISH_DROPLET_START back past its tail by
	 * FISH_DROPLET_STEP each, every one DROPLET_SHRINK smaller than the last.
	 * WHY: Water shaken off as it flies makes the arc read as a leap out of the water.
	 * PRE: Client thread, while rendering; g is in the fish's own space; alpha already fades over the leap.
	 * POST: The droplets are drawn; g's colour is changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void droplets(Graphics2D g, double along, double across, double alpha)
	{
		g.setColor(colour(Caves.DRIP_COLOUR, alpha * FISH_DROPLET_ALPHA));
		for (int i = 0; i < FISH_DROPLETS; i++)
		{
			g.fill(circle((FISH_DROPLET_START[0] + FISH_DROPLET_STEP[0] * i) * along,
				(FISH_DROPLET_START[1] + FISH_DROPLET_STEP[1] * i) * across,
				FISH_DROPLET_SIZE * along * (1 - DROPLET_SHRINK * i)));
		}
	}

	/**
	 * WHAT: Draws the rays in a fish's tail and back fin.
	 * FUNCTION: Thin lines from FISH_RAYS in its fin colour darkened by FISH_RAY_DARK; the first FISH_TAIL_RAYS
	 * are turned by wag about the tail's root, so they swing with the tail.
	 * WHY: Rays make the fins read as fins rather than flat shapes.
	 * PRE: Client thread, while rendering; g is in the fish's own space; wag is the tail's swing in radians.
	 * POST: The rays are drawn; g's transform is as it was; its stroke and colour are changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void finRays(Graphics2D g, Caves.FishSpecies species, double along, double across, double wag,
		double alpha)
	{
		g.setStroke(new BasicStroke((float) (along * FISH_RAY_WIDTH), BasicStroke.CAP_ROUND,
			BasicStroke.JOIN_ROUND));
		g.setColor(colour(Glow.blend(species.fin, 0, FISH_RAY_DARK), alpha * FISH_RAY_ALPHA));
		AffineTransform straight = g.getTransform();
		g.rotate(wag, alongOf(FISH_TAIL, 0, along), acrossOf(FISH_TAIL, 0, across));
		for (int ray = 0; ray < FISH_RAYS.length / 2 / RAY_POINTS; ray++)
		{
			if (ray == FISH_TAIL_RAYS)
			{
				g.setTransform(straight);
			}
			int from = ray * RAY_POINTS;
			g.draw(new Line2D.Double(alongOf(FISH_RAYS, from, along), acrossOf(FISH_RAYS, from, across),
				alongOf(FISH_RAYS, from + 1, along), acrossOf(FISH_RAYS, from + 1, across)));
		}
		g.setTransform(straight);
	}

	/**
	 * WHAT: Draws the markings inside a fish's body.
	 * FUNCTION: Its sheen band (when it has one) as a soft stripe along its side, rows of half-circle scales (big
	 * ones for BIG_SCALES, none for WHISKERS), its spots, glowing spots, bars or mottled blotches, its lateral line
	 * and a highlight on its head.
	 * WHY: Keeps drawFish() short; these are what tell the species apart.
	 * PRE: Client thread, while rendering; g is in the fish's own space and clipped to its body.
	 * POST: The markings are drawn; g's stroke, paint and colour are changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void fishSkin(Graphics2D g, Caves.FishSpecies species, double along, double across, double alpha)
	{
		if (species.band != Caves.FishSpecies.NO_BAND)
		{
			Color clear = colour(species.band, 0);
			g.setPaint(new LinearGradientPaint(0, (float) (FISH_BAND_TOP * across), 0,
				(float) (FISH_BAND_BOTTOM * across),
				new float[]
				{
					0, BAND_PEAK, 1
				},
				new Color[]
				{
					clear, colour(species.band, alpha * FISH_BAND_ALPHA), clear
				}));
			g.fill(new Rectangle2D.Double(-along, -across, along * 2, across * 2));
		}
		if (species.markings == Caves.Markings.BIG_SCALES)
		{
			scales(g, along, across, FISH_BIG_SCALE, colour(species.markColour, alpha * FISH_BIG_SCALE_ALPHA));
		}
		else if (species.markings != Caves.Markings.WHISKERS)
		{
			scales(g, along, across, 1, colour(Glow.blend(species.back, 0, FISH_SCALE_DARK), alpha * FISH_SCALE_ALPHA));
		}
		switch (species.markings)
		{
			case SPOTS:
				spots(g, along, across, 1, colour(species.markColour, alpha));
				break;
			case GLOW:
				glowSpots(g, species, along, across, alpha);
				break;
			case WHISKERS:
				spots(g, along, across, FISH_BLOTCH_SIZE, colour(species.markColour, alpha * FISH_BLOTCH_ALPHA));
				break;
			case BARS:
			{
				g.setColor(colour(species.markColour, alpha * FISH_BAR_ALPHA));
				double barWidth = FISH_BAR_WIDTH * along;
				for (double bar : FISH_BARS)
				{
					g.fill(new Rectangle2D.Double(bar * along - barWidth / 2, -across, barWidth,
						(1 + FISH_BAR_BOTTOM) * across));
				}
				break;
			}
			default:
				break;
		}
		g.setStroke(new BasicStroke((float) (along * FISH_SCALE_WIDTH)));
		g.setColor(colour(Glow.blend(species.back, 0, FISH_OUTLINE_DARK), alpha * FISH_LATERAL_ALPHA));
		g.draw(line(FISH_LATERAL, along, across));
		g.setColor(colour(Glow.WHITE_RGB, alpha * FISH_HEAD_SHINE_ALPHA));
		g.fill(oval(alongOf(FISH_HEAD_SHINE, 0, along), acrossOf(FISH_HEAD_SHINE, 0, across),
			alongOf(FISH_HEAD_SHINE, 1, along), acrossOf(FISH_HEAD_SHINE, 1, across)));
	}

	/**
	 * WHAT: Draws rows of half-circle scales.
	 * FUNCTION: Rows FISH_SCALE_ROW apart from FISH_SCALE_TOP to FISH_SCALE_BOTTOM, each a line of arcs
	 * FISH_SCALE_STEP apart from FISH_SCALE_FROM to FISH_SCALE_TO, every other row shifted half a step; every
	 * spacing, size and line width is times grow. Each arc bulges toward the tail.
	 * WHY: Overlapping scales give the body a texture; carp get bigger ones.
	 * PRE: Client thread, while rendering; g is in the fish's own space and clipped to its body.
	 * POST: The scales are drawn; g's stroke and colour are changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void scales(Graphics2D g, double along, double across, double grow, Color ink)
	{
		g.setStroke(new BasicStroke((float) (along * FISH_SCALE_WIDTH * grow)));
		g.setColor(ink);
		double radius = FISH_SCALE_SIZE * grow * along;
		double step = FISH_SCALE_STEP * grow;
		int row = 0;
		for (double down = FISH_SCALE_TOP; down <= FISH_SCALE_BOTTOM; down += FISH_SCALE_ROW * grow, row++)
		{
			double offset = row % 2 == 0 ? 0 : step / 2;
			for (double on = FISH_SCALE_FROM + offset; on <= FISH_SCALE_TO; on += step)
			{
				g.draw(new Arc2D.Double(on * along - radius, down * across - radius, radius * 2, radius * 2,
					SCALE_ARC_START, SCALE_ARC_SWEEP, Arc2D.OPEN));
			}
		}
	}

	/**
	 * WHAT: Draws a fish's spots, or a catfish's blotches.
	 * FUNCTION: A filled circle for each of FISH_SPOTS, its radius times grow, in ink.
	 * WHY: Spotted trout and mottled catfish share the same spots, only bigger and fainter.
	 * PRE: Client thread, while rendering; g is in the fish's own space and clipped to its body.
	 * POST: The spots are drawn; g's colour is changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void spots(Graphics2D g, double along, double across, double grow, Color ink)
	{
		g.setColor(ink);
		for (int i = 0; i < FISH_SPOTS.length; i += SPOT_VALUES)
		{
			g.fill(circle(FISH_SPOTS[i] * along, FISH_SPOTS[i + 1] * across, FISH_SPOTS[i + 2] * along * grow));
		}
	}

	/**
	 * WHAT: Draws a glowfish's glowing spots.
	 * FUNCTION: A soft light FISH_GLOW_SIZE times each spot's radius, at each of FISH_SPOTS, in its marking colour.
	 * WHY: Shared by a leaping glowfish and one swimming under the water, whose spots still show.
	 * PRE: Client thread, while rendering; g is in the fish's own space; alpha is 0 to 1.
	 * POST: The spots are drawn; g's settings are as they were.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void glowSpots(Graphics2D g, Caves.FishSpecies species, double along, double across, double alpha)
	{
		for (int i = 0; i < FISH_SPOTS.length; i += SPOT_VALUES)
		{
			light(g, FISH_SPOTS[i] * along, FISH_SPOTS[i + 1] * across, FISH_SPOTS[i + 2] * along * FISH_GLOW_SIZE,
				species.markColour, alpha);
		}
	}

	/**
	 * WHAT: Draws a catfish's whiskers.
	 * FUNCTION: Each of FISH_WHISKERS is a curve from its mouth (from, bend, to), in its marking colour.
	 * WHY: Whiskers are what make a catfish a catfish.
	 * PRE: Client thread, while rendering; g is in the fish's own space.
	 * POST: The whiskers are drawn; g's stroke and colour are changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void whiskers(Graphics2D g, Caves.FishSpecies species, double along, double across, double alpha)
	{
		g.setStroke(new BasicStroke((float) (along * FISH_WHISKER_WIDTH), BasicStroke.CAP_ROUND,
			BasicStroke.JOIN_ROUND));
		g.setColor(colour(species.markColour, alpha));
		for (int from = 0; from < FISH_WHISKERS.length / 2; from += WHISKER_POINTS)
		{
			Path2D.Double whisker = new Path2D.Double();
			whisker.moveTo(alongOf(FISH_WHISKERS, from, along), acrossOf(FISH_WHISKERS, from, across));
			whisker.quadTo(alongOf(FISH_WHISKERS, from + 1, along), acrossOf(FISH_WHISKERS, from + 1, across),
				alongOf(FISH_WHISKERS, from + 2, along), acrossOf(FISH_WHISKERS, from + 2, across));
			g.draw(whisker);
		}
	}

	/**
	 * WHAT: Draws a fish's eye.
	 * FUNCTION: A seeing eye is dark with a white glint; a blind fish's is a small milky spot.
	 * WHY: Keeps drawFish() short.
	 * PRE: Client thread, while rendering; g is in the fish's own space.
	 * POST: The eye is drawn; g's colour is changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void fishEye(Graphics2D g, Caves.FishSpecies species, double along, double across, double alpha)
	{
		double eye = FISH_EYE[2] * across;
		double eyeX = FISH_EYE[0] * along;
		double eyeY = FISH_EYE[1] * across;
		if (!species.eyes)
		{
			g.setColor(colour(FISH_BLIND_EYE_COLOUR, alpha));
			g.fill(circle(eyeX, eyeY, eye / 2));
			return;
		}
		g.setColor(colour(FISH_EYE_COLOUR, alpha));
		g.fill(circle(eyeX, eyeY, eye));
		g.setColor(colour(Glow.WHITE_RGB, alpha));
		g.fill(circle(eyeX - eye / 2, eyeY - eye / 2, eye / 2));
	}

	/**
	 * WHAT: A fish's body outline.
	 * FUNCTION: Starts at FISH_BODY's first point and follows each cubic curve of BODY_CURVE_POINTS points after it,
	 * scaled by along and across.
	 * WHY: Curves give it a round head and a tail that narrows, unlike a plain ellipse.
	 * PRE: along and across are its half length and half height in pixels.
	 * POST: Nothing changes.
	 * RETURN: the closed outline, nose at (along, 0)
	 * THROWS: Nothing.
	 */
	private static Path2D.Double body(double along, double across)
	{
		Path2D.Double path = new Path2D.Double();
		path.moveTo(alongOf(FISH_BODY, 0, along), acrossOf(FISH_BODY, 0, across));
		for (int first = 1; first + BODY_CURVE_POINTS <= FISH_BODY.length / 2; first += BODY_CURVE_POINTS)
		{
			path.curveTo(alongOf(FISH_BODY, first, along), acrossOf(FISH_BODY, first, across),
				alongOf(FISH_BODY, first + 1, along), acrossOf(FISH_BODY, first + 1, across),
				alongOf(FISH_BODY, first + 2, along), acrossOf(FISH_BODY, first + 2, across));
		}
		path.closePath();
		return path;
	}

	/**
	 * WHAT: The along part of one point in a fish point table.
	 * FUNCTION: A table holds its points as along, across pairs; this reads point's along value and scales it.
	 * WHY: Naming the point instead of a raw index keeps the drawing code readable.
	 * PRE: row holds at least point + 1 pairs; along is the fish's half length in pixels.
	 * POST: Nothing changes.
	 * RETURN: the point's along value times along
	 * THROWS: ArrayIndexOutOfBoundsException if row is too short (the tables are fixed, so never in practice).
	 */
	private static double alongOf(double[] row, int point, double along)
	{
		return row[point * 2] * along;
	}

	/**
	 * WHAT: The across part of one point in a fish point table.
	 * FUNCTION: A table holds its points as along, across pairs; this reads point's across value and scales it.
	 * WHY: Naming the point instead of a raw index keeps the drawing code readable.
	 * PRE: row holds at least point + 1 pairs; across is the fish's half height in pixels.
	 * POST: Nothing changes.
	 * RETURN: the point's across value times across
	 * THROWS: ArrayIndexOutOfBoundsException if row is too short (the tables are fixed, so never in practice).
	 */
	private static double acrossOf(double[] row, int point, double across)
	{
		return row[point * 2 + 1] * across;
	}

	/**
	 * WHAT: An open line through scaled points.
	 * FUNCTION: Joins each along, across pair in points, times along and across.
	 * WHY: The fish's lines and shine are drawn from point tables.
	 * PRE: points holds at least two pairs.
	 * POST: Nothing changes.
	 * RETURN: the line
	 * THROWS: Nothing.
	 */
	private static Path2D.Double line(double[] points, double along, double across)
	{
		Path2D.Double path = new Path2D.Double();
		path.moveTo(alongOf(points, 0, along), acrossOf(points, 0, across));
		for (int point = 1; point < points.length / 2; point++)
		{
			path.lineTo(alongOf(points, point, along), acrossOf(points, point, across));
		}
		return path;
	}

	/**
	 * WHAT: A closed shape through scaled points.
	 * FUNCTION: line() closed back to its first point.
	 * WHY: The fish's tail and fins are drawn from point tables.
	 * PRE: points holds at least three pairs.
	 * POST: Nothing changes.
	 * RETURN: the shape
	 * THROWS: Nothing.
	 */
	private static Path2D.Double shape(double[] points, double along, double across)
	{
		Path2D.Double path = line(points, along, across);
		path.closePath();
		return path;
	}

	/**
	 * WHAT: An ellipse around (x, y).
	 * FUNCTION: An Ellipse2D whose box runs halfWidth either side across and halfHeight either side up and down.
	 * WHY: The highlight on a fish's head is an oval.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the ellipse
	 * THROWS: Nothing.
	 */
	private static Ellipse2D.Double oval(double x, double y, double halfWidth, double halfHeight)
	{
		return new Ellipse2D.Double(x - halfWidth, y - halfHeight, halfWidth * 2, halfHeight * 2);
	}

	/**
	 * WHAT: Draws a bat: pointed wings that flap fast either side of a dark body.
	 * FUNCTION: Each wing runs from the body out to a tip its size away in pixels, back in to a scallop and down to
	 * the body; the tips rise and fall by BAT_WING_LIFT times its size as it flaps at BAT_FLAP_SPEED.
	 * A thin pale rim (BAT_RIM_COLOUR) outlines the wings.
	 * WHY: Its fast flap and pointed wings make it a bat at a glance, unlike a butterfly's slow round wings; the rim
	 * keeps it from vanishing against dark rock.
	 * PRE: Client thread, while rendering; (x, y) is its spot in g's current space; alpha is 0 to 1.
	 * POST: The bat is drawn; g's stroke and colour are changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void drawBat(Graphics2D g, Particles.Particle p, double x, double y, int rgb, double alpha)
	{
		double span = p.size;
		double lift = p.size * BAT_WING_LIFT * Math.sin(p.age * BAT_FLAP_SPEED + p.phase);
		double scallop = p.size * BAT_SCALLOP_DEPTH;
		Path2D.Double wings = new Path2D.Double();
		for (int side = -1; side <= 1; side += 2)
		{
			wings.moveTo(x, y);
			wings.lineTo(x + side * span, y - lift);
			wings.lineTo(x + side * span * BAT_SCALLOP_SPAN, y + scallop - lift * BAT_SCALLOP_SPAN);
			wings.lineTo(x, y + scallop);
			wings.closePath();
		}
		g.setColor(colour(rgb, alpha));
		g.fill(wings);
		g.setStroke(new BasicStroke(BAT_RIM_LINE));
		g.setColor(colour(BAT_RIM_COLOUR, alpha * BAT_RIM_ALPHA));
		g.draw(wings);
		g.setColor(colour(rgb, alpha));
		double halfWidth = p.size * BAT_BODY_WIDTH;
		double halfLength = p.size * BAT_BODY_LENGTH;
		g.fill(new Ellipse2D.Double(x - halfWidth, y - halfLength, halfWidth * 2, halfLength * 2));
	}

	/**
	 * WHAT: Draws a soft shadow on the ground under a falling leaf or a butterfly.
	 * FUNCTION: onGround() draws a dark patch SHADOW_WIDTH times its size across. Other kinds, and leaves lying on
	 * the ground, get none.
	 * WHY: A shadow shows how high something is, so it looks part of the world rather than pasted on the screen.
	 * PRE: Client thread, while rendering; alpha is the particle's fade; scale is its Lens scale.
	 * POST: The shadow is drawn, unless the spot below is off screen or behind a wall.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void shadow(Graphics2D g, Particles.Particle p, double alpha, double scale)
	{
		if (p.kind != Particles.Kind.LEAF && p.kind != Particles.Kind.BUTTERFLY)
		{
			return;
		}
		if (p.kind == Particles.Kind.LEAF && p.age >= landingAge(p))
		{
			return;
		}
		onGround(g, p, p.size * SHADOW_WIDTH * scale, SHADOW_COLOUR, SHADOW_ALPHA * alpha);
	}

	/**
	 * WHAT: Draws a soft patch on the ground under a particle: a shadow, or a firefly's glow.
	 * FUNCTION: Projects the spot on the ground beneath it and draws a soft puff there in screen space, whatever
	 * Lens did to g. It's squashed SHADOW_FLAT as tall, strongest near the ground and gone by SHADOW_HEIGHT.
	 * WHY: Something casting a shadow or light on the ground shows how high it is, so it looks part of the world.
	 * PRE: Client thread, while rendering; radius is in pixels; strength is 0 to 1.
	 * POST: The patch is drawn, unless the spot below is off screen or behind a wall; g's transform is as it was.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void onGround(Graphics2D g, Particles.Particle p, double radius, int rgb, double strength)
	{
		Point below = project(p.x, p.y, 0);
		if (below == null || occlusion.hides(p.x, p.y, below.getX(), below.getY()))
		{
			return;
		}
		AffineTransform before = g.getTransform();
		g.setTransform(screen);
		g.translate(below.getX(), below.getY());
		g.scale(1, SHADOW_FLAT);
		glow.soft(g, 0, 0, radius, rgb, strength * (1 - Motion.clamp(p.z / SHADOW_HEIGHT)));
		g.setTransform(before);
	}

	/**
	 * WHAT: How many screen pixels one local unit covers at a spot.
	 * FUNCTION: Projects a point LENS_STEP to the side, along the camera's turn so it moves across the screen only,
	 * and divides how far it moved across by LENS_STEP.
	 * WHY: Measuring through the game's own projection follows the zoom, the distance and GPU or CPU drawing alike.
	 * PRE: Client thread, while rendering; at is the spot's own projection.
	 * POST: Nothing changes.
	 * RETURN: pixels per local unit, or 0 when the side point can't be projected
	 * THROWS: Nothing.
	 */
	private double pixelsPerUnit(double x, double y, double z, Point at)
	{
		Point side = project(x + LENS_STEP * yawCos, y + LENS_STEP * yawSin, z);
		return side == null ? 0 : Math.abs(side.getX() - at.getX()) / LENS_STEP;
	}

	/**
	 * WHAT: The camera's turn in radians.
	 * FUNCTION: The game's camera yaw times CAMERA_UNIT, the same unit Perspective uses to project.
	 * WHY: The camera counts 16384 to a turn where your orientation counts 2048; mixing them up measured Lens in the
	 * wrong direction whenever the camera wasn't facing north.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the angle in radians
	 * THROWS: Nothing.
	 */
	static double cameraAngle(int yaw)
	{
		return yaw * CAMERA_UNIT;
	}

	/**
	 * WHAT: How much to grow or shrink something tuned in pixels.
	 * FUNCTION: pixelsPerUnit divided by LENS_REFERENCE, kept between LENS_MIN and LENS_MAX; 1 when it isn't known.
	 * WHY: Near specks look bigger and far ones smaller, and zooming in grows them with the world.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the scale, LENS_MIN to LENS_MAX
	 * THROWS: Nothing.
	 */
	static double lensScale(double pixelsPerUnit)
	{
		if (!(pixelsPerUnit > 0))
		{
			return 1;
		}
		return Math.max(LENS_MIN, Math.min(LENS_MAX, pixelsPerUnit / LENS_REFERENCE));
	}

	/**
	 * WHAT: Whether a kind's look is tuned in pixels rather than local units.
	 * FUNCTION: False for the puffs (already sized in local units), and wisps and rain (drawn between two projected
	 * spots); true for everything else. Kinds that answer false are drawn at their projected spot, unscaled, so don't
	 * flip one without changing how it's drawn.
	 * WHY: Only pixel-tuned kinds need Lens to grow and shrink them.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when the kind should be scaled by Lens
	 * THROWS: Nothing.
	 */
	static boolean sizedInPixels(Particles.Kind kind)
	{
		switch (kind)
		{
			case DUST:
			case POWDER:
			case SMOKE:
			case MIST:
			case BREATH:
			case WISP:
			case RAIN:
			case POOL_RAIN:
				return false;
			default:
				return true;
		}
	}

	/**
	 * WHAT: How much a particle fades near the edge of the Particle range.
	 * FUNCTION: For things spread around you (flakes, wisps, motes, butterflies, drips, bats, fish, swimmers and
	 * rises), takes its distance from you along x or y, whichever is further, as a part of Ambience.spawnArea(),
	 * and passes it to edgeFade(double); rain, which falls in a circle, fades by its straight distance as a part of
	 * Weather's reach. Other kinds don't fade.
	 * WHY: Weather fills a square around you; fading it out towards the edge hides the square's rim.
	 * PRE: Client thread, while rendering, after render() noted where you stand.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	private double edgeFade(Particles.Particle p)
	{
		switch (p.kind)
		{
			case FLAKE:
			case WISP:
			case MOTE:
			case BUTTERFLY:
			case DRIP:
			case BAT:
			case FISH:
			case SWIMMER:
			case RISE:
			{
				double away = Math.max(Math.abs(p.x - hereX), Math.abs(p.y - hereY));
				return edgeFade(away / ambience.spawnArea());
			}
			case RAIN:
			case POOL_RAIN:
				return edgeFade(Math.hypot(p.x - hereX, p.y - hereY) / weather.reach(ambience));
			default:
				return 1;
		}
	}

	/**
	 * WHAT: The edge fade for a distance given as a part of the range's reach.
	 * FUNCTION: 1 up to EDGE_FADE_FROM, falling evenly to 0 at the edge (1) and staying 0 past it.
	 * WHY: Kept apart so tests can check it without a client.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	static double edgeFade(double reach)
	{
		return 1 - Motion.clamp((reach - EDGE_FADE_FROM) / (1 - EDGE_FADE_FROM));
	}

	/**
	 * WHAT: Draws a short glowing trail behind a spark.
	 * FUNCTION: For an EMBER, projects where it was TRAIL_SECONDS ago and draws a thin line from there to where it is
	 * now, clear at the old end and TRAIL_ALPHA of its strength at the spark. Other kinds, and trails shorter than
	 * TRAIL_MIN_PIXELS, get none.
	 * WHY: Fast sparks leave a streak in the eye; a dot alone looks slow.
	 * PRE: Client thread, while rendering; (x, y) is the spark's spot on screen.
	 * POST: The trail is drawn, unless the old spot is off screen. guardedDraw() puts back the paint and stroke.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void trail(Graphics2D g, Particles.Particle p, double x, double y, int rgb, double alpha)
	{
		if (p.kind != Particles.Kind.EMBER)
		{
			return;
		}
		Point was = project(p.x - p.vx * TRAIL_SECONDS, p.y - p.vy * TRAIL_SECONDS, p.z - p.vz * TRAIL_SECONDS);
		if (was == null)
		{
			return;
		}
		if (Math.hypot(x - was.getX(), y - was.getY()) < TRAIL_MIN_PIXELS)
		{
			return;
		}
		g.setStroke(new BasicStroke(TRAIL_LINE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setPaint(new GradientPaint((float) was.getX(), (float) was.getY(), colour(rgb, 0), (float) x, (float) y,
			colour(rgb, alpha * TRAIL_ALPHA)));
		g.draw(new Line2D.Double(was.getX(), was.getY(), x, y));
	}

	/**
	 * WHAT: Draws a soft round puff that grows, like dust, smoke, mist or breath.
	 * FUNCTION: The puff's radius in local units is p.size * (start + grown); projecting a point that far to the
	 * side gives its radius on screen (at least MIN_PUFF_PIXELS), and Glow draws it at the given strength, whatever
	 * the Particle quality is.
	 * WHY: Every puff kind grows the same way and only differs in its numbers.
	 * PRE: Client thread; g and p aren't null; (x, y) is p's spot on screen.
	 * POST: One puff is drawn.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void puff(Graphics2D g, Particles.Particle p, double x, double y, int rgb, double start, double grown,
		double strength)
	{
		double units = p.size * (start + grown);
		Point edge = project(p.x + units, p.y, p.z);
		double r = edge == null ? MIN_PUFF_PIXELS
			: Math.max(MIN_PUFF_PIXELS, Math.hypot(edge.getX() - x, edge.getY() - y));
		glow.soft(g, x, y, r, rgb, strength);
	}

	/**
	 * WHAT: A particle's colour part way through its life.
	 * FUNCTION: Embers cool from their own colour to EMBER_COOLED by the square of how far through their life they
	 * are, so they stay hot for most of it; smoke thins to SMOKE_THINNED evenly. Every other kind keeps its colour.
	 * WHY: Real sparks redden as they cool and smoke pales as it spreads.
	 * PRE: rgb is 0xRRGGBB; life is 0 to 1.
	 * POST: Nothing changes.
	 * RETURN: the colour, 0xRRGGBB
	 * THROWS: Nothing.
	 */
	static int tint(Particles.Kind kind, int rgb, double life)
	{
		if (kind == Particles.Kind.EMBER)
		{
			return Glow.blend(rgb, EMBER_COOLED, life * life);
		}
		if (kind == Particles.Kind.SMOKE)
		{
			return Glow.blend(rgb, SMOKE_THINNED, life);
		}
		return rgb;
	}

	/**
	 * WHAT: How tall a player is.
	 * FUNCTION: The game's logical height, or DEFAULT_HEIGHT when it gives none.
	 * WHY: Breath comes from your mouth, whatever you're wearing or riding.
	 * PRE: player isn't null.
	 * POST: Nothing changes.
	 * RETURN: the height, in local units
	 * THROWS: Nothing.
	 */
	private static double heightOf(Player player)
	{
		int height = player.getLogicalHeight();
		return height > 0 ? height : DEFAULT_HEIGHT;
	}

	/**
	 * WHAT: The way a player faces, as an angle across the ground.
	 * FUNCTION: The game's orientation is a count of ORIENTATION_UNIT radians from south, turning through west; facing
	 * south is (0, -1) in local units, so the direction is (-sin a, -cos a), and atan2 turns it into radians.
	 * WHY: Breath should puff out in front of you.
	 * PRE: player isn't null.
	 * POST: Nothing changes.
	 * RETURN: the angle in radians, as atan2 of local y over local x
	 * THROWS: Nothing.
	 */
	private static double facingOf(Player player)
	{
		double a = player.getOrientation() * ORIENTATION_UNIT;
		return Math.atan2(-Math.cos(a), -Math.sin(a));
	}
}
