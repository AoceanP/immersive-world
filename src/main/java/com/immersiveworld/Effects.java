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

/**
 * WHAT: The recipe for what each kind of ground does when someone steps on it or arrives on it.
 * FUNCTION: Static methods that add particles and marks:
 * 1. step(): a footstep's puff for the ground, plus a footprint in snow or sand;
 * 2. arrival(): a wider ring of the same, for appearing somewhere new;
 * 3. shoreRipple(): a ripple on water beside you.
 * Every colour and count is a named constant.
 * WHY: Keeping the recipes apart from the client means they're easy to tune and test, and the same recipe serves
 * you, other players and NPCs (theirs are just smaller).
 * PRE: Client thread; positions are local units.
 * POST: Particles and marks are added.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class Effects
{
	// Colours, as 0xRRGGBB.
	/** Sand dust and grains. */
	static final int SAND_DUST = 0xE3CB91;
	/** Dirt dust and grains. */
	static final int DIRT_DUST = 0x9C7652;
	/** Snow powder. */
	static final int SNOW_POWDER = 0xF4F8FF;
	/** Stone grit and dust. */
	static final int STONE_GRIT = 0xA9A9B2;
	/** Wood dust, pale like sawdust. */
	static final int WOOD_DUST = 0xD2B48A;
	/** Grass flecks. */
	static final int GRASS_FLECK = 0x5DBB47;
	/** Grass arrival dust: a pale green-brown, like dry earth under grass. */
	static final int GRASS_DUST = 0xB4BE86;
	/** Splash droplets. */
	static final int SPLASH_COLOUR = 0xD8EEFF;
	/** Ripple rings. */
	static final int RIPPLE_RING = 0xE6F4FF;
	/** Footprints in snow: a cool shadow. */
	static final int SNOW_PRINT = 0x8E9CB4;
	/** Footprints in sand: a darker tan. */
	static final int SAND_PRINT = 0x9C7A43;

	// Step counts.
	/** A running step kicks up this many times the walking counts. */
	static final double RUN_MORE = 1.8;
	/** Grass flecks one walking step throws up. */
	static final int GRASS_FLECKS = 3;
	/** Dust puffs and grains one walking step on sand throws up. */
	static final int SAND_DUSTS = 2;
	static final int SAND_GRAINS = 3;
	/** Dust puffs and grains one walking step on dirt throws up. */
	static final int DIRT_DUSTS = 2;
	static final int DIRT_GRAINS = 2;
	/** Powder puffs one walking step on snow throws up. */
	static final int SNOW_POWDERS = 4;
	/** Bits of grit one walking step on stone throws up. */
	static final int STONE_GRITS = 1;
	/** Sawdust puffs one running step on wood throws up (walking makes none). */
	static final int WOOD_DUSTS = 1;
	/** Droplets one walking step in water throws up. */
	static final int SPLASH_DROPLETS = 4;

	// Arrivals.
	/** Puffs in an arrival ring. */
	static final int ARRIVAL_DUSTS = 14;
	/** Bits of the ground an arrival throws up beside the ring. */
	static final int ARRIVAL_BITS = 8;
	/** Droplets an arrival in water throws up. */
	static final int ARRIVAL_DROPLETS = 10;
	/** Ripples an arrival on water starts. */
	static final int ARRIVAL_RIPPLES = 2;
	/** How far from the arrival spot each ripple may start, either way on each axis, in local units. */
	static final double RIPPLE_SPREAD = 40;
	/** How fast the arrival ring rolls out, in local units per second. */
	static final double RING_SLOW = 110;
	static final double RING_FAST = 150;
	/** How fast the ring's puffs rise, in local units per second. */
	static final double RING_RISE_LOW = 6;
	static final double RING_RISE_HIGH = 18;
	/** How long each ring puff lasts, in seconds. */
	static final double RING_SHORT = 0.6;
	static final double RING_LONG = 0.9;
	/** How far a ring puff may stray from its even spot, in radians. */
	static final double RING_JITTER = 0.3;
	/** How high the ring starts, in local units, so it begins just off the ground. */
	static final double RING_LIFT = 6;
	/** Ring puff radius, in local units: dust for most ground, powder for snow. */
	static final float RING_DUST_SIZE = 18f;
	static final float RING_POWDER_SIZE = 12f;

	// Footprints.
	/** How far each foot sits from the middle, in local units. */
	static final double FOOT_OFFSET = 13;
	/** How dark a fresh footprint is: snow keeps them crisper than sand. */
	static final double SNOW_PRINT_STRENGTH = 0.55;
	static final double SAND_PRINT_STRENGTH = 0.4;
	/** How bright a footstep ripple starts. */
	static final double STEP_RIPPLE_STRENGTH = 0.8;
	/** How bright a shore ripple starts: softer, since it's beside you. */
	static final double SHORE_RIPPLE_STRENGTH = 0.55;
	/** A quarter turn, in radians, to put feet beside the heading. */
	static final double QUARTER_TURN = Math.PI / 2;

	/**
	 * WHAT: Not used; Effects only has static recipes.
	 * FUNCTION: Private, so it can't be made.
	 * WHY: A helper class shouldn't have instances.
	 * PRE: None.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	private Effects()
	{
	}

	/**
	 * WHAT: One footstep on the given ground.
	 * FUNCTION: Works out where the foot lands (FOOT_OFFSET to the left or right of the heading), then:
	 * - GRASS: flecks hop up;
	 * - SAND: a dust puff and grains, and a footprint;
	 * - DIRT: a dust puff and grains;
	 * - SNOW: powder, and a footprint;
	 * - STONE: a speck of grit;
	 * - WOOD: a little sawdust, only when running;
	 * - WATER: droplets and a ripple;
	 * - LAVA and NONE: nothing.
	 * Running multiplies the counts by RUN_MORE (wood has one count, running only). With puffs off, only the
	 * footprint and ripple are left.
	 * WHY: This is the main effect: each ground answers a step in its own way.
	 * PRE: Client thread. amount is the Particle density (1 is normal); printSeconds is how long footprints last, or 0
	 * for none; puffs says whether particles are on.
	 * POST: Particles and maybe a mark are added.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if any object argument is null; IllegalArgumentException if amount isn't above 0.
	 */
	static void step(Particles particles, Marks marks, Surface.Kind ground, Walker.Step step, double amount,
		double printSeconds, boolean puffs)
	{
		Checks.notNull(particles, "particles");
		Checks.notNull(marks, "marks");
		Checks.notNull(ground, "ground");
		Checks.notNull(step, "step");
		Checks.above(amount, 0, "amount");
		double side = step.left ? 1 : -1;
		double x = step.x + Math.cos(step.heading + QUARTER_TURN) * FOOT_OFFSET * side;
		double y = step.y + Math.sin(step.heading + QUARTER_TURN) * FOOT_OFFSET * side;
		if (!puffs)
		{
			marksOnly(marks, ground, x, y, step.heading, printSeconds);
			return;
		}
		double more = step.running ? amount * RUN_MORE : amount;
		switch (ground)
		{
			case GRASS:
				particles.burst(Particles.Kind.FLECK, x, y, 0, GRASS_FLECKS, more, GRASS_FLECK);
				break;
			case SAND:
				particles.burst(Particles.Kind.DUST, x, y, 0, SAND_DUSTS, more, SAND_DUST);
				particles.burst(Particles.Kind.GRAIN, x, y, 0, SAND_GRAINS, more, SAND_DUST);
				print(marks, x, y, step.heading, printSeconds, SAND_PRINT, SAND_PRINT_STRENGTH);
				break;
			case DIRT:
				particles.burst(Particles.Kind.DUST, x, y, 0, DIRT_DUSTS, more, DIRT_DUST);
				particles.burst(Particles.Kind.GRAIN, x, y, 0, DIRT_GRAINS, more, DIRT_DUST);
				break;
			case SNOW:
				particles.burst(Particles.Kind.POWDER, x, y, 0, SNOW_POWDERS, more, SNOW_POWDER);
				print(marks, x, y, step.heading, printSeconds, SNOW_PRINT, SNOW_PRINT_STRENGTH);
				break;
			case STONE:
				particles.burst(Particles.Kind.GRIT, x, y, 0, STONE_GRITS, more, STONE_GRIT);
				break;
			case WOOD:
				if (step.running)
				{
					particles.burst(Particles.Kind.DUST, x, y, 0, WOOD_DUSTS, amount, WOOD_DUST);
				}
				break;
			case WATER:
				particles.burst(Particles.Kind.DROPLET, x, y, 0, SPLASH_DROPLETS, more, SPLASH_COLOUR);
				marks.ripple(x, y, RIPPLE_RING, STEP_RIPPLE_STRENGTH);
				break;
			default:
				// Lava can't be walked on, and NONE (carpet, unknown floors) stays quiet.
				break;
		}
	}

	/**
	 * WHAT: The marks a step leaves when puffs are off.
	 * FUNCTION: A footprint in sand or snow, a ripple on water, nothing elsewhere.
	 * WHY: Footprints and ripples have their own switches, so they stay when puffs are turned off.
	 * PRE: Client thread.
	 * POST: Maybe one mark is added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void marksOnly(Marks marks, Surface.Kind ground, double x, double y, double heading,
		double printSeconds)
	{
		if (ground == Surface.Kind.SAND)
		{
			print(marks, x, y, heading, printSeconds, SAND_PRINT, SAND_PRINT_STRENGTH);
		}
		else if (ground == Surface.Kind.SNOW)
		{
			print(marks, x, y, heading, printSeconds, SNOW_PRINT, SNOW_PRINT_STRENGTH);
		}
		else if (ground == Surface.Kind.WATER)
		{
			marks.ripple(x, y, RIPPLE_RING, STEP_RIPPLE_STRENGTH);
		}
	}

	/**
	 * WHAT: Presses a footprint, if footprints are on.
	 * FUNCTION: Adds one when printSeconds is above 0.
	 * WHY: Keeps step() to one line per print.
	 * PRE: Client thread.
	 * POST: Maybe one footprint is added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void print(Marks marks, double x, double y, double heading, double printSeconds, int rgb,
		double strength)
	{
		if (printSeconds > 0)
		{
			marks.footprint(x, y, heading, printSeconds, rgb, strength);
		}
	}

	/**
	 * WHAT: Appearing somewhere new, like after a teleport.
	 * FUNCTION: A ring of the ground's dust rolls out from the spot, with bits of the ground thrown up:
	 * - GRASS: pale dust and flecks;
	 * - SAND and DIRT: dust and grains;
	 * - SNOW: a big puff of powder;
	 * - STONE: grey dust with grit;
	 * - WOOD: pale dust;
	 * - WATER: droplets and two ripples;
	 * - LAVA and NONE: nothing.
	 * WHY: Teleports are a moment; the ground should notice you landing.
	 * PRE: Client thread. amount is the Particle density.
	 * POST: Particles and maybe marks are added.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if any object argument is null; IllegalArgumentException if amount isn't above 0.
	 */
	static void arrival(Particles particles, Marks marks, Surface.Kind ground, double x, double y, double amount)
	{
		Checks.notNull(particles, "particles");
		Checks.notNull(marks, "marks");
		Checks.above(amount, 0, "amount");
		switch (Checks.notNull(ground, "ground"))
		{
			case GRASS:
				ring(particles, Particles.Kind.DUST, x, y, amount, GRASS_DUST);
				particles.burst(Particles.Kind.FLECK, x, y, 0, ARRIVAL_BITS, amount, GRASS_FLECK);
				break;
			case SAND:
				ring(particles, Particles.Kind.DUST, x, y, amount, SAND_DUST);
				particles.burst(Particles.Kind.GRAIN, x, y, 0, ARRIVAL_BITS, amount, SAND_DUST);
				break;
			case DIRT:
				ring(particles, Particles.Kind.DUST, x, y, amount, DIRT_DUST);
				particles.burst(Particles.Kind.GRAIN, x, y, 0, ARRIVAL_BITS, amount, DIRT_DUST);
				break;
			case SNOW:
				ring(particles, Particles.Kind.POWDER, x, y, amount, SNOW_POWDER);
				particles.burst(Particles.Kind.POWDER, x, y, 0, ARRIVAL_BITS, amount, SNOW_POWDER);
				break;
			case STONE:
				ring(particles, Particles.Kind.DUST, x, y, amount, STONE_GRIT);
				particles.burst(Particles.Kind.GRIT, x, y, 0, ARRIVAL_BITS, amount, STONE_GRIT);
				break;
			case WOOD:
				ring(particles, Particles.Kind.DUST, x, y, amount, WOOD_DUST);
				break;
			case WATER:
				particles.burst(Particles.Kind.DROPLET, x, y, 0, ARRIVAL_DROPLETS, amount, SPLASH_COLOUR);
				for (int i = 0; i < ARRIVAL_RIPPLES; i++)
				{
					marks.ripple(x + particles.between(-RIPPLE_SPREAD, RIPPLE_SPREAD),
						y + particles.between(-RIPPLE_SPREAD, RIPPLE_SPREAD), RIPPLE_RING, STEP_RIPPLE_STRENGTH);
				}
				break;
			default:
				break;
		}
	}

	/**
	 * WHAT: The ring of an arrival: puffs rolling out evenly from one spot.
	 * FUNCTION: Spaces ARRIVAL_DUSTS puffs (scaled by amount) evenly round a circle, nudges each by up to
	 * RING_JITTER, and sends it outward at RING_SLOW to RING_FAST while it rises a little and fades.
	 * WHY: burst() throws puffs in random directions at step speed, which makes a blob; a landing reads as a ring.
	 * PRE: Client thread. kind is DUST or POWDER; amount is the Particle density.
	 * POST: Up to ARRIVAL_DUSTS * amount puffs are added, fewer if the cap is hit.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void ring(Particles particles, Particles.Kind kind, double x, double y, double amount, int rgb)
	{
		float size = kind == Particles.Kind.POWDER ? RING_POWDER_SIZE : RING_DUST_SIZE;
		int count = (int) Math.round(ARRIVAL_DUSTS * amount);
		for (int i = 0; i < count; i++)
		{
			double angle = Particles.FULL_CIRCLE * i / count + particles.between(-RING_JITTER, RING_JITTER);
			double speed = particles.between(RING_SLOW, RING_FAST);
			particles.drift(kind, x, y, RING_LIFT, Math.cos(angle) * speed, Math.sin(angle) * speed,
				particles.between(RING_RISE_LOW, RING_RISE_HIGH), particles.between(RING_SHORT, RING_LONG), size, rgb);
		}
	}

	/**
	 * WHAT: A soft ripple on water beside you.
	 * FUNCTION: Starts a ripple at the spot, softer than a footstep's.
	 * WHY: Walking along a shore, the water seems to stir as you pass.
	 * PRE: Client thread.
	 * POST: One ripple is added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	static void shoreRipple(Marks marks, double x, double y)
	{
		marks.ripple(x, y, RIPPLE_RING, SHORE_RIPPLE_STRENGTH);
	}
}
