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
 *    In pools, fish leap (Particles.leap()).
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
	/** Fish size (half its length in pixels, before Lens) and colour: a trout's pale belly; the overlay paints it. */
	static final float FISH_SIZE = 4.5f;
	static final int FISH_COLOUR = 0xE4DCC0;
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
	}

	/**
	 * WHAT: Notes where the water is.
	 * FUNCTION: Keeps for fish only the water tiles whose four neighbours are all water too: the middle of a pool.
	 * WHY: A fish leaping out of a one-tile puddle, or landing on rock, would look wrong. A middle tile has water all
	 * round: a leap that starts and ends inside it stays over water.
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
			wet.add(keyOf(tile[0], tile[1]));
		}
		double step = Ground.TILE_SIZE;
		for (double[] tile : water)
		{
			double x = tile[0];
			double y = tile[1];
			if (wet.contains(keyOf(x + step, y)) && wet.contains(keyOf(x - step, y)) && wet.contains(keyOf(x, y + step))
				&& wet.contains(keyOf(x, y - step)))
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
	 * - fish leaps: from a random pool middle within the spawn area (a pick further out is skipped, as it would be
	 *   faded out), leaping across it so the leap starts and ends inside the tile.
	 * The fish rate grows with how many pool tiles there are, capped (times area()). Otherwise every timer drops to 0.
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
		double fishRate = Math.min(FISH_MAX_RATE * ambience.area(), pool.size() * FISH_PER_TILE);
		fishDue = pool.isEmpty() ? 0 : fishDue + fishRate * amount * step;
		for (int i = 0; fishDue >= 1 && i < most; i++, fishDue--)
		{
			double[] tile = poolTile(particles);
			if (Math.max(Math.abs(tile[0] - x), Math.abs(tile[1] - y)) > reach)
			{
				continue;
			}
			double heading = particles.between(0, Particles.FULL_CIRCLE);
			double back = Particles.FISH_LEAP_DISTANCE / 2;
			particles.leaper(Particles.Kind.FISH, tile[0] - Math.cos(heading) * back,
				tile[1] - Math.sin(heading) * back, heading, Particles.FISH_LEAP_SECONDS + FISH_SPLASH_SECONDS,
				FISH_SIZE, FISH_COLOUR);
		}
	}

	/**
	 * WHAT: A random pool middle from the last survey.
	 * FUNCTION: Picks one of the pool tiles evenly.
	 * WHY: Every leap starts from one.
	 * PRE: Client thread; there is at least one pool tile.
	 * POST: Uses one random number.
	 * RETURN: the tile's middle { x, y }, in local units
	 * THROWS: Nothing.
	 */
	private double[] poolTile(Particles particles)
	{
		return pool.get((int) particles.between(0, pool.size()) % pool.size());
	}
}
