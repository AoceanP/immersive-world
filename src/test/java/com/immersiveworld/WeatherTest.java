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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import java.awt.Color;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/**
 * WHAT: Tests for Weather: regions, the locked forecast, fades, rain, shelter, the sky tint, wet ground, puddles,
 * roof edges and rain on water.
 * FUNCTION: Looks up known towns, checks the forecast against values worked out by a separate copy of the rules,
 * and runs frame() with hand-made shelter and surveys.
 * WHY: Everyone in a region has to share the same weather, and rain has to land in the right places and never
 * indoors.
 * PRE: None.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class WeatherTest
{
	/** The dice seed. */
	private static final long DICE_SEED = 7;
	/** One frame, in seconds (Particles.MAX_STEP, the most a frame counts). */
	private static final double FRAME_SECONDS = Particles.MAX_STEP;
	/** Where you stand, in local units. */
	private static final double PLAYER_SPOT = 6400;
	/** The Particle density at 100%. */
	private static final double NORMAL_SIZE = 1;
	/** How long the rain checks run, in seconds. */
	private static final double RAIN_WATCH_SECONDS = 2;
	/** How many tiles each side the all-roofed shelter map covers. */
	private static final int SHELTER_SIZE = 200;
	/** How many times the normal rain reach the view reaches in the wide-view test. */
	private static final double WIDE_VIEW_TIMES = 2;
	/** Half the fade, for the fade check. */
	private static final double HALF_FADE = 0.5;
	/** A tile in Zanaris, another realm with no weather. */
	private static final int ZANARIS_X = 2412;
	private static final int ZANARIS_Y = 4434;
	/**
	 * Towns, three numbers each (world x, world y, climate ordinal): Lumbridge, the Wilderness, Canifis, Pollnivneach,
	 * Al Kharid, Brimhaven, Rellekka, Lletya, Civitas and Edgeville (just south of the Wilderness).
	 */
	private static final int[] TOWN_CLIMATES =
	{
		3222, 3218, 0, 3100, 3700, 2, 3494, 3488, 1, 3359, 2970, 3, 3293, 3180, 3, 2760, 3178, 4, 2660, 3660, 5,
		2341, 3171, 6, 1680, 3100, 7, 3094, 3491, 0
	};
	private static final int TOWN_STRIDE = 3;
	/**
	 * Locked forecasts, four numbers each (world x, world y, epoch seconds, sky ordinal), eight of each sky, worked
	 * out by the demo's separate copy of the rules. If one fails, a change has altered the weather: if that was meant,
	 * work the values out again with the demo; if not, change the code back.
	 */
	private static final long[] LOCKED_FORECASTS =
	{
		3222, 3218, 1800240660L, 0, 3494, 3488, 1800308847L, 0, 3100, 3700, 1800347620L, 0,
		3359, 2970, 1800246008L, 0, 2760, 3178, 1800127015L, 0, 2660, 3660, 1800228627L, 0,
		2340, 3170, 1800276759L, 0, 1680, 3100, 1800291466L, 0, 3222, 3218, 1800290129L, 1,
		3494, 3488, 1800175147L, 1, 3494, 3488, 1800528115L, 1, 2760, 3178, 1800017381L, 1,
		2660, 3660, 1800073535L, 1, 2340, 3170, 1800014707L, 1, 2340, 3170, 1800286118L, 1,
		1680, 3100, 1800030751L, 1, 3222, 3218, 1800280770L, 2, 3494, 3488, 1800290129L, 2,
		3100, 3700, 1800275422L, 2, 2760, 3178, 1800030751L, 2, 2760, 3178, 1800336924L, 2,
		2660, 3660, 1800080220L, 2, 2660, 3660, 1800457254L, 2, 1680, 3100, 1800276759L, 2
	};
	private static final int LOCKED_STRIDE = 4;
	private static final int LOCKED_TIME = 2;
	private static final int LOCKED_SKY = 3;
	/** How close two worked-out numbers must be. */
	private static final double CLOSE_ENOUGH = 1e-9;
	/** How many world tiles each way the puddle check looks over, and how far the puddle share may stray. */
	private static final int PUDDLE_SPAN = 100;
	private static final double SHARE_SLACK = 0.02;
	/** How many tiles the roof edge map covers, and the roofed block inside it, from ROOF_FROM to ROOF_TO. */
	private static final int EAVE_MAP = 9;
	private static final int ROOF_FROM = 3;
	private static final int ROOF_TO = 5;
	/** A three-by-three roofed block has this many open sides around it. */
	private static final int BLOCK_EDGES = 12;
	/** Words that would mean Weather reads another player, an NPC or any character. */
	private static final String[] ACTOR_WORDS =
	{
		"Actor", "Player", "NPC", "getPlayers", "getNpcs", "getLocalPlayer", "getInteracting"
	};
	/** The first spell of a Lumbridge front that peaks at rain, and its skies spell by spell. */
	private static final long RAIN_FRONT = 1_800_027_544L;
	private static final Weather.Sky[] RAIN_FRONT_SKIES =
	{
		Weather.Sky.DRIZZLE, Weather.Sky.RAIN, Weather.Sky.RAIN, Weather.Sky.RAIN, Weather.Sky.RAIN,
		Weather.Sky.DRIZZLE
	};

	/**
	 * WHAT: Towns sit in the right climate, other realms have no weather, the forecast matches the locked values,
	 * and a wet front builds and eases.
	 * FUNCTION: placeAt() and climateOf() for a town in each region, then Zanaris; forecast() for every entry of
	 * LOCKED_FORECASTS, then for each spell of RAIN_FRONT in Lumbridge.
	 * WHY: The weather is shared by every player, so the regions must be right and it must never change by
	 * accident.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void forecastIsLocked()
	{
		for (int i = 0; i < TOWN_CLIMATES.length; i += TOWN_STRIDE)
		{
			int x = TOWN_CLIMATES[i];
			int y = TOWN_CLIMATES[i + 1];
			assertEquals(x + "," + y, Weather.Climate.values()[TOWN_CLIMATES[i + 2]],
				Weather.climateOf(Weather.placeAt(x, y)));
		}
		assertEquals(Weather.NO_PLACE, Weather.placeAt(ZANARIS_X, ZANARIS_Y));
		assertEquals(Weather.Sky.CLEAR, Weather.forecast(ZANARIS_X, ZANARIS_Y, RAIN_FRONT));
		for (int i = 0; i < LOCKED_FORECASTS.length; i += LOCKED_STRIDE)
		{
			long time = LOCKED_FORECASTS[i + LOCKED_TIME];
			assertEquals(String.valueOf(time), Weather.Sky.values()[(int) LOCKED_FORECASTS[i + LOCKED_SKY]],
				Weather.forecast((int) LOCKED_FORECASTS[i], (int) LOCKED_FORECASTS[i + 1], time));
		}
		for (int spell = 0; spell < RAIN_FRONT_SKIES.length; spell++)
		{
			assertEquals(RAIN_FRONT_SKIES[spell],
				Weather.forecast(TOWN_CLIMATES[0], TOWN_CLIMATES[1], RAIN_FRONT + spell * Weather.SPELL_SECONDS));
		}
	}

	/**
	 * WHAT: A new sky snaps in after clear(), then later skies fade out and in.
	 * FUNCTION: Plans rain, then drizzle, and watches the strength over FADE_SECONDS.
	 * WHY: You arrive in the weather after a teleport, but it never jumps while you stand there.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void skiesSnapThenFade()
	{
		Weather weather = new Weather();
		weather.plan(Weather.Sky.RAIN);
		assertEquals(1, weather.strengthOf(Weather.Sky.RAIN), 0);
		weather.plan(Weather.Sky.DRIZZLE);
		run(weather, new Particles(DICE_SEED), new Ambience(), Weather.FADE_SECONDS * HALF_FADE);
		assertEquals(HALF_FADE, weather.strengthOf(Weather.Sky.RAIN), FRAME_SECONDS);
		run(weather, new Particles(DICE_SEED), new Ambience(), Weather.FADE_SECONDS * 2);
		assertEquals(1, weather.strengthOf(Weather.Sky.DRIZZLE), 0);
		weather.clear();
		assertEquals(0, weather.strengthOf(Weather.Sky.CLEAR), 0);
	}

	/**
	 * WHAT: Rain lands in a circle around you, never on a roofed tile, and not over snowy ground.
	 * FUNCTION: Runs rain in the open and checks every landed drop lies within reach; then under roofs everywhere,
	 * then over snow, where only flakes may fall.
	 * WHY: Rain indoors would look broken, and a square of rain would show its corners.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void rainLandsInACircleButNeverIndoors()
	{
		Ambience open = new Ambience();
		Weather weather = new Weather();
		weather.plan(Weather.Sky.RAIN);
		Particles particles = new Particles(DICE_SEED);
		run(weather, particles, open, RAIN_WATCH_SECONDS);
		double reach = open.spawnArea() * Weather.RAIN_REACH;
		assertTrue(particles.getLive().stream().anyMatch(p -> p.kind == Particles.Kind.RAIN && p.z == 0));
		assertTrue(particles.getLive().stream().filter(p -> p.kind == Particles.Kind.RAIN && p.z == 0)
			.allMatch(p -> Math.hypot(p.x - PLAYER_SPOT, p.y - PLAYER_SPOT) <= reach + 1));

		boolean[][] roofs = new boolean[SHELTER_SIZE][SHELTER_SIZE];
		for (boolean[] column : roofs)
		{
			Arrays.fill(column, true);
		}
		weather.setShelter(0, 0, roofs);
		Particles dry = new Particles(DICE_SEED);
		run(weather, dry, open, RAIN_WATCH_SECONDS);
		assertTrue(dry.getLive().isEmpty());

		weather.setShelter(0, 0, new boolean[0][0]);
		Ambience snowy = new Ambience();
		snowy.set(1, 0, 0, new ArrayList<>(), new ArrayList<>());
		Particles white = new Particles(DICE_SEED);
		run(weather, white, snowy, RAIN_WATCH_SECONDS);
		assertFalse(white.getLive().isEmpty());
		assertTrue(white.getLive().stream().allMatch(p -> p.kind == Particles.Kind.FLAKE));
	}

	/**
	 * WHAT: Checks rain fills a wider view, never lands out of sight, and forgets the view when cleared.
	 * FUNCTION: Sets the reach to WIDE_VIEW_TIMES the normal one and checks reach() and that drops land past the
	 * normal reach; then runs with a Sight that sees nothing and expects no drops; then clear() and checks reach() is
	 * back to normal.
	 * WHY: World #4: rain stopped short of the edge of the view.
	 * PRE: None.
	 * POST: Nothing kept.
	 * RETURN: Nothing.
	 * THROWS: AssertionError if any check fails.
	 */
	@Test
	public void rainFillsTheViewButOnlyWhereSeen()
	{
		Ambience open = new Ambience();
		Weather weather = new Weather();
		weather.plan(Weather.Sky.RAIN);
		double normal = open.spawnArea() * Weather.RAIN_REACH;
		assertTrue(weather.isRaining());
		weather.setReach(normal * WIDE_VIEW_TIMES);
		assertEquals(normal * WIDE_VIEW_TIMES, weather.reach(open), 0);
		Particles particles = new Particles(DICE_SEED);
		run(weather, particles, open, RAIN_WATCH_SECONDS);
		assertTrue(particles.getLive().stream().anyMatch(p -> p.kind == Particles.Kind.RAIN
			&& Math.hypot(p.x - PLAYER_SPOT, p.y - PLAYER_SPOT) > normal));

		Particles hidden = new Particles(DICE_SEED);
		for (double t = 0; t < RAIN_WATCH_SECONDS; t += FRAME_SECONDS)
		{
			weather.frame(hidden, open, (x, y) -> false, PLAYER_SPOT, PLAYER_SPOT, FRAME_SECONDS, NORMAL_SIZE);
		}
		assertTrue(hidden.getLive().isEmpty());

		weather.clear();
		assertEquals(normal, weather.reach(open), 0);
	}

	/**
	 * WHAT: The sky tint follows the sky's strength, is lighter under a roof and stays faint in PvP areas.
	 * FUNCTION: Checks veil() at full rain, half strength, under a roof, in a PvP area and with a clear sky, then that
	 * a snapped rain sky gives RAIN's tint.
	 * WHY: The tint must never hide an attacker in the Wilderness or on PvP worlds.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void skyTintIsCappedInPvpAndLighterIndoors()
	{
		double rain = Weather.Sky.RAIN.veil;
		assertEquals(rain, Weather.veil(rain, 1, false, false), 0);
		assertEquals(rain * HALF_FADE, Weather.veil(rain, HALF_FADE, false, false), CLOSE_ENOUGH);
		assertEquals(rain * Weather.ROOFED_VEIL_SHARE, Weather.veil(rain, 1, true, false), CLOSE_ENOUGH);
		assertTrue(Weather.veil(rain, 1, false, true) <= Weather.PVP_VEIL_CAP);
		assertEquals(0, Weather.veil(Weather.Sky.CLEAR.veil, 1, false, false), 0);
		Weather weather = new Weather();
		weather.plan(Weather.Sky.RAIN);
		assertEquals(rain, weather.veil(false, false), 0);
		assertEquals(Weather.Sky.RAIN.veilColour, weather.veilColour());
	}

	/**
	 * WHAT: Weather never reads another player, an NPC or any character.
	 * FUNCTION: Reads Weather.java and checks none of ACTOR_WORDS appears in it.
	 * WHY: No Wilderness or PvP advantage: weather comes only from the forecast, your own spot, roofs, water and the
	 * ground, and rain on you is given your own spot and height by the overlay.
	 * PRE: Run from the project folder.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: IOException if the file can't be read; AssertionError when a check fails.
	 */
	@Test
	public void weatherNeverReadsOtherCharacters() throws IOException
	{
		String code = new String(Files.readAllBytes(Paths.get("src/main/java/com/immersiveworld/Weather.java")),
			StandardCharsets.UTF_8);
		for (String word : ACTOR_WORDS)
		{
			assertFalse(word, code.contains(word));
		}
	}

	/**
	 * WHAT: The ground soaks in the rain, dries slowly after, starts wet when you arrive in rain, and stays dry over
	 * snow.
	 * FUNCTION: Clears, then fades rain in from a clear sky and checks the wetness rises; turns it clear and checks it
	 * falls, slower than it rose; snaps into rain and checks it starts soaked; runs over snow and checks it dries.
	 * WHY: Puddles and drips should linger after the rain, and arriving in rain should find the ground wet.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void groundSoaksInRainAndDriesSlowly()
	{
		Ambience open = new Ambience();
		Weather weather = new Weather();
		weather.plan(Weather.Sky.CLEAR);
		weather.plan(Weather.Sky.RAIN);
		run(weather, new Particles(DICE_SEED), open, Weather.FADE_SECONDS + Weather.SOAK_SECONDS);
		double soaked = weather.wetness();
		assertTrue(soaked > HALF_FADE);
		assertTrue(weather.showing());
		weather.plan(Weather.Sky.CLEAR);
		run(weather, new Particles(DICE_SEED), open, Weather.FADE_SECONDS + Weather.SOAK_SECONDS);
		assertTrue(weather.wetness() > 0 && weather.wetness() < soaked);
		assertTrue(weather.showing());

		weather.clear();
		assertEquals(0, weather.wetness(), 0);
		assertTrue(weather.getPuddles().isEmpty() && !weather.showing());
		weather.plan(Weather.Sky.RAIN);
		assertEquals(1, weather.wetness(), 0);
		Ambience snowy = new Ambience();
		snowy.set(1, 0, 0, new ArrayList<>(), new ArrayList<>());
		run(weather, new Particles(DICE_SEED), snowy, RAIN_WATCH_SECONDS);
		assertTrue(weather.wetness() < 1);
	}

	/**
	 * WHAT: Puddles stay put and sit only on dirt and stone, and roof edges are found on every open side.
	 * FUNCTION: Checks puddleAt() gives the same puddle twice for a tile, none on sand, grass or snow, and about
	 * PUDDLE_SHARE of dirt tiles; then a roofed block in a small shelter map gives BLOCK_EDGES roof edges, all just
	 * outside it, and none once the whole map is roofed.
	 * WHY: Everyone should see the same puddles, and roofs should drip along their edges, never inside.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void puddlesStayPutAndRoofEdgesDrip()
	{
		int dirt = 0;
		int puddles = 0;
		for (int x = 0; x < PUDDLE_SPAN; x++)
		{
			for (int y = 0; y < PUDDLE_SPAN; y++)
			{
				double[] puddle = Weather.puddleAt(x, y, Surface.Kind.DIRT);
				dirt++;
				if (puddle != null)
				{
					puddles++;
					assertTrue(Arrays.equals(puddle, Weather.puddleAt(x, y, Surface.Kind.DIRT)));
				}
				assertNull(Weather.puddleAt(x, y, Surface.Kind.SAND));
				assertNull(Weather.puddleAt(x, y, Surface.Kind.GRASS));
				assertNull(Weather.puddleAt(x, y, Surface.Kind.SNOW));
			}
		}
		assertEquals(Weather.PUDDLE_SHARE, puddles / (double) dirt, SHARE_SLACK);

		boolean[][] roofs = roofBlock();
		List<double[]> eaves = Weather.eavesOf(roofs, 0, 0, EAVE_MAP / 2, EAVE_MAP);
		assertEquals(BLOCK_EDGES, eaves.size());
		for (double[] eave : eaves)
		{
			double tileX = Math.floor(eave[0] / Ground.TILE_SIZE);
			double tileY = Math.floor(eave[1] / Ground.TILE_SIZE);
			assertFalse(roofs[(int) tileX][(int) tileY]);
		}
		for (boolean[] column : roofs)
		{
			Arrays.fill(column, true);
		}
		assertTrue(Weather.eavesOf(roofs, 0, 0, EAVE_MAP / 2, EAVE_MAP).isEmpty());
	}

	/**
	 * WHAT: Rain on water rings instead of splashing, and roofs drip once the ground is wet.
	 * FUNCTION: Marks every tile as water and checks every landed drop is POOL_RAIN; then gives a roofed block and
	 * checks DRIPs fall from its edges while the ground is wet.
	 * WHY: Rain on a lake or puddle looks like rings on the water, and roofs shed the rain in drips.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void rainRingsOnWaterAndRoofsDrip()
	{
		Ambience open = new Ambience();
		Weather weather = new Weather();
		weather.plan(Weather.Sky.RAIN);
		boolean[][] lake = new boolean[SHELTER_SIZE][SHELTER_SIZE];
		for (boolean[] column : lake)
		{
			Arrays.fill(column, true);
		}
		weather.setPools(lake, new ArrayList<>());
		Particles particles = new Particles(DICE_SEED);
		run(weather, particles, open, RAIN_WATCH_SECONDS);
		assertTrue(particles.getLive().stream().anyMatch(p -> p.kind == Particles.Kind.POOL_RAIN));
		assertFalse(particles.getLive().stream().anyMatch(p -> p.kind == Particles.Kind.RAIN));

		int middle = (int) (PLAYER_SPOT / Ground.TILE_SIZE);
		boolean[][] roofs = roofBlock();
		weather.setShelter(middle - EAVE_MAP / 2, middle - EAVE_MAP / 2, roofs);
		Particles drips = new Particles(DICE_SEED);
		run(weather, drips, open, RAIN_WATCH_SECONDS);
		assertTrue(drips.getLive().stream().anyMatch(p -> p.kind == Particles.Kind.DRIP));
	}

	/**
	 * WHAT: A small shelter map with a roofed block in the middle.
	 * FUNCTION: EAVE_MAP tiles square, roofed from ROOF_FROM to ROOF_TO both ways.
	 * WHY: Shared by the roof edge tests.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the map
	 * THROWS: Nothing.
	 */
	private static boolean[][] roofBlock()
	{
		boolean[][] roofs = new boolean[EAVE_MAP][EAVE_MAP];
		for (int x = ROOF_FROM; x <= ROOF_TO; x++)
		{
			Arrays.fill(roofs[x], ROOF_FROM, ROOF_TO + 1, true);
		}
		return roofs;
	}

	/**
	 * WHAT: Runs weather frames, moving the particles.
	 * FUNCTION: frame() and update() every FRAME_SECONDS for the given time, at PLAYER_SPOT.
	 * WHY: Shared by the tests.
	 * PRE: None of the arguments are null.
	 * POST: The weather and particles have moved on.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void run(Weather weather, Particles particles, Ambience ambience, double seconds)
	{
		for (double t = 0; t < seconds; t += FRAME_SECONDS)
		{
			weather.frame(particles, ambience, (x, y) -> true, PLAYER_SPOT, PLAYER_SPOT, FRAME_SECONDS,
				NORMAL_SIZE);
			particles.update(FRAME_SECONDS);
		}
	}

	/** The sky tint goes from the sky's colour to the haze and back, as strong at each as Weather says. */
	@Test
	public void theSkyTintBlendsThroughTheHaze()
	{
		int sky = 0x203040;
		double strength = 0.4;
		Color top = WorldOverlay.veilAt(0, sky, strength);
		Color between = WorldOverlay.veilAt(Weather.CURTAIN_STOP / 2, sky, strength);
		Color haze = WorldOverlay.veilAt(Weather.CURTAIN_STOP, sky, strength);
		assertEquals(sky, top.getRGB() & 0xFFFFFF);
		assertEquals(Weather.CURTAIN_COLOUR & 0xFFFFFF, haze.getRGB() & 0xFFFFFF);
		assertEquals((top.getAlpha() + haze.getAlpha()) / 2, between.getAlpha(), 1);
		assertEquals(255 * strength, top.getAlpha(), 1);
		assertEquals(255 * strength * Weather.CURTAIN_SHARE, haze.getAlpha(), 1);
		assertEquals(255 * strength * Weather.VEIL_BOTTOM_SHARE, WorldOverlay.veilAt(1, sky, strength).getAlpha(), 1);
	}
}
