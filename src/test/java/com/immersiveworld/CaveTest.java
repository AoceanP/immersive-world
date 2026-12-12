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
import static org.junit.Assert.assertTrue;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

/**
 * WHAT: Tests for cave life: what counts as underground, what spawns there, drips, pool fish, spores and torch dust.
 * FUNCTION: Checks isUnderground(int) around UNDERGROUND_Y, runs Caves.spawn() above and below ground and with the
 * switch off, drops one drip and watches it land and rest, checks which water counts as a pool, that fish stay in
 * their pool, leap and swim in place and come in every species, and runs Scenery's spores and torch dust.
 * WHY: Cave life must stay underground; a bat over Lumbridge or spores on the surface would look wrong.
 * PRE: None.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class CaveTest
{
	/** The dice seed. */
	private static final long DICE_SEED = 7;
	/** One frame, in seconds. */
	private static final double FRAME_SECONDS = 0.05;
	/** A minute of frames: long enough for a few bats. */
	private static final int FRAME_COUNT = 1200;
	/** Where you stand, in local units. */
	private static final double PLAYER_SPOT = 6400;
	/** World y values: Lumbridge's castle and the Lumbridge castle cellar under it. */
	private static final int LUMBRIDGE_Y = 3218;
	private static final int CELLAR_Y = 9618;
	/** The Particle density at 100%. */
	private static final double NORMAL_SIZE = 1;
	/** How high the test drip starts, in local units. */
	private static final double DRIP_START = 325;
	/** How close two decimals must be to count as equal. */
	private static final double FLOAT_TOLERANCE = 1e-6;
	/** How long the Scenery test runs, as frames. */
	private static final int SCENERY_FRAMES = 100;

	/** The test pool: its side in tiles, the length of a one-tile-wide stream, and the tile its corner sits on. */
	private static final int POOL_SIDE = 3;
	private static final int STREAM_TILES = 6;
	private static final int POOL_CORNER = 50;
	/** Ten minutes of frames: enough for about twenty leaps, so fish head many ways. */
	private static final int FISH_FRAMES = 12000;
	/** Everything that happens in a pool: leaps, swimmers and rises. */
	private static final Set<Particles.Kind> POOL_KINDS = EnumSet.of(Particles.Kind.FISH, Particles.Kind.SWIMMER,
		Particles.Kind.RISE);
	/** How closely a swimmer's heading must match the way it moved over one frame (the cosine of the angle). */
	private static final double HEADING_MATCH = 0.99;
	/** How far past the spawn area's edge the far pool sits, in tiles. */
	private static final int FAR_TILES = 3;
	/** How many species to pick when checking they all turn up. */
	private static final int SPECIES_ROLLS = 2000;
	/** Half a tile, in local units: a tile's middle is this far from each edge. */
	private static final double HALF_TILE = Ground.TILE_SIZE / 2.0;

	/**
	 * WHAT: Underground starts at UNDERGROUND_Y.
	 * FUNCTION: Checks a surface y, the cellar under it, and either side of the line.
	 * WHY: Every cave effect hangs on this one rule.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void undergroundIsTheMapBelow()
	{
		assertFalse(Caves.isUnderground(LUMBRIDGE_Y));
		assertTrue(Caves.isUnderground(CELLAR_Y));
		assertFalse(Caves.isUnderground(Caves.UNDERGROUND_Y - 1));
		assertTrue(Caves.isUnderground(Caves.UNDERGROUND_Y));
	}

	/**
	 * WHAT: Drips, bats and mist come only underground with Cave life on.
	 * FUNCTION: Runs spawn() for FRAME_COUNT frames on the surface, underground with the switch off, and underground
	 * with it on, noting every kind seen.
	 * WHY: Cave life on the surface, or with the switch off, would be a bug anyone could see.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void caveLifeStaysUnderground()
	{
		assertTrue(run(false, true).isEmpty());
		assertTrue(run(true, false).isEmpty());
		assertEquals(EnumSet.of(Particles.Kind.DRIP, Particles.Kind.BAT, Particles.Kind.MIST), run(true, true));
	}

	/**
	 * WHAT: A drip falls, rests on the ground for its splash ring, then goes.
	 * FUNCTION: Drops one DRIP from DRIP_START, runs to just after it lands and checks it's still there on the
	 * ground without sliding, then runs past its ring and checks it's gone.
	 * WHY: If drips vanished as they landed there would be no ring.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void dripsLandAndRest()
	{
		assertTrue(Particles.rests(Particles.Kind.DRIP));
		assertTrue(Particles.wanders(Particles.Kind.BAT));
		Particles particles = new Particles(DICE_SEED);
		double fall = DRIP_START / Caves.DRIP_FALL_SPEED;
		particles.drift(Particles.Kind.DRIP, PLAYER_SPOT, PLAYER_SPOT, DRIP_START, 0, 0, -Caves.DRIP_FALL_SPEED,
			fall + Caves.DRIP_RING_SECONDS, Caves.DRIP_SIZE, Caves.DRIP_COLOUR);
		Particles.Particle drip = particles.getLive().get(0);
		for (double t = 0; t < fall + FRAME_SECONDS; t += FRAME_SECONDS)
		{
			particles.update(FRAME_SECONDS);
		}
		assertSame(drip, particles.getLive().get(0));
		assertEquals(0, drip.z, FLOAT_TOLERANCE);
		assertEquals(PLAYER_SPOT, drip.x, FLOAT_TOLERANCE);
		for (double t = 0; t < Caves.DRIP_RING_SECONDS; t += FRAME_SECONDS)
		{
			particles.update(FRAME_SECONDS);
		}
		assertTrue(particles.getLive().isEmpty());
	}

	/**
	 * WHAT: Fish need a real pool.
	 * FUNCTION: Surveys a 3 by 3 pool, a plus of five tiles, a line of STREAM_TILES tiles and two puddle tiles, and
	 * checks how many pool tiles fish may use: only a middle with water all round counts.
	 * WHY: A fish leaping from a puddle or a thin stream would land on rock.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void fishNeedAPool()
	{
		Caves caves = new Caves();
		caves.survey(square(POOL_SIDE));
		assertEquals(1, caves.poolTiles());
		caves.survey(List.of(centre(1, 1), centre(0, 1), centre(2, 1), centre(1, 0), centre(1, 2)));
		assertEquals(1, caves.poolTiles());
		List<double[]> line = new ArrayList<>();
		for (int i = 0; i < STREAM_TILES; i++)
		{
			line.add(centre(i, 0));
		}
		caves.survey(line);
		assertEquals(0, caves.poolTiles());
		caves.survey(List.of(centre(0, 0), centre(1, 0)));
		assertEquals(0, caves.poolTiles());
	}

	/**
	 * WHAT: Leaping fish, swimmers and rises come only with a pool, and never leave it.
	 * FUNCTION: Runs Caves underground over a 3 by 3 pool for FISH_FRAMES frames, checking every frame that each
	 * FISH, SWIMMER and RISE is inside the pool's middle tile and never below the water, that all three came, and
	 * that a leaping fish left the water.
	 * WHY: A fish leaping onto the bank or swimming through rock would look wrong.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void fishStayInTheirPool()
	{
		Caves caves = new Caves();
		caves.setUnderground(true);
		caves.survey(square(POOL_SIDE));
		Ambience ambience = new Ambience();
		Particles particles = new Particles(DICE_SEED);
		double[] middle = centre(1, 1);
		Set<Particles.Kind> seen = EnumSet.noneOf(Particles.Kind.class);
		double peak = 0;
		for (int i = 0; i < FISH_FRAMES; i++)
		{
			caves.spawn(particles, true, ambience, middle[0], middle[1], FRAME_SECONDS, NORMAL_SIZE);
			for (Particles.Particle p : particles.getLive())
			{
				if (!POOL_KINDS.contains(p.kind))
				{
					continue;
				}
				seen.add(p.kind);
				peak = Math.max(peak, p.z);
				assertTrue(p.z >= 0);
				int across = (int) Math.floor((p.x - middle[0] + HALF_TILE) / Ground.TILE_SIZE);
				int down = (int) Math.floor((p.y - middle[1] + HALF_TILE) / Ground.TILE_SIZE);
				assertEquals(0, across);
				assertEquals(0, down);
			}
			particles.update(FRAME_SECONDS);
		}
		assertEquals(POOL_KINDS, seen);
		assertTrue(peak > 0);
	}

	/**
	 * WHAT: A pool past the spawn area stays quiet.
	 * FUNCTION: Runs Caves underground over a 3 by 3 pool with you FAR_TILES tiles beyond the spawn area's edge, for
	 * FISH_FRAMES frames, checking that no FISH, SWIMMER or RISE ever comes.
	 * WHY: Out there they would be faded to nothing, so they're skipped instead of wasting the particle budget.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void farPoolsStayQuiet()
	{
		Caves caves = new Caves();
		caves.setUnderground(true);
		caves.survey(square(POOL_SIDE));
		Ambience ambience = new Ambience();
		Particles particles = new Particles(DICE_SEED);
		double[] middle = centre(1, 1);
		double hereX = middle[0] + ambience.spawnArea() + FAR_TILES * Ground.TILE_SIZE;
		for (int i = 0; i < FISH_FRAMES; i++)
		{
			caves.spawn(particles, true, ambience, hereX, middle[1], FRAME_SECONDS, NORMAL_SIZE);
			for (Particles.Particle p : particles.getLive())
			{
				assertFalse(POOL_KINDS.contains(p.kind));
			}
			particles.update(FRAME_SECONDS);
		}
	}

	/**
	 * WHAT: A fish leaps across and lands, and a swimmer keeps to its circle.
	 * FUNCTION: Places one FISH at the top of its leap and at its end, checking its height and where it lands, and
	 * runs one SWIMMER through its life checking it stays SWIM_RADIUS (give or take SWIM_WOBBLE) from its middle and
	 * faces the way it really moves.
	 * WHY: Both are placed from where they started, which is what keeps them in their pool.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void fishLeapAndSwimInPlace()
	{
		Particles particles = new Particles(DICE_SEED);
		particles.leaper(Particles.Kind.FISH, PLAYER_SPOT, PLAYER_SPOT, 0, Particles.FISH_LEAP_SECONDS
			+ Caves.FISH_SPLASH_SECONDS, Caves.FISH_SIZE, 0, 0);
		Particles.Particle fish = particles.getLive().get(0);
		fish.age = Particles.FISH_LEAP_SECONDS / 2;
		Particles.leap(fish);
		assertEquals(Particles.FISH_LEAP_HEIGHT, fish.z, FLOAT_TOLERANCE);
		assertTrue(Particles.sinceLanding(fish) < 0);
		fish.age = Particles.FISH_LEAP_SECONDS + FRAME_SECONDS;
		Particles.leap(fish);
		assertEquals(0, fish.z, FLOAT_TOLERANCE);
		assertEquals(PLAYER_SPOT + Particles.FISH_LEAP_DISTANCE, fish.x, FLOAT_TOLERANCE);
		assertTrue(Particles.sinceLanding(fish) > 0);
		Particles swimmers = new Particles(DICE_SEED);
		swimmers.swimmer(PLAYER_SPOT, PLAYER_SPOT, Caves.SWIM_LONG, Caves.FISH_SIZE, 0, 0);
		Particles.Particle swimmer = swimmers.getLive().get(0);
		double outer = Particles.SWIM_RADIUS + Particles.SWIM_WOBBLE + FLOAT_TOLERANCE;
		double inner = Particles.SWIM_RADIUS - Particles.SWIM_WOBBLE - FLOAT_TOLERANCE;
		for (double t = 0; t < Caves.SWIM_LONG - FRAME_SECONDS; t += FRAME_SECONDS)
		{
			double fromX = swimmer.x;
			double fromY = swimmer.y;
			swimmers.update(FRAME_SECONDS);
			double away = Math.hypot(swimmer.x - PLAYER_SPOT, swimmer.y - PLAYER_SPOT);
			assertTrue(away <= outer && away >= inner);
			double moved = Math.hypot(swimmer.x - fromX, swimmer.y - fromY);
			double along = (swimmer.vx * (swimmer.x - fromX) + swimmer.vy * (swimmer.y - fromY)) / moved;
			assertTrue(along > HEADING_MATCH);
		}
	}

	/**
	 * WHAT: Every fish species turns up, the rare glowfish less often than trout, and a fish keeps its species.
	 * FUNCTION: Picks SPECIES_ROLLS species and counts each; checks every species came, that glowfish came less
	 * often than trout, that an out-of-range variant reads as TROUT, and that leaper() stores the variant.
	 * WHY: A pool of all one fish would look fake, and a wrong variant must never crash drawing.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void fishComeInSpecies()
	{
		Particles particles = new Particles(DICE_SEED);
		Map<Caves.FishSpecies, Integer> counts = new EnumMap<>(Caves.FishSpecies.class);
		for (int i = 0; i < SPECIES_ROLLS; i++)
		{
			counts.merge(Caves.pickSpecies(particles), 1, Integer::sum);
		}
		assertEquals(Caves.FishSpecies.values().length, counts.size());
		assertTrue(counts.get(Caves.FishSpecies.GLOWFISH) < counts.get(Caves.FishSpecies.TROUT));
		assertSame(Caves.FishSpecies.TROUT, Caves.FishSpecies.of(-1));
		assertSame(Caves.FishSpecies.TROUT, Caves.FishSpecies.of(Caves.FishSpecies.values().length));
		Caves.FishSpecies perch = Caves.FishSpecies.PERCH;
		particles.leaper(Particles.Kind.FISH, PLAYER_SPOT, PLAYER_SPOT, 0, Particles.FISH_LEAP_SECONDS,
			Caves.FISH_SIZE, perch.belly, perch.ordinal());
		Particles.Particle fish = particles.getLive().get(0);
		assertSame(perch, Caves.FishSpecies.of(fish.variant));
	}

	/**
	 * WHAT: Fungus is named, and spores and torch dust come only when switched on.
	 * FUNCTION: Checks sourceOf() on fungus names (and that torches stay fires), then runs Scenery with a fungus and
	 * a torch, first with the switches off and then on, counting SPORE specks.
	 * WHY: The overlay switches these on only underground; with them off nothing must come.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void sporesAndTorchDustNeedTheirSwitches()
	{
		assertSame(Scenery.Source.FUNGUS, Scenery.sourceOf("Cave fungus"));
		assertSame(Scenery.Source.FUNGUS, Scenery.sourceOf("Mushrooms"));
		assertSame(Scenery.Source.FUNGUS, Scenery.sourceOf("Fungi on log"));
		assertSame(Scenery.Source.NONE, Scenery.sourceOf("Dead mushroom"));
		assertSame(Scenery.Source.FIRE, Scenery.sourceOf("Wall torch"));
		Scenery scenery = new Scenery(null);
		scenery.set(List.of(
			new Scenery.Spot(Scenery.Source.FUNGUS, PLAYER_SPOT, PLAYER_SPOT, Scenery.FUNGUS_TOP, 0, 0),
			new Scenery.Spot(Scenery.Source.FIRE, PLAYER_SPOT, PLAYER_SPOT, Scenery.FIRE_TOP, 0, 0)));
		Scenery.Switches on = new Scenery.Switches();
		assertEquals(0, sporesFrom(scenery, on));
		on.spores = true;
		on.torchDust = true;
		assertTrue(sporesFrom(scenery, on) > 0);
	}

	/**
	 * WHAT: Runs Caves for FRAME_COUNT frames.
	 * FUNCTION: Sets underground, then spawns and updates each frame, noting every kind alive along the way.
	 * WHY: Shared by caveLifeStaysUnderground(); bats are rare, so the whole run counts.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: every particle kind seen during the run
	 * THROWS: Nothing.
	 */
	private static Set<Particles.Kind> run(boolean underground, boolean on)
	{
		Caves caves = new Caves();
		caves.setUnderground(underground);
		Ambience ambience = new Ambience();
		Particles particles = new Particles(DICE_SEED);
		Set<Particles.Kind> seen = EnumSet.noneOf(Particles.Kind.class);
		for (int i = 0; i < FRAME_COUNT; i++)
		{
			caves.spawn(particles, on, ambience, PLAYER_SPOT, PLAYER_SPOT, FRAME_SECONDS, NORMAL_SIZE);
			particles.getLive().forEach(p -> seen.add(p.kind));
			particles.update(FRAME_SECONDS);
		}
		return seen;
	}

	/**
	 * WHAT: The middle of a tile, in local units.
	 * FUNCTION: Tile (x, y) from POOL_CORNER, times Ground.TILE_SIZE, plus HALF_TILE.
	 * WHY: Ambience gives water tiles as their middles, so tests build them the same way.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: { x, y }
	 * THROWS: Nothing.
	 */
	private static double[] centre(int x, int y)
	{
		return new double[]
		{
			(POOL_CORNER + x) * Ground.TILE_SIZE + HALF_TILE, (POOL_CORNER + y) * Ground.TILE_SIZE + HALF_TILE
		};
	}

	/**
	 * WHAT: A square of water tiles.
	 * FUNCTION: Every centre() from (0, 0) to (side - 1, side - 1).
	 * WHY: A pool for the fish tests.
	 * PRE: side is 1 or more.
	 * POST: Nothing changes.
	 * RETURN: the tile middles
	 * THROWS: Nothing.
	 */
	private static List<double[]> square(int side)
	{
		List<double[]> tiles = new ArrayList<>();
		for (int x = 0; x < side; x++)
		{
			for (int y = 0; y < side; y++)
			{
				tiles.add(centre(x, y));
			}
		}
		return tiles;
	}

	/**
	 * WHAT: Counts the SPORE specks Scenery makes in SCENERY_FRAMES frames.
	 * FUNCTION: Spawns each frame without updating, so every speck is still there at the end.
	 * WHY: Shared by sporesAndTorchDustNeedTheirSwitches().
	 * PRE: scenery has its spots set.
	 * POST: Nothing changes.
	 * RETURN: how many SPORE particles were made
	 * THROWS: Nothing.
	 */
	private static long sporesFrom(Scenery scenery, Scenery.Switches on)
	{
		Particles particles = new Particles(DICE_SEED);
		for (int i = 0; i < SCENERY_FRAMES; i++)
		{
			scenery.spawn(particles, on, FRAME_SECONDS, NORMAL_SIZE);
		}
		return particles.getLive().stream().filter(p -> p.kind == Particles.Kind.SPORE).count();
	}
}
