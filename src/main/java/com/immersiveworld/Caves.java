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
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.inject.Inject;
import javax.inject.Singleton;

/**
 * WHAT: Cave life: water dripping from the ceiling, bats flitting past, fish in cave pools, and damp mist on the floor.
 * FUNCTION:
 * 1. The plugin calls setUnderground() once a game tick with whether you're under the surface (see isUnderground(int)),
 *    and survey() with the water tiles Ambience found, keeping the middles of real pools for fish.
 * 2. spawn() runs every frame; while you're underground and Cave life is on it adds particles. Drips fall from ceiling
 *    height anywhere in the ambience's spawn area and stay a moment on the ground for the overlay's splash ring; bats
 *    start near the edge of that area and flit across it; mist puffs hug the floor and drift slowly in still air.
 *    In pools, fish of different species circle under the surface (Particles.swim()), rise to take flies (a double
 *    ring) and leap (Particles.leap()).
 * Fungus spores and dust in torch light come from objects, so Scenery makes those.
 * WHY: Caves had nothing of their own; the ground there is plain, so the world felt still the moment you went down.
 * PRE: Client thread. Positions are local units.
 * POST: Remembers whether you're underground, the pool tiles and the spawn timers.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
@Singleton
class Caves
{
	/**
	 * The game keeps most of its dungeons on a copy of the map shifted 6400 tiles north, so any world y from here up is
	 * under the surface.
	 */
	static final int UNDERGROUND_Y = 9000;

	// Drips.
	/** Drips per second over the normal spawn area. */
	static final double DRIP_RATE = 6;
	/** How high drips start, in local units: about the height of a cave ceiling. */
	static final double DRIP_LOW = 320;
	static final double DRIP_HIGH = 460;
	/** How fast a drip falls, in local units per second. */
	static final double DRIP_FALL_SPEED = 650;
	/** How long a drip's splash ring lasts once it lands, in seconds. */
	static final double DRIP_RING_SECONDS = 0.7;
	/** Drip size (how thick its streak is drawn) and colour: a pale blue-grey. */
	static final float DRIP_SIZE = 1.3f;
	static final int DRIP_COLOUR = 0xB4CCDC;

	// Bats.
	/** Bats per second over the normal spawn area: one every eight seconds or so. */
	static final double BAT_RATE = 0.12;
	/** Bats start this part of the way from you to the edge of the spawn area: short of the edge fade, so they show. */
	static final double BAT_EDGE = 0.75;
	/** How high bats fly, in local units: low, under a cave ceiling. */
	static final double BAT_LOW = 120;
	static final double BAT_HIGH = 260;
	/** Bat speed range, in local units per second. */
	static final double BAT_SLOW = 380;
	static final double BAT_FAST = 520;
	/** How far off straight across a bat may head, either way, in radians. */
	static final double BAT_AIM = 0.6;
	/** Bat size (half its wingspan in pixels, before Lens) and colour: a dark brown that still shows on cave rock. */
	static final float BAT_SIZE = 8f;
	static final int BAT_COLOUR = 0x4E4047;

	// Fish, only in pools the survey found.
	/** Fish leaps per second for each pool tile, and the most per second in all at the normal range. */
	static final double FISH_PER_TILE = 0.05;
	static final double FISH_MAX_RATE = 0.25;
	/** How long a fish's splash ring lasts after it lands, in seconds. */
	static final double FISH_SPLASH_SECONDS = 0.6;
	/** Fish size (half its length in pixels, before Lens and before its species' own size). */
	static final float FISH_SIZE = 4.5f;
	/** Swimmers set off per second for each pool tile, and the most per second in all at the normal range. */
	static final double SWIMMERS_PER_TILE = 0.03;
	static final double SWIMMER_MAX_RATE = 0.3;
	/** How long a swimmer circles before it sinks out of sight, in seconds. */
	static final double SWIM_SHORT = 10;
	static final double SWIM_LONG = 16;
	/** Swimmers look a little bigger than a leaping fish: they're seen flat from above, close under the surface. */
	static final double SWIMMER_SIZE = 1.2;
	/** Rises (a fish taking a fly from the surface) per second for each pool tile, and the most per second. */
	static final double RISES_PER_TILE = 0.05;
	static final double RISE_MAX_RATE = 0.4;
	/**
	 * How far from a pool tile's middle a rise may be, either way on each axis, in local units: inside the tile's
	 * half width of 64.
	 */
	static final double RISE_REACH = 50;
	/** How long a rise's rings spread, in seconds. */
	static final double RISE_SECONDS = 1.6;
	/** A rise's size (times a drip ring's) and colour: pale water, like a drip's ring. */
	static final float RISE_SIZE = 1.3f;
	static final int RISE_COLOUR = DRIP_COLOUR;
	/** Tile coordinates are packed as x times this plus y to look tiles up; scenes are far smaller. */
	private static final long TILE_KEY_SPAN = 4096;

	// Cave mist.
	/** Mist puffs per second over the normal spawn area. */
	static final double CAVE_MIST_RATE = 1;
	/** How high mist starts, in local units: along the floor. */
	static final double CAVE_MIST_LOW = 5;
	static final double CAVE_MIST_HIGH = 30;
	/** The fastest mist drifts sideways, either way on each axis, and rises, in local units per second. */
	static final double CAVE_MIST_DRIFT = 6;
	static final double CAVE_MIST_RISE = 3;
	/** Mist life range, in seconds. */
	static final double CAVE_MIST_SHORT = 6;
	static final double CAVE_MIST_LONG = 10;
	/** Mist puff radius, in local units, and colour: a cool grey. */
	static final float CAVE_MIST_SIZE = 80f;
	static final int CAVE_MIST_COLOUR = 0x9AA6B0;

	private boolean underground;
	// The middles of pools from the last survey, where fish live.
	private final List<double[]> pool = new ArrayList<>();
	// Spawn timers: part-particles carried from frame to frame, so slow rates still add up.
	private double dripDue;
	private double batDue;
	private double mistDue;
	private double fishDue;
	private double swimDue;
	private double riseDue;

	/**
	 * WHAT: Whether a world y is under the surface.
	 * FUNCTION: True from UNDERGROUND_Y up.
	 * WHY: One rule covers every dungeon, mine and cave on the underground copy of the map, with no list of places.
	 * Places the game keeps elsewhere, like the God Wars Dungeon and the Motherlode Mine, aren't counted.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when underground
	 * THROWS: Nothing.
	 */
	static boolean isUnderground(int worldY)
	{
		return worldY >= UNDERGROUND_Y;
	}

	/**
	 * WHAT: Makes the caves with nothing underground yet.
	 * FUNCTION: Nothing to set up; the fields start empty.
	 * WHY: Injected by RuneLite, one per plugin; tests make their own.
	 * PRE: None.
	 * POST: Nothing spawns until setUnderground(true).
	 * RETURN: Nothing (a constructor).
	 * THROWS: Nothing.
	 */
	@Inject
	Caves()
	{
	}

	/**
	 * WHAT: Notes whether you're underground.
	 * FUNCTION: Stores the flag; spawn() and the overlay read it.
	 * WHY: Set once a game tick by the plugin, from where you stand.
	 * PRE: Client thread.
	 * POST: The flag is set.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void setUnderground(boolean below)
	{
		underground = below;
	}

	/**
	 * WHAT: Whether you're underground.
	 * FUNCTION: Returns the flag from the last setUnderground().
	 * WHY: The overlay turns on fungus spores and torch dust in Scenery only underground.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when underground
	 * THROWS: Nothing.
	 */
	boolean isUnderground()
	{
		return underground;
	}

	/**
	 * WHAT: Forgets where you were.
	 * FUNCTION: Drops the flag, the pool tiles and every timer.
	 * WHY: For logging out, hopping or a new area.
	 * PRE: Client thread.
	 * POST: Nothing spawns until setUnderground(true).
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void clear()
	{
		underground = false;
		pool.clear();
		dripDue = 0;
		batDue = 0;
		mistDue = 0;
		fishDue = 0;
		swimDue = 0;
		riseDue = 0;
	}

	/**
	 * WHAT: Notes where the water is.
	 * FUNCTION: Keeps for fish only the water tiles whose four neighbours are all water too: the middle of a pool.
	 * Tiles with a bank across them don't count as water.
	 * WHY: A fish leaping out of a one-tile puddle, or landing on rock, would look wrong. A middle tile has water all
	 * round: a leap or a rise stays inside it, and so does a swimmer's circle (at most Particles.SWIM_RADIUS plus
	 * SWIM_WOBBLE from its middle, less than half a tile).
	 * PRE: Client thread; tile centres are in local units, as Ambience gives them.
	 * POST: The fish tiles are replaced.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if water is null.
	 */
	void survey(List<double[]> water)
	{
		Checks.notNull(water, "water");
		pool.clear();
		Set<Long> wet = new HashSet<>();
		for (double[] tile : water)
		{
			if (Ambience.roomIn(tile) > 0)
			{
				wet.add(keyOf(tile[0], tile[1]));
			}
		}
		double step = Ground.TILE_SIZE;
		for (double[] tile : water)
		{
			double x = tile[0];
			double y = tile[1];
			if (wet.contains(keyOf(x, y)) && wet.contains(keyOf(x + step, y)) && wet.contains(keyOf(x - step, y))
				&& wet.contains(keyOf(x, y + step)) && wet.contains(keyOf(x, y - step)))
			{
				pool.add(tile);
			}
		}
	}

	/**
	 * WHAT: How many pool tiles fish may use.
	 * FUNCTION: The size of the list from survey().
	 * WHY: For tests.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the number of pool middles
	 * THROWS: Nothing.
	 */
	int poolTiles()
	{
		return pool.size();
	}

	/**
	 * WHAT: The pool middles from the last survey.
	 * FUNCTION: A read-only view of the list.
	 * WHY: The HD look's fish leap from the same pools.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the tile centres, in local units
	 * THROWS: Nothing.
	 */
	List<double[]> getPool()
	{
		return Collections.unmodifiableList(pool);
	}

	/**
	 * WHAT: A whole-tile key for a spot.
	 * FUNCTION: Its tile x times TILE_KEY_SPAN plus its tile y.
	 * WHY: Lets survey() look up a neighbour tile at once.
	 * PRE: x and y are local units within a scene.
	 * POST: Nothing changes.
	 * RETURN: the key
	 * THROWS: Nothing.
	 */
	private static long keyOf(double x, double y)
	{
		return (long) Math.floor(x / Ground.TILE_SIZE) * TILE_KEY_SPAN + (long) Math.floor(y / Ground.TILE_SIZE);
	}

	/**
	 * WHAT: Adds this frame's cave particles around (x, y).
	 * FUNCTION: While on and underground, adds each kind's rate times the ambience's area(), amount and step to its
	 * timer (step is dt capped at Particles.MAX_STEP) and makes a particle for each whole one, up to perFrame():
	 * - drips: fall straight down from ceiling height anywhere within spawnArea(), then rest DRIP_RING_SECONDS;
	 * - bats: start BAT_EDGE of the way out in any direction and wander across, about through you;
	 * - mist: wide cool puffs along the floor, drifting slowly;
	 * - fish leaps: from a random pool middle, of a species from pickSpecies(), leaping across it so the leap starts
	 *   and ends inside the tile;
	 * - swimmers: a fish of a random species circling under the surface around a random pool middle;
	 * - rises: a double ring within RISE_REACH of a random pool middle.
	 * A pool middle past the spawn area is skipped, as it would be faded out. Fish rates grow with how many pool
	 * tiles there are, capped (times area()). Otherwise every timer drops to 0.
	 * Nothing is added while the ambient share of the limit is full.
	 * WHY: Shares the ambience's range, so caves reach as far as the weather does.
	 * PRE: Client thread. dt is seconds; amount is the Particle density (1 is normal).
	 * POST: Particles may be added; timers move on.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if particles or ambience is null.
	 */
	void spawn(Particles particles, boolean on, Ambience ambience, double x, double y, double dt, double amount)
	{
		Checks.notNull(particles, "particles");
		Checks.notNull(ambience, "ambience");
		if (!on || !underground)
		{
			dripDue = 0;
			batDue = 0;
			mistDue = 0;
			fishDue = 0;
			swimDue = 0;
			riseDue = 0;
			return;
		}
		if (!Ambience.hasAmbientRoom(particles))
		{
			return;
		}
		double step = dt > 0 ? Math.min(dt, Particles.MAX_STEP) : 0;
		double grow = ambience.area() * amount * step;
		double reach = ambience.spawnArea();
		int most = ambience.perFrame();
		dripDue += DRIP_RATE * grow;
		for (int i = 0; dripDue >= 1 && i < most; i++, dripDue--)
		{
			double z = particles.between(DRIP_LOW, DRIP_HIGH);
			particles.drift(Particles.Kind.DRIP, x + particles.between(-reach, reach),
				y + particles.between(-reach, reach), z, 0, 0, -DRIP_FALL_SPEED,
				z / DRIP_FALL_SPEED + DRIP_RING_SECONDS, DRIP_SIZE, DRIP_COLOUR);
		}
		batDue += BAT_RATE * grow;
		for (int i = 0; batDue >= 1 && i < most; i++, batDue--)
		{
			double from = particles.between(0, Particles.FULL_CIRCLE);
			double start = reach * BAT_EDGE;
			double speed = particles.between(BAT_SLOW, BAT_FAST);
			particles.wander(Particles.Kind.BAT, x + Math.cos(from) * start, y + Math.sin(from) * start,
				particles.between(BAT_LOW, BAT_HIGH), speed, from + Math.PI + particles.between(-BAT_AIM, BAT_AIM),
				2 * start / speed, BAT_SIZE, BAT_COLOUR);
		}
		mistDue += CAVE_MIST_RATE * grow;
		for (int i = 0; mistDue >= 1 && i < most; i++, mistDue--)
		{
			particles.drift(Particles.Kind.MIST, x + particles.between(-reach, reach),
				y + particles.between(-reach, reach), particles.between(CAVE_MIST_LOW, CAVE_MIST_HIGH),
				particles.between(-CAVE_MIST_DRIFT, CAVE_MIST_DRIFT),
				particles.between(-CAVE_MIST_DRIFT, CAVE_MIST_DRIFT), particles.between(0, CAVE_MIST_RISE),
				particles.between(CAVE_MIST_SHORT, CAVE_MIST_LONG), CAVE_MIST_SIZE, CAVE_MIST_COLOUR);
		}
		double pace = amount * step;
		fishDue = pool.isEmpty() ? 0 : fishDue + poolRate(FISH_PER_TILE, FISH_MAX_RATE, ambience) * pace;
		for (int i = 0; fishDue >= 1 && i < most; i++, fishDue--)
		{
			double[] tile = poolTile(particles, x, y, reach);
			if (tile == null)
			{
				continue;
			}
			double heading = particles.between(0, Particles.FULL_CIRCLE);
			double back = Particles.FISH_LEAP_DISTANCE / 2;
			FishSpecies species = pickSpecies(particles);
			particles.leaper(Particles.Kind.FISH, tile[0] - Math.cos(heading) * back,
				tile[1] - Math.sin(heading) * back, heading, Particles.FISH_LEAP_SECONDS + FISH_SPLASH_SECONDS,
				(float) (FISH_SIZE * species.size), species.belly, species.ordinal());
		}
		swim(particles, ambience, x, y, pace);
		riseDue = pool.isEmpty() ? 0 : riseDue + poolRate(RISES_PER_TILE, RISE_MAX_RATE, ambience) * pace;
		for (int i = 0; riseDue >= 1 && i < most; i++, riseDue--)
		{
			double[] tile = poolTile(particles, x, y, reach);
			if (tile == null)
			{
				continue;
			}
			particles.single(Particles.Kind.RISE, tile[0] + particles.between(-RISE_REACH, RISE_REACH),
				tile[1] + particles.between(-RISE_REACH, RISE_REACH), 0, RISE_SECONDS, RISE_SIZE, RISE_COLOUR);
		}
	}

	/**
	 * WHAT: Adds only the fish that swim under the surface.
	 * FUNCTION: Checks the same things as spawn(), then swim().
	 * WHY: The HD look has its own drips, bats, mist and leaps, but shows the same fish swimming.
	 * PRE: As spawn().
	 * POST: Swimmers may be added; every other timer is left alone.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if particles or ambience is null.
	 */
	void swimmers(Particles particles, boolean on, Ambience ambience, double x, double y, double dt, double amount)
	{
		Checks.notNull(particles, "particles");
		Checks.notNull(ambience, "ambience");
		if (!on || !underground)
		{
			swimDue = 0;
			return;
		}
		if (Ambience.hasAmbientRoom(particles))
		{
			swim(particles, ambience, x, y, amount * (dt > 0 ? Math.min(dt, Particles.MAX_STEP) : 0));
		}
	}

	/**
	 * WHAT: Adds this frame's swimmers.
	 * FUNCTION: Starts a fish of a random species circling under the surface around a random pool middle, at the rate
	 * from poolRate(). A middle past the spawn area is skipped.
	 * WHY: Shared by both looks.
	 * PRE: Client thread; pace is seconds times the Particle density.
	 * POST: Swimmers may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void swim(Particles particles, Ambience ambience, double x, double y, double pace)
	{
		double reach = ambience.spawnArea();
		int most = ambience.perFrame();
		swimDue = pool.isEmpty() ? 0 : swimDue + poolRate(SWIMMERS_PER_TILE, SWIMMER_MAX_RATE, ambience) * pace;
		for (int i = 0; swimDue >= 1 && i < most; i++, swimDue--)
		{
			double[] tile = poolTile(particles, x, y, reach);
			if (tile == null)
			{
				continue;
			}
			FishSpecies species = pickSpecies(particles);
			particles.swimmer(tile[0], tile[1], particles.between(SWIM_SHORT, SWIM_LONG),
				(float) (FISH_SIZE * species.size * SWIMMER_SIZE), species.back, species.ordinal());
		}
	}

	/**
	 * WHAT: How many of one pool effect to start per second.
	 * FUNCTION: perTile for each pool tile, but never more than maxRate times the ambience's area().
	 * WHY: Leaps, swimmers and rises all grow with the pool the same way, so a big lake isn't flooded with them.
	 * PRE: Client thread.
	 * POST: Nothing changes.
	 * RETURN: the rate, per second at the normal Particle density
	 * THROWS: Nothing.
	 */
	private double poolRate(double perTile, double maxRate, Ambience ambience)
	{
		return Math.min(maxRate * ambience.area(), pool.size() * perTile);
	}

	/**
	 * WHAT: A random pool middle from the last survey, if it's within reach of you.
	 * FUNCTION: Picks one of the pool tiles evenly; returns null when it's more than reach from (x, y) on either axis.
	 * WHY: Leaps, swimmers and rises all start from one; past the spawn area they'd be faded out, so they're skipped.
	 * PRE: Client thread; there is at least one pool tile. (x, y) is where you are and reach the spawn area, both
	 * in local units.
	 * POST: Uses one random number.
	 * RETURN: the tile's middle { x, y }, in local units, or null when it's out of reach
	 * THROWS: Nothing.
	 */
	private double[] poolTile(Particles particles, double x, double y, double reach)
	{
		double[] tile = pool.get((int) particles.between(0, pool.size()) % pool.size());
		return Math.max(Math.abs(tile[0] - x), Math.abs(tile[1] - y)) > reach ? null : tile;
	}

	/**
	 * WHAT: Picks a fish species at random, the common ones more often.
	 * FUNCTION: Rolls a number up to FishSpecies.TOTAL_WEIGHT and asks speciesFor().
	 * WHY: A pool of all one fish looks fake; rare glowfish are a nice surprise.
	 * PRE: Client thread.
	 * POST: Uses one random number.
	 * RETURN: the species
	 * THROWS: NullPointerException if particles is null.
	 */
	static FishSpecies pickSpecies(Particles particles)
	{
		Checks.notNull(particles, "particles");
		return speciesFor(particles.between(0, FishSpecies.TOTAL_WEIGHT));
	}

	/**
	 * WHAT: The species a roll lands on.
	 * FUNCTION: Walks the list, taking each weight off the roll until it's used up.
	 * WHY: Both looks roll their own dice.
	 * PRE: roll is from 0 up to FishSpecies.TOTAL_WEIGHT.
	 * POST: Nothing changes.
	 * RETURN: the species
	 * THROWS: Nothing.
	 */
	static FishSpecies speciesFor(double roll)
	{
		double left = roll;
		for (FishSpecies species : FishSpecies.ALL_SPECIES)
		{
			left -= species.weight;
			if (left < 0)
			{
				return species;
			}
		}
		return FishSpecies.TROUT;
	}

	/**
	 * WHAT: The kinds of fish in cave pools, with how each looks.
	 * FUNCTION: Each has its back, belly and fin colours, a sheen band colour (NO_BAND for none), its markings
	 * (see Markings) and their colour, whether it has seeing eyes, its body depth and size, and how common it is.
	 * WHY: The overlay draws every species with one drawFish() and one drawSwimmer(); only these values change.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Not applicable (an enum).
	 * THROWS: Nothing.
	 */
	enum FishSpecies
	{
		/** Olive back, pink sheen and dark speckles. */
		TROUT(0x55663A, 0xE4DCC0, 0x7A7F55, 0xD88A98, Markings.SPOTS, 0x1E2014, true, 0.36, 1.0, 3),
		/** Blue-grey back and a bright silver belly. */
		SALMON(0x4F6878, 0xE6EEF2, 0x8CA0AC, 0x9AD0D0, Markings.NONE, 0, true, 0.34, 1.1, 3),
		/** A deep body with a gold belly, dark bars and orange fins. */
		PERCH(0x6E7A2E, 0xE8C878, 0xD0702A, FishSpecies.NO_BAND, Markings.BARS, 0x2A3018, true, 0.46, 0.9, 2),
		/** Pale pink and slender, with no seeing eyes: it has lived in the dark for ever. */
		BLIND(0xD8B4B0, 0xF4E4E0, 0xE8C8C4, FishSpecies.NO_BAND, Markings.NONE, 0, false, 0.3, 0.8, 2),
		/** Dark navy with glowing teal spots; rare. */
		GLOWFISH(0x1E2A44, 0x5A6E8A, 0x34486A, FishSpecies.NO_BAND, Markings.GLOW, 0x7FF0E0, true, 0.4, 0.85, 1),
		/** A flat, mottled brown bottom feeder with long whiskers and no scales. */
		CATFISH(0x4A3A2C, 0xB8A488, 0x5C4A38, FishSpecies.NO_BAND, Markings.WHISKERS, 0x2A2018, true, 0.34, 1.15, 2),
		/** A big, deep bronze fish with large scales; rare. */
		CARP(0x7A5A24, 0xE0C080, 0x9A6A30, 0xE8B060, Markings.BIG_SCALES, 0x4A3410, true, 0.48, 1.3, 1);

		/** The band colour that means a species has no sheen band. */
		static final int NO_BAND = -1;
		/** Every species in order, kept once so picking and lookups don't copy values() each time; never changed. */
		private static final FishSpecies[] ALL_SPECIES = values();
		/** Every species' weight added up: the top of pickSpecies()' roll. */
		static final int TOTAL_WEIGHT = totalWeight();

		// Colours (0xRRGGBB): its back, its belly, its fins, and the sheen band along its side (or NO_BAND).
		final int back;
		final int belly;
		final int fin;
		final int band;
		// Its markings and their colour.
		final Markings markings;
		final int markColour;
		// Whether it has seeing eyes (a blind fish's are milky).
		final boolean eyes;
		// Its half height as times its half length, its size as times FISH_SIZE, and how often it's picked.
		final double tall;
		final double size;
		final int weight;

		/**
		 * WHAT: Makes a species.
		 * FUNCTION: Stores every value given.
		 * WHY: Each species is a constant.
		 * PRE: Colours are 0xRRGGBB (band may be NO_BAND); tall is its half height as times its half length; size
		 * is times FISH_SIZE; weight is 1 or more.
		 * POST: A new species exists.
		 * RETURN: Nothing (a constructor).
		 * THROWS: Nothing.
		 */
		FishSpecies(int back, int belly, int fin, int band, Markings markings, int markColour, boolean eyes,
			double tall, double size, int weight)
		{
			this.back = back;
			this.belly = belly;
			this.fin = fin;
			this.band = band;
			this.markings = markings;
			this.markColour = markColour;
			this.eyes = eyes;
			this.tall = tall;
			this.size = size;
			this.weight = weight;
		}

		/**
		 * WHAT: A fish's species from a particle's variant.
		 * FUNCTION: The species at that place in the list, or TROUT when it's out of range.
		 * WHY: A particle carries its species as a number, and a wrong one must never crash drawing.
		 * PRE: None.
		 * POST: Nothing changes.
		 * RETURN: the species
		 * THROWS: Nothing.
		 */
		static FishSpecies of(int variant)
		{
			return variant >= 0 && variant < ALL_SPECIES.length ? ALL_SPECIES[variant] : TROUT;
		}

		/**
		 * WHAT: Every species' weight added up.
		 * FUNCTION: Sums weight over ALL_SPECIES.
		 * WHY: Worked out once, so pickSpecies() doesn't add them up for every fish.
		 * PRE: ALL_SPECIES is set.
		 * POST: Nothing changes.
		 * RETURN: the total weight
		 * THROWS: Nothing.
		 */
		private static int totalWeight()
		{
			int total = 0;
			for (FishSpecies species : ALL_SPECIES)
			{
				total += species.weight;
			}
			return total;
		}
	}

	/**
	 * WHAT: The markings a fish species has on its body.
	 * FUNCTION: None, dark spots, glowing spots, dark bars, whiskers (and no scales), or large scales.
	 * WHY: Markings tell species apart at a glance.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Not applicable (an enum).
	 * THROWS: Nothing.
	 */
	enum Markings
	{
		NONE, SPOTS, GLOW, BARS, WHISKERS, BIG_SCALES
	}
}
