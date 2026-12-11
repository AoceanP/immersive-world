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
import java.awt.Paint;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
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
 * 2. lets Footsteps play this frame's steps, Ambience add this frame's weather and breath, Caves add drips, bats
 *    and mist underground, and Scenery add its leaves, smoke, mist, spores and torch dust;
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

	private final Client client;
	private final ImmersiveWorldConfig config;
	private final Footsteps footsteps;
	private final Ambience ambience;
	private final Scenery scenery;
	private final Caves caves;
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
	/** Paints soft puffs and lights from baked pictures. */
	private final Glow glow = new Glow();
	/** This frame's Particle quality. */
	private ImmersiveWorldConfig.Quality quality = ImmersiveWorldConfig.Quality.HIGH;
	/** The camera's turn this frame: a step along (yawCos, yawSin) moves a point across the screen only. */
	private double yawCos = 1;
	private double yawSin;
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
		Scenery scenery, Caves caves)
	{
		this.client = client;
		this.config = config;
		this.footsteps = footsteps;
		this.ambience = ambience;
		this.scenery = scenery;
		this.caves = caves;
		this.occlusion = new Occlusion(client);
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	/**
	 * WHAT: Removes every particle and mark.
	 * FUNCTION: Clears both lists and the frame clock.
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
		lastNanos = 0;
	}

	/**
	 * WHAT: Draws one frame.
	 * FUNCTION:
	 * 1. Works out dt from the last frame.
	 * 2. Plays footsteps, then spawns ambience, breath, caves and scenery around you (around your boat when sailing).
	 * 3. Moves particles and ages marks.
	 * 4. Gathers the walls, objects, roofs, raised ground and boats nearby (Occlusion), out to the scenery's reach,
	 *    then draws marks, then particles, each through guardedDraw(); anything behind them is skipped.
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
		guardedDraw(g, () -> footsteps.frame(particles, marks, dt, amount));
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
			ambience.spawn(particles, ambienceSwitches, here.getX(), here.getY(), dt, amount);
			ambience.breath(particles, ambienceSwitches, here.getX(), here.getY(), heightOf(player), facingOf(player),
				dt, amount);
			caves.spawn(particles, config.caveLife(), ambience, here.getX(), here.getY(), dt, amount);
		});
		guardedDraw(g, () ->
		{
			scenerySwitches.leaves = config.fallingLeaves();
			scenerySwitches.smoke = config.fireSmoke();
			scenerySwitches.mist = config.fountainMist();
			scenerySwitches.spores = config.caveLife() && caves.isUnderground();
			scenerySwitches.torchDust = scenerySwitches.spores;
			scenery.spawn(particles, scenerySwitches, dt, amount);
		});
		guardedDraw(g, () -> particles.update(dt));
		guardedDraw(g, () -> marks.update(dt));
		if (particles.getLive().isEmpty() && marks.getLive().isEmpty())
		{
			return null;
		}
		guardedDraw(g, () -> occlusion.collect(view, plane, here.getSceneX(), here.getSceneY(), scenery.radius()));
		double yaw = cameraAngle(client.getCameraYaw());
		yawCos = Math.cos(yaw);
		yawSin = Math.sin(yaw);
		hereX = here.getX();
		hereY = here.getY();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		for (Marks.Mark mark : marks.getLive())
		{
			guardedDraw(g, () -> drawMark(g, mark));
		}
		for (Particles.Particle p : particles.getLive())
		{
			guardedDraw(g, () -> drawParticle(g, p));
		}
		return null;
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
		if (at == null || occlusion.hides(p.x, p.y, at.getX(), at.getY()))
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
		ripple(g, x, y, (p.age - landed) / Caves.DRIP_RING_SECONDS, rgb, alpha);
	}

	/**
	 * WHAT: Draws one ripple ring lying flat on the ground.
	 * FUNCTION: A ring squashed SHADOW_FLAT as tall that grows from SPLASH_RING_START by SPLASH_RING_GROW pixels as it
	 * fades from SPLASH_RING_ALPHA to nothing over its time.
	 * WHY: Keeps drawDrip() short.
	 * PRE: Client thread, while rendering; (x, y) is its middle in g's current space; time is 0 to 1 through the
	 * ring's life (clamped).
	 * POST: The ring is drawn; g's stroke and colour are changed.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void ripple(Graphics2D g, double x, double y, double time, int rgb, double alpha)
	{
		double ring = Motion.clamp(time);
		double radius = SPLASH_RING_START + SPLASH_RING_GROW * Motion.easeOut(ring);
		double tall = radius * SHADOW_FLAT;
		g.setStroke(new BasicStroke(DRIP_LINE));
		g.setColor(colour(rgb, alpha * SPLASH_RING_ALPHA * (1 - ring)));
		g.draw(new Ellipse2D.Double(x - radius, y - tall, radius * 2, tall * 2));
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
	 * FUNCTION: False for the puffs (already sized in local units) and wisps (drawn between two projected spots);
	 * true for everything else. Kinds that answer false are drawn at their projected spot, unscaled, so don't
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
				return false;
			default:
				return true;
		}
	}

	/**
	 * WHAT: How much a particle fades near the edge of the Particle range.
	 * FUNCTION: For things spread around you (flakes, wisps, motes, butterflies, drips and bats), takes its distance
	 * from you along x or y, whichever is further, as a part of Ambience.spawnArea(), and passes it to
	 * edgeFade(double). Other kinds don't fade.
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
			{
				double away = Math.max(Math.abs(p.x - hereX), Math.abs(p.y - hereY));
				return edgeFade(away / ambience.spawnArea());
			}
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
