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

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * WHAT: All the little specks the ground throws up, plus the drifting ambience, the living world and still glints.
 * FUNCTION: Footsteps throw up dust, snow powder, grass flecks, grains, grit and splash droplets; ambience adds
 * snowflakes, sand wisps, pollen, embers, glints, mist, dust and breath; the scenery adds leaves, smoke, sparks,
 * spores, torch dust, grave mist and ghostlights; caves add drips, bats and fish; weather adds rain;
 * butterflies, fireflies, ghostlights and bats wander. A particle's life has three steps:
 * 1. burst() throws a handful out from a footstep, drift() sets one floating on its own path, wander() sets one
 *    snaking about, single() places a still one, leaper() sets a fish leaping and swimmer() one swimming;
 * 2. update() moves it a bit every frame and lets gravity pull it down;
 * 3. the overlay draws it, and it's removed once its time is up (or, for drifting ones other than leaves and
 *    drips, once it sinks into the ground; a leaf, drip or raindrop lies there, still, until its time is up).
 * Every burst kind has a named Spray tuning in SPRAY_TABLE, so burst() holds no numbers of its own.
 * WHY: Particles are the cheap, lively part of every effect. They move by real seconds, so they look the same at
 * any frame rate.
 * PRE: x and y are local units (a tile is 128), z is height above the ground, time is in seconds. Only the client
 * thread touches them, so there's no locking.
 * POST: Particles age every frame and disappear when their life ends.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class Particles
{
	/**
	 * The most particles alive at once until setLimit() says otherwise, so busy moments and heavy snow can never
	 * pile up thousands. The Particle quality setting picks the real limit.
	 */
	static final int MAX_PARTICLES = 600;
	/** The longest step update() takes at once, in seconds. */
	static final double MAX_STEP = 0.1;
	/** How much sideways speed a falling particle keeps when it hits the ground. */
	static final double SKID_KEEP = 0.5;
	/** How much sideways speed a leaf, drip or raindrop keeps when it lands: none, so it lies where it fell. */
	static final double LEAF_SKID_KEEP = 0;
	/** The widest random spin a particle gets, in radians per second (from -MAX_SPIN to +MAX_SPIN). */
	static final double MAX_SPIN = 7;
	// Fish: a leaper leaps once and its splash ring follows; a swimmer circles lazily under the surface.
	/** How long a fish's leap takes, in seconds. */
	static final double FISH_LEAP_SECONDS = 0.7;
	/** How far a fish leaps and how high, in local units. */
	static final double FISH_LEAP_DISTANCE = 70;
	static final double FISH_LEAP_HEIGHT = 55;
	/** done * (1 - done) is at most 0.25, halfway through, so four times it tops out at 1. */
	static final double PARABOLA_PEAK = 4;
	/** How far a swimmer circles from its middle, in local units, and how far that wavers in and out. */
	static final double SWIM_RADIUS = 40;
	static final double SWIM_WOBBLE = 12;
	/** How fast a swimmer's circle wavers in and out, in radians per second. */
	static final double SWIM_WOBBLE_SPEED = 0.9;
	/** The slowest and fastest a swimmer goes round, in radians per second (either way round). */
	static final double SWIM_TURN_LOW = 0.35;
	static final double SWIM_TURN_HIGH = 0.7;
	/** A coin toss: a random number from 0 to 1 below this comes up one way. */
	static final double COIN_TOSS = 0.5;
	/** One full circle, in radians: bursts fly out in any direction around it. */
	static final double FULL_CIRCLE = 2 * Math.PI;
	/** The fastest a wandering particle turns, in radians per second (from -MAX_TURN to +MAX_TURN). */
	static final double MAX_TURN = 2.5;
	/** How fast a wanderer changes which way it's turning, in radians per second, so its path snakes. */
	static final double TURN_CHANGE = 0.9;

	/**
	 * WHAT: Every kind of particle.
	 * FUNCTION: The kind decides how it flies (its Spray, for bursts) and how it looks in the overlay. DUST to
	 * DROPLET are footstep bursts (DUST and POWDER also drift in arrival rings); FLAKE, WISP, MOTE, EMBER, LEAF,
	 * SMOKE, MIST, BREATH, DRIP, SPORE, RISE, RAIN and POOL_RAIN (rain landing in water or a puddle) drift;
	 * BUTTERFLY, FIREFLY, BAT and GHOSTLIGHT (a will-o'-wisp at a dead tree) wander on snaking paths; FISH leap (see
	 * leap()) and SWIMMER circle under the water (see swim()); GLINT stays still. LEAF, DRIP, RAIN and POOL_RAIN rest
	 * on the ground when they land, for the rest of their life.
	 * WHY: Effects can just say "a burst of DUST" instead of spelling out every number.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	enum Kind
	{
		DUST, POWDER, FLECK, GRAIN, GRIT, DROPLET, FLAKE, WISP, MOTE, EMBER, GLINT, LEAF, SMOKE, BUTTERFLY, FIREFLY,
		MIST, BREATH, DRIP, BAT, SPORE, FISH, SWIMMER, RISE, GHOSTLIGHT, RAIN, POOL_RAIN
	}

	/**
	 * WHAT: How one kind of particle flies when it's thrown out by burst(). Each setting is a range, the lowest value
	 * plus a random part of the extra, so no two particles look the same.
	 * FUNCTION: Holds the eight numbers: outward speed, upward speed, gravity, life and size.
	 * WHY: Naming every tuning once, in one table, keeps burst() free of numbers and makes each kind easy to adjust.
	 * PRE: Speeds are local units per second, gravity is local units per second per second, life is seconds and
	 * size is how big it's drawn (see the size field). lifeLow is more than 0.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	static final class Spray
	{
		/** How fast it flies outward: at least speedLow, up to speedExtra faster. */
		final double speedLow;
		final double speedExtra;
		/** How fast it shoots upward: at least upLow, up to upExtra more. */
		final double upLow;
		final double upExtra;
		/** How hard it's pulled back down; 0 means it floats. */
		final double gravity;
		/** How long it lives: at least lifeLow seconds, up to lifeExtra longer. */
		final double lifeLow;
		final double lifeExtra;
		/** How big it's drawn: a radius in local units for dust and powder, in pixels for dots, flakes and glints. */
		final float size;

		/**
		 * WHAT: Makes one spray tuning.
		 * FUNCTION: Stores the numbers.
		 * WHY: Each named constant below is one of these.
		 * PRE: See the class.
		 * POST: Not applicable.
		 * RETURN: Nothing (a constructor).
		 * THROWS: Nothing.
		 */
		Spray(double speedLow, double speedExtra, double upLow, double upExtra, double gravity, double lifeLow,
			double lifeExtra, float size)
		{
			this.speedLow = speedLow;
			this.speedExtra = speedExtra;
			this.upLow = upLow;
			this.upExtra = upExtra;
			this.gravity = gravity;
			this.lifeLow = lifeLow;
			this.lifeExtra = lifeExtra;
			this.size = size;
		}
	}

	// Each tuning, in order: outward speed and extra, upward speed and extra, gravity, life and extra, size.
	/** Dust: a soft puff that rolls out low and hangs in the air. Its size is a radius in local units. */
	static final Spray DUST_SPRAY = new Spray(18, 26, 14, 22, 0, 0.7, 0.45, 18f);
	/** Snow powder: kicked up a little, then settles slowly. Its size is a radius in local units. */
	static final Spray POWDER_SPRAY = new Spray(20, 30, 40, 40, 70, 0.8, 0.5, 9f);
	/** Grass flecks: little blades that hop up and fall. */
	static final Spray FLECK_SPRAY = new Spray(25, 35, 90, 60, 520, 0.45, 0.25, 2f);
	/** Grains of sand or dirt: quick hops. */
	static final Spray GRAIN_SPRAY = new Spray(35, 40, 80, 50, 620, 0.35, 0.25, 1.4f);
	/** Stone grit: tiny and low. */
	static final Spray GRIT_SPRAY = new Spray(30, 30, 50, 40, 700, 0.3, 0.2, 1.2f);
	/** Splash droplets: thrown up high, then fall fast. */
	static final Spray DROPLET_SPRAY = new Spray(30, 40, 120, 70, 720, 0.45, 0.3, 2f);

	/**
	 * Each burst kind's tuning. Drifting, wandering and still kinds aren't here:
	 * they're made with drift(), wander() and single().
	 */
	private static final Map<Kind, Spray> SPRAY_TABLE = new EnumMap<>(Kind.class);

	static
	{
		SPRAY_TABLE.put(Kind.DUST, DUST_SPRAY);
		SPRAY_TABLE.put(Kind.POWDER, POWDER_SPRAY);
		SPRAY_TABLE.put(Kind.FLECK, FLECK_SPRAY);
		SPRAY_TABLE.put(Kind.GRAIN, GRAIN_SPRAY);
		SPRAY_TABLE.put(Kind.GRIT, GRIT_SPRAY);
		SPRAY_TABLE.put(Kind.DROPLET, DROPLET_SPRAY);
	}

	/**
	 * WHAT: One particle: its kind, where it is, how fast it's going, its gravity, lifetime, age, spin, sway phase,
	 * size, colour, start spot and variant.
	 * FUNCTION: Plain fields that update() changes every frame.
	 * WHY: Plain fields keep the per-frame update fast, since hundreds can be alive at once.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Not applicable; see each method.
	 */
	static final class Particle
	{
		final Kind kind;
		// Where it is: across the ground (x, y) and height above it (z).
		double x;
		double y;
		double z;
		// How fast it's moving each way, in local units per second. Gravity only changes vz.
		double vx;
		double vy;
		double vz;
		// How hard it's pulled down; 0 means it floats.
		final double gravity;
		// How long it lives, and how long it's been alive, in seconds.
		final double life;
		double age;
		// Its colour as 0xRRGGBB.
		final int rgb;
		// How fast it tumbles (for a wanderer, its top turn rate), where it starts in its sway (radians), and how big
		// it's drawn.
		final double spin;
		final double phase;
		final float size;
		// Where it was made, across the ground; leapers are placed from here so they never stray.
		final double startX;
		final double startY;
		// Whether something hid it when that was last checked, and how old it was then; see WorldOverlay.
		boolean covered;
		double checkedAt = -1;
		// Which variant of its kind it is, such as a fish's species; 0 for most.
		int variant;

		/**
		 * WHAT: Makes a particle that's ready to fly on its own.
		 * FUNCTION: Stores every value given, and the start spot.
		 * WHY: burst(), drift() and single() set the numbers once, then it looks after itself.
		 * PRE: life is more than 0. Speeds are local units per second; gravity is local units per second per second.
		 * POST: A new particle exists at age 0.
		 * RETURN: Nothing (a constructor).
		 * THROWS: NullPointerException if kind is null; IllegalArgumentException if life isn't a number above 0.
		 */
		Particle(Kind kind, double x, double y, double z, double vx, double vy, double vz, double gravity, double life,
			int rgb, double spin, double phase, float size)
		{
			this.kind = Checks.notNull(kind, "kind");
			Checks.above(life, 0, "life");
			this.x = x;
			this.y = y;
			this.z = z;
			this.vx = vx;
			this.vy = vy;
			this.vz = vz;
			this.gravity = gravity;
			this.life = life;
			this.rgb = rgb;
			this.spin = spin;
			this.phase = phase;
			this.size = size;
			this.startX = x;
			this.startY = y;
		}

		/**
		 * WHAT: How far through its life it is, from 0 (just born) to 1 (about to vanish).
		 * FUNCTION: age / life, clamped.
		 * WHY: The overlay fades and grows particles by this.
		 * PRE: None.
		 * POST: Nothing changes.
		 * RETURN: age divided by life, kept between 0 and 1
		 * THROWS: Nothing.
		 */
		double progress()
		{
			return Motion.clamp(age / life);
		}
	}

	private final List<Particle> live = new ArrayList<>();
	private final Random random;
	/** The most particles alive at once right now. */
	private int limit = MAX_PARTICLES;

	/**
	 * WHAT: Makes an empty particle system with its own dice.
	 * FUNCTION: Seeds the random numbers.
	 * WHY: A fixed seed means tests get the same spray every time.
	 * PRE: seed is any number.
	 * POST: No particles yet.
	 * RETURN: Nothing (a constructor).
	 * THROWS: Nothing.
	 */
	Particles(long seed)
	{
		random = new Random(seed);
	}

	/**
	 * WHAT: The particles alive right now.
	 * FUNCTION: Returns the list.
	 * WHY: The overlay draws from this list, and tests check it.
	 * PRE: Client thread.
	 * POST: Nothing changes.
	 * RETURN: the live list itself (not a copy), so only read it
	 * THROWS: Nothing.
	 */
	List<Particle> getLive()
	{
		return live;
	}

	/**
	 * WHAT: Whether there's room for another particle.
	 * FUNCTION: Compares the count with the limit.
	 * WHY: burst() and drift() check this before adding, so the screen never holds more than the limit.
	 * PRE: Client thread.
	 * POST: Nothing changes.
	 * RETURN: true when one more fits
	 * THROWS: Nothing.
	 */
	boolean hasRoom()
	{
		return live.size() < limit;
	}

	/**
	 * WHAT: Sets the most particles alive at once.
	 * FUNCTION: Stores the limit. Particles already over a lower limit aren't removed; they just aren't replaced.
	 * WHY: The Particle quality setting trades looks for speed.
	 * PRE: Client thread.
	 * POST: hasRoom() uses the new limit.
	 * RETURN: Nothing.
	 * THROWS: IllegalArgumentException if most is less than 1.
	 */
	void setLimit(int most)
	{
		limit = Checks.atLeast(most, 1, "most");
	}

	/**
	 * WHAT: The most particles alive at once right now.
	 * FUNCTION: Returns the limit.
	 * WHY: Ambience and scenery keep their share of it, leaving room for footsteps.
	 * PRE: Client thread.
	 * POST: Nothing changes.
	 * RETURN: the limit
	 * THROWS: Nothing.
	 */
	int getLimit()
	{
		return limit;
	}

	/**
	 * WHAT: The spray tuning for a kind, or null for the drifting and still kinds.
	 * FUNCTION: Looks the kind up in SPRAY_TABLE.
	 * WHY: Lets burst() refuse kinds that can't be sprayed, and lets tests check every burst kind has a tuning.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the tuning, or null
	 * THROWS: Nothing.
	 */
	static Spray sprayFor(Kind kind)
	{
		return kind == null ? null : SPRAY_TABLE.get(kind);
	}

	/**
	 * WHAT: Moves every particle on by dt seconds and removes the ones whose time is up.
	 * FUNCTION: Using one iterator, so removing is safe:
	 * 1. the step is capped at MAX_STEP, so a frozen or minimised client doesn't fling everything away;
	 * 2. each particle ages, and is removed if its life is over;
	 * 3. a FISH or SWIMMER is placed by its age from its start spot (leap(), swim()), and nothing more happens to it;
	 * 4. gravity slows its rise (or speeds its fall);
	 * 5. a wanderer (butterfly, firefly, ghostlight or bat) turns by its spin, swinging from one way to the other,
	 *    and then every particle moves by its speed;
	 * 6. if something falling hits the ground, it stops there and skids a little; a leaf, drip or raindrop stops
	 *    dead and lies there; any other floating one sinking into the ground (a snowflake landing) is removed.
	 * WHY: Called once a frame, using real time, so motion is smooth at any frame rate.
	 * PRE: Client thread. dt is 0 or more; anything else is treated as 0.
	 * POST: Particles have moved and aged; dead ones are gone.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void update(double dt)
	{
		double step = dt > 0 ? Math.min(dt, MAX_STEP) : 0;
		Iterator<Particle> it = live.iterator();
		while (it.hasNext())
		{
			Particle p = it.next();
			p.age += step;
			if (p.age >= p.life)
			{
				it.remove();
				continue;
			}
			if (leaps(p.kind))
			{
				leap(p);
				continue;
			}
			if (swims(p.kind))
			{
				swim(p);
				continue;
			}
			p.vz -= p.gravity * step;
			if (wanders(p.kind))
			{
				double turn = p.spin * Math.sin(p.age * TURN_CHANGE + p.phase) * step;
				double cos = Math.cos(turn);
				double sin = Math.sin(turn);
				double vx = p.vx * cos - p.vy * sin;
				p.vy = p.vx * sin + p.vy * cos;
				p.vx = vx;
			}
			p.x += p.vx * step;
			p.y += p.vy * step;
			p.z += p.vz * step;
			if (p.z < 0)
			{
				if (p.gravity <= 0 && !rests(p.kind))
				{
					// A floating particle sinking into the ground has landed; a leaf, drip or raindrop stays there.
					it.remove();
					continue;
				}
				// Things that fall stop on the ground and slide a little.
				p.z = 0;
				p.vz = 0;
				double keep = rests(p.kind) ? LEAF_SKID_KEEP : SKID_KEEP;
				p.vx *= keep;
				p.vy *= keep;
			}
		}
	}

	/**
	 * WHAT: Removes every particle at once.
	 * FUNCTION: Empties the list.
	 * WHY: For logging out, hopping or a new area, where old positions no longer mean anything.
	 * PRE: Client thread.
	 * POST: No particles are left.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void clear()
	{
		live.clear();
	}

	/**
	 * WHAT: A random number between low and high.
	 * FUNCTION: low + random.nextDouble() * (high - low), using the same seeded random as every burst.
	 * WHY: Spreads particles about so no two look the same.
	 * PRE: None.
	 * POST: The random sequence moves on.
	 * RETURN: the number
	 * THROWS: Nothing.
	 */
	double between(double low, double high)
	{
		return low + random.nextDouble() * (high - low);
	}

	/**
	 * WHAT: Throws a handful of particles out from one spot, like dust from a footstep.
	 * FUNCTION: For each particle it picks a random direction around FULL_CIRCLE, then reads the kind's Spray: a
	 * speed, upward speed and life somewhere in each range, plus its gravity and size. The count is n scaled by
	 * amount, rounded, and stops at the limit.
	 * WHY: One call per footstep gives a natural-looking spray, and every kind's tuning lives in its named Spray.
	 * PRE: Client thread. n is the count at normal size; amount scales it (the Particle density); rgb is 0xRRGGBB.
	 * POST: New particles are added, up to the limit.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if kind is null or has no Spray (drifting and still kinds have their own
	 * methods); IllegalArgumentException if n is negative or amount isn't a number above 0.
	 */
	void burst(Kind kind, double x, double y, double z, int n, double amount, int rgb)
	{
		Checks.atLeast(n, 0, "n");
		Checks.above(amount, 0, "amount");
		Spray spray = Checks.notNull(sprayFor(Checks.notNull(kind, "kind")),
			kind + " spray (drifting and still kinds use drift() or single())");
		int count = (int) Math.round(n * amount);
		for (int i = 0; i < count && hasRoom(); i++)
		{
			double angle = between(0, FULL_CIRCLE);
			double speed = between(spray.speedLow, spray.speedLow + spray.speedExtra);
			double up = between(spray.upLow, spray.upLow + spray.upExtra);
			double life = between(spray.lifeLow, spray.lifeLow + spray.lifeExtra);
			live.add(new Particle(kind, x, y, z, Math.cos(angle) * speed, Math.sin(angle) * speed, up, spray.gravity,
				life, rgb, between(-MAX_SPIN, MAX_SPIN), between(0, FULL_CIRCLE), spray.size));
		}
	}

	/**
	 * WHAT: Sets one particle floating on its own steady path, like a snowflake or an ember.
	 * FUNCTION: Builds a Particle with the given speed, no gravity and a random sway phase, and adds it.
	 * WHY: Ambience particles and arrival rings move steadily rather than bursting out at random.
	 * PRE: Client thread. Speeds are local units per second; life is in seconds; size is how big it's drawn.
	 * POST: One particle is added, unless the cap is hit.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if kind is null; IllegalArgumentException if life isn't a number above 0.
	 */
	void drift(Kind kind, double x, double y, double z, double vx, double vy, double vz, double life, float size,
		int rgb)
	{
		if (!hasRoom())
		{
			return;
		}
		live.add(new Particle(kind, x, y, z, vx, vy, vz, 0, life, rgb, 0, between(0, FULL_CIRCLE), size));
	}

	/**
	 * WHAT: Sets one particle wandering, like a butterfly or a firefly.
	 * FUNCTION: Builds a Particle heading off at speed in the given direction, with a random turn rate of up to
	 * MAX_TURN either way; update() then swings its turning back and forth so its path snakes about.
	 * WHY: Living things don't fly in straight lines.
	 * PRE: Client thread. speed is local units per second; heading is radians; life is in seconds.
	 * POST: One particle is added, unless the cap is hit.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if kind is null; IllegalArgumentException if life isn't a number above 0.
	 */
	void wander(Kind kind, double x, double y, double z, double speed, double heading, double life, float size,
		int rgb)
	{
		if (!hasRoom())
		{
			return;
		}
		live.add(new Particle(kind, x, y, z, Math.cos(heading) * speed, Math.sin(heading) * speed, 0, 0, life, rgb,
			between(-MAX_TURN, MAX_TURN), between(0, FULL_CIRCLE), size));
	}

	/**
	 * WHAT: Sets one fish leaping from a spot.
	 * FUNCTION: Builds a still Particle whose phase is its heading and notes its variant (its species); update()
	 * then places it with leap().
	 * WHY: Fish move on fixed arcs from where they start, not on a speed, so they stay in their pool.
	 * PRE: Client thread. heading is radians; life is in seconds; variant is 0 or more.
	 * POST: One particle is added, unless the cap is hit.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if kind is null; IllegalArgumentException if life isn't a number above 0 or
	 * variant is below 0.
	 */
	void leaper(Kind kind, double x, double y, double heading, double life, float size, int rgb, int variant)
	{
		if (!hasRoom())
		{
			return;
		}
		Checks.atLeast(variant, 0, "variant");
		Particle p = new Particle(kind, x, y, 0, 0, 0, 0, 0, life, rgb, 0, heading, size);
		p.variant = variant;
		live.add(p);
	}

	/**
	 * WHAT: Sets one fish swimming in circles under the water around a spot.
	 * FUNCTION: Builds a SWIMMER whose spin is how fast it goes round (SWIM_TURN_LOW to SWIM_TURN_HIGH, either way
	 * at random) and whose phase is where on the circle it starts, and places it at once with swim(), as update()
	 * does every frame after.
	 * WHY: A pool with fish moving under the surface looks alive between leaps.
	 * PRE: Client thread. (x, y) is the middle of its circle; life is in seconds; variant is 0 or more.
	 * POST: One particle is added, unless the cap is hit.
	 * RETURN: Nothing.
	 * THROWS: IllegalArgumentException if life isn't a number above 0 or variant is below 0.
	 */
	void swimmer(double x, double y, double life, float size, int rgb, int variant)
	{
		if (!hasRoom())
		{
			return;
		}
		Checks.atLeast(variant, 0, "variant");
		double turn = between(SWIM_TURN_LOW, SWIM_TURN_HIGH) * (between(0, 1) < COIN_TOSS ? -1 : 1);
		Particle p = new Particle(Kind.SWIMMER, x, y, 0, 0, 0, 0, 0, life, rgb, turn, between(0, FULL_CIRCLE), size);
		p.variant = variant;
		swim(p);
		live.add(p);
	}

	/**
	 * WHAT: Whether a kind swims in circles under the water.
	 * FUNCTION: True for SWIMMER.
	 * WHY: update() places these with swim() instead of moving them by their speed.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true for swimming fish
	 * THROWS: Nothing.
	 */
	static boolean swims(Kind kind)
	{
		return kind == Kind.SWIMMER;
	}

	/**
	 * WHAT: Places a swimmer on its circle.
	 * FUNCTION: Its angle is its phase plus its spin times its age; its distance from the middle is SWIM_RADIUS,
	 * wavering by SWIM_WOBBLE. Its speed (vx, vy) is set to the unit direction it's really moving (round the circle
	 * plus the wobble in and out), for the overlay to face it; it's always at height 0.
	 * WHY: Placing from the middle keeps it exact: it's never more than SWIM_RADIUS + SWIM_WOBBLE from there.
	 * PRE: p is a SWIMMER.
	 * POST: p's x, y, z, vx and vy are set.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	static void swim(Particle p)
	{
		double angle = p.phase + p.spin * p.age;
		double wobble = p.age * SWIM_WOBBLE_SPEED + p.phase;
		double reach = SWIM_RADIUS + SWIM_WOBBLE * Math.sin(wobble);
		double cos = Math.cos(angle);
		double sin = Math.sin(angle);
		p.x = p.startX + cos * reach;
		p.y = p.startY + sin * reach;
		p.z = 0;
		double outward = SWIM_WOBBLE * SWIM_WOBBLE_SPEED * Math.cos(wobble);
		double round = reach * p.spin;
		double vx = outward * cos - round * sin;
		double vy = outward * sin + round * cos;
		double speed = Math.hypot(vx, vy);
		p.vx = vx / speed;
		p.vy = vy / speed;
	}

	/**
	 * WHAT: Whether a kind leaps on a fixed arc.
	 * FUNCTION: True for FISH.
	 * WHY: update() places these with leap() instead of moving them by their speed.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true for leaping fish
	 * THROWS: Nothing.
	 */
	static boolean leaps(Kind kind)
	{
		return kind == Kind.FISH;
	}

	/**
	 * WHAT: How far through its leap a fish is.
	 * FUNCTION: Its age over FISH_LEAP_SECONDS, held at 1 once it's back in the water (while its splash fades).
	 * WHY: Shared by leap() and the overlay, which tilts the fish over the leap and draws a ring as it lands.
	 * PRE: p is a FISH.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	static double leapProgress(Particle p)
	{
		return Math.min(1, p.age / FISH_LEAP_SECONDS);
	}

	/**
	 * WHAT: How long ago a fish landed back in the water.
	 * FUNCTION: The time since the end of its leap, or -1 while it's in the air.
	 * WHY: The overlay draws a splash where it lands, fading over a short time.
	 * PRE: p is a FISH.
	 * POST: Nothing changes.
	 * RETURN: seconds since landing, or -1 in the air
	 * THROWS: Nothing.
	 */
	static double sinceLanding(Particle p)
	{
		return leapProgress(p) < 1 ? -1 : p.age - FISH_LEAP_SECONDS;
	}

	/**
	 * WHAT: Places a fish on its arc.
	 * FUNCTION: Works from its age, not its speed: FISH_LEAP_DISTANCE along its heading from its start over the
	 * leap, with height following a parabola up to FISH_LEAP_HEIGHT, and 0 after.
	 * WHY: Placing from the start spot is exact frame to frame, so leaps that start and end in the pool never stray.
	 * PRE: p is a FISH.
	 * POST: p's x, y and z are set.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	static void leap(Particle p)
	{
		double done = leapProgress(p);
		p.x = p.startX + Math.cos(p.phase) * FISH_LEAP_DISTANCE * done;
		p.y = p.startY + Math.sin(p.phase) * FISH_LEAP_DISTANCE * done;
		p.z = PARABOLA_PEAK * FISH_LEAP_HEIGHT * done * (1 - done);
	}

	/**
	 * WHAT: Whether a kind wanders on a snaking path.
	 * FUNCTION: True for BUTTERFLY, FIREFLY, BAT and GHOSTLIGHT.
	 * WHY: update() turns these each frame; every other kind flies straight.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true for the wandering kinds
	 * THROWS: Nothing.
	 */
	static boolean wanders(Kind kind)
	{
		return kind == Kind.BUTTERFLY || kind == Kind.FIREFLY || kind == Kind.BAT || kind == Kind.GHOSTLIGHT;
	}

	/**
	 * WHAT: Whether a kind stays on the ground when it lands.
	 * FUNCTION: True for LEAF, DRIP, RAIN and POOL_RAIN.
	 * WHY: A leaf lies where it fell and drips and raindrops leave splash rings; other drifters end on landing.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when the kind rests on the ground
	 * THROWS: Nothing.
	 */
	static boolean rests(Kind kind)
	{
		return kind == Kind.LEAF || kind == Kind.DRIP || kind == Kind.RAIN || kind == Kind.POOL_RAIN;
	}

	/**
	 * WHAT: Places one still particle, like a glint on the water.
	 * FUNCTION: drift() with no speed.
	 * WHY: A twinkle stays where it is.
	 * PRE: Client thread. life is in seconds; size is how big it's drawn.
	 * POST: One particle is added, unless the cap is hit.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if kind is null; IllegalArgumentException if life isn't a number above 0.
	 */
	void single(Kind kind, double x, double y, double z, double life, float size, int rgb)
	{
		drift(kind, x, y, z, 0, 0, 0, life, size, rgb);
	}
}
