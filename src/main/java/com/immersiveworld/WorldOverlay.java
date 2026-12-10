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
import java.awt.Graphics2D;
import java.awt.Paint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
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
 * 2. lets Footsteps play this frame's steps, Ambience add this frame's weather and breath, and Scenery add its
 *    leaves, smoke and mist;
 * 3. moves the particles and ages the marks;
 * 4. gathers the walls and objects nearby (Occlusion), then lays each mark flat on the ground in perspective and
 *    draws each particle in its kind's style, skipping anything hidden behind a wall or object.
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
	/** A whole 100 percent; the Effect size is divided by it to get a scale, so 100% is 1. */
	private static final double FULL_PERCENT = 100.0;
	/** Fully solid, as an alpha from 0 to 255. */
	private static final int OPAQUE_ALPHA = 255;
	/** Bit offsets of red and green in 0xRRGGBB. */
	private static final int RED_SHIFT = 16;
	private static final int GREEN_SHIFT = 8;
	/** Keeps one 8-bit colour channel. */
	private static final int CHANNEL_MASK = 0xFF;
	/** Where a soft light goes from its centre colour to clear. */
	private static final float[] CENTRE_TO_EDGE =
	{
		0f, 1f
	};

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
	/** How solid dust (and an ember's glow) and powder are at their strongest. */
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
	/** A wisp's streak length, as seconds of its own travel. */
	private static final double WISP_TAIL_SECONDS = 0.3;
	/** A wisp's line width in pixels, and how solid it is at its strongest. */
	private static final float WISP_LINE = 1.6f;
	private static final double WISP_ALPHA = 0.55;
	/** A mote's halo and core radius, in pixels. */
	private static final double MOTE_GLOW_RADIUS = 4;
	private static final double MOTE_CORE_RADIUS = 1.2;
	/** An ember's glow radius, as times its size. */
	private static final double EMBER_GLOW = 3;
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
	/** A leaf's width at its widest, as a part of its half-length, and its thinnest, in pixels. */
	private static final double LEAF_WIDTH = 0.55;
	private static final double LEAF_MIN_WIDTH = 0.6;
	/** A smoke puff starts at this fraction of its radius and grows by this further fraction, and how solid it is. */
	private static final double SMOKE_START = 0.4;
	private static final double SMOKE_GROW = 1.2;
	private static final double SMOKE_ALPHA = 0.42;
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
	/** RuneLite's angle unit: 2048 make a full turn, so one is this many radians. */
	private static final double ORIENTATION_UNIT = Math.PI / 1024;
	/** How tall you are when the game doesn't say, in local units. */
	private static final int DEFAULT_HEIGHT = 200;

	private final Client client;
	private final ImmersiveWorldConfig config;
	private final Footsteps footsteps;
	private final Ambience ambience;
	private final Scenery scenery;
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
		Scenery scenery)
	{
		this.client = client;
		this.config = config;
		this.footsteps = footsteps;
		this.ambience = ambience;
		this.scenery = scenery;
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
	 * 2. Plays footsteps, then spawns ambience, breath and scenery around you (around your boat when sailing).
	 * 3. Moves particles and ages marks.
	 * 4. Gathers the walls and objects nearby (Occlusion), then draws marks, then particles, each through
	 *    guardedDraw(); anything behind a wall or object is skipped.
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
		});
		guardedDraw(g, () ->
		{
			scenerySwitches.leaves = config.fallingLeaves();
			scenerySwitches.smoke = config.fireSmoke();
			scenerySwitches.mist = config.fountainMist();
			scenery.spawn(particles, scenerySwitches, dt, amount);
		});
		guardedDraw(g, () -> particles.update(dt));
		guardedDraw(g, () -> marks.update(dt));
		if (particles.getLive().isEmpty() && marks.getLive().isEmpty())
		{
			return null;
		}
		guardedDraw(g, () -> occlusion.collect(view, plane, here.getSceneX(), here.getSceneY()));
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
	 * WHAT: A soft round light or puff: solid at the centre, clear at radius r.
	 * FUNCTION: Fills circle(x, y, r) with a radial gradient from centre to clear.
	 * WHY: Dust, powder, smoke, mist, breath, motes, ember glows and fireflies are all soft.
	 * PRE: Client thread, while rendering. r is more than 0.
	 * POST: The puff is drawn; g's paint is left changed (guardedDraw() puts it back).
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void soft(Graphics2D g, double x, double y, double r, Color centre)
	{
		Color clear = new Color(centre.getRed(), centre.getGreen(), centre.getBlue(), 0);
		Color[] colours =
		{
			centre, clear
		};
		g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) r, CENTRE_TO_EDGE, colours));
		g.fill(circle(x, y, r));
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
	 * FUNCTION: Projects it, works out its fade, then:
	 * - DUST and POWDER: a soft puff that grows, sized in local units so it shrinks with distance;
	 * - FLECK: a short tumbling blade;
	 * - GRAIN, GRIT and DROPLET: a small dot;
	 * - FLAKE: a white dot that sways as it falls;
	 * - WISP: a faint streak along its travel;
	 * - MOTE: a soft breathing light;
	 * - EMBER: a flickering spark with a glow;
	 * - GLINT: a four-point twinkle;
	 * - SMOKE, MIST and BREATH: soft puffs that grow as they fade;
	 * - LEAF: a swaying oval that spins and flips as it falls;
	 * - BUTTERFLY: two flapping wings and a body, bobbing as it flies;
	 * - FIREFLY: a blinking glow.
	 * A particle behind a wall or object isn't drawn.
	 * WHY: Each kind has its own look, so snow never looks like dust.
	 * PRE: Client thread, while rendering, after Occlusion.collect() this frame.
	 * POST: The particle is drawn, unless it's hidden.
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
		double life = p.progress();
		double alpha = fade(life);
		double x = at.getX();
		double y = at.getY();
		switch (p.kind)
		{
			case DUST:
			case POWDER:
			{
				double strength = p.kind == Particles.Kind.DUST ? DUST_ALPHA : POWDER_ALPHA;
				puff(g, p, x, y, DUST_START, DUST_GROW * Motion.easeOut(life), strength * alpha);
				break;
			}
			case SMOKE:
				puff(g, p, x, y, SMOKE_START, SMOKE_GROW * Motion.easeOut(life), SMOKE_ALPHA * alpha);
				break;
			case MIST:
				puff(g, p, x, y, MIST_START, MIST_GROW * life, MIST_ALPHA * swell(life));
				break;
			case BREATH:
				puff(g, p, x, y, BREATH_START, BREATH_GROW * Motion.easeOut(life), BREATH_ALPHA * alpha);
				break;
			case LEAF:
			{
				double sway = LEAF_SWAY_PIXELS * Math.sin(p.age * LEAF_SWAY_SPEED + p.phase);
				double width = Math.max(LEAF_MIN_WIDTH,
					p.size * LEAF_WIDTH * Math.abs(Math.cos(p.age * LEAF_FLIP + p.phase)));
				AffineTransform before = g.getTransform();
				g.translate(x + sway, y);
				g.rotate(p.age * LEAF_SPIN + p.phase);
				g.setColor(colour(p.rgb, alpha));
				g.fill(new Ellipse2D.Double(-p.size, -width / 2, p.size * 2, width));
				g.setTransform(before);
				break;
			}
			case BUTTERFLY:
			{
				double flap = FLAP_LOW + (1 - FLAP_LOW) * Math.abs(Math.sin(p.age * FLAP_SPEED + p.phase));
				double wing = p.size * flap;
				double height = p.size * WING_HEIGHT;
				double by = y + BOB_PIXELS * Math.sin(p.age * BOB_SPEED + p.phase);
				g.setColor(colour(p.rgb, alpha));
				g.fill(new Ellipse2D.Double(x - wing, by - height / 2, wing, height));
				g.fill(new Ellipse2D.Double(x, by - height / 2, wing, height));
				g.setColor(colour(BODY_COLOUR, alpha));
				g.fill(circle(x, by, BODY_RADIUS));
				break;
			}
			case FIREFLY:
			{
				double blink = Math.max(0, Math.sin(p.age * BLINK_SPEED + p.phase));
				double glow = blink * blink * alpha;
				soft(g, x, y, p.size * FIREFLY_GLOW, colour(p.rgb, glow * FIREFLY_GLOW_ALPHA));
				g.setColor(colour(p.rgb, glow));
				g.fill(circle(x, y, p.size));
				break;
			}
			case FLECK:
			{
				double angle = p.spin * p.age;
				double dx = Math.cos(angle) * FLECK_LENGTH / 2;
				double dy = Math.sin(angle) * FLECK_LENGTH / 2;
				g.setStroke(new BasicStroke(FLECK_LINE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.setColor(colour(p.rgb, alpha));
				g.draw(new Line2D.Double(x - dx, y - dy, x + dx, y + dy));
				break;
			}
			case GRAIN:
			case GRIT:
			case DROPLET:
				g.setColor(colour(p.rgb, alpha));
				g.fill(circle(x, y, p.size));
				break;
			case FLAKE:
			{
				double sway = FLAKE_SWAY_PIXELS * Math.sin(p.age * FLAKE_SWAY_SPEED + p.phase);
				g.setColor(colour(p.rgb, alpha));
				g.fill(circle(x + sway, y, p.size));
				break;
			}
			case WISP:
			{
				Point tail = project(p.x - p.vx * WISP_TAIL_SECONDS, p.y - p.vy * WISP_TAIL_SECONDS, p.z);
				if (tail != null)
				{
					g.setStroke(new BasicStroke(WISP_LINE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
					g.setColor(colour(p.rgb, WISP_ALPHA * swell(life)));
					g.draw(new Line2D.Double(tail.getX(), tail.getY(), x, y));
				}
				break;
			}
			case MOTE:
			{
				double glow = swell(life);
				soft(g, x, y, MOTE_GLOW_RADIUS, colour(p.rgb, glow * alpha));
				g.setColor(colour(p.rgb, glow));
				g.fill(circle(x, y, MOTE_CORE_RADIUS));
				break;
			}
			case EMBER:
			{
				double flicker = 1 - EMBER_FLICKER + EMBER_FLICKER * Math.sin(p.age * EMBER_FLICKER_SPEED + p.phase);
				soft(g, x, y, p.size * EMBER_GLOW, colour(p.rgb, flicker * alpha * DUST_ALPHA));
				g.setColor(colour(p.rgb, flicker * alpha));
				g.fill(circle(x, y, p.size));
				break;
			}
			case GLINT:
			{
				double arm = GLINT_MIN_ARM + p.size * swell(life);
				g.setStroke(new BasicStroke(GLINT_LINE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.setColor(colour(p.rgb, swell(life)));
				g.draw(new Line2D.Double(x - arm, y, x + arm, y));
				g.draw(new Line2D.Double(x, y - arm, x, y + arm));
				break;
			}
			default:
				// A kind with no drawing yet: draw nothing rather than guess.
				break;
		}
	}

	/**
	 * WHAT: Draws a soft round puff that grows, like dust, smoke, mist or breath.
	 * FUNCTION: The puff's radius in local units is p.size * (start + grown); projecting a point that far to the
	 * side gives its radius on screen (at least MIN_PUFF_PIXELS), and soft() draws it at the given strength.
	 * WHY: Every puff kind grows the same way and only differs in its numbers.
	 * PRE: Client thread; g and p aren't null; (x, y) is p's spot on screen.
	 * POST: One puff is drawn.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void puff(Graphics2D g, Particles.Particle p, double x, double y, double start, double grown,
		double strength)
	{
		double units = p.size * (start + grown);
		Point edge = project(p.x + units, p.y, p.z);
		double r = edge == null ? MIN_PUFF_PIXELS
			: Math.max(MIN_PUFF_PIXELS, Math.hypot(edge.getX() - x, edge.getY() - y));
		soft(g, x, y, r, colour(p.rgb, strength));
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
