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
import java.util.List;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.WorldView;

/**
 * WHAT: The weather around you, chosen by the ground nearby.
 * FUNCTION: Snowfall in snowy places, sand wisps in deserts, pollen and butterflies over grass, embers and ash over
 * lava, glints on water, fireflies and mist over swamps, dust motes indoors and your breath in the cold.
 * 1. refresh() looks at the tiles within surveyRadius() once a game tick: how much is snow, sand, grass and indoor
 *    floor, and where the water, swamp, lava and roofed tiles are.
 * 2. spawn() runs every frame and adds particles at each kind's rate. Snow scales with how much snow is near,
 *    embers and glints with how many lava and water tiles; wisps and pollen keep a steady rate once there's enough
 *    of their ground. It then calls spawnLiving() for ash, butterflies, swamp life and dust.
 * 3. breath() puffs your breath out every few seconds while it's snowy.
 * 4. setRange() widens or narrows every reach for the Particle range setting. The rates grow with the area, so a
 *    wider range stays about as full, up to the ambient share of the particle limit.
 * WHY: Footsteps make the ground answer you; ambience makes the place feel alive while you stand still. Basing it on
 * the ground means it follows you anywhere, with no list of places to keep up to date.
 * PRE: Client thread. Positions are local units.
 * POST: Remembers the last survey, the wind and the spawn timers.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
@Singleton
class Ambience
{
	/** How far the survey reaches at the normal range, in tiles each way. */
	static final int SURVEY_RADIUS = 7;
	/** How far from you snow, wisps, pollen, ash and butterflies appear at normal range, in local units (6 tiles). */
	static final double SPAWN_AREA = 6 * Ground.TILE_SIZE;
	/** The most particles one kind adds in a single frame at the normal range, so a long frame can't flood. */
	static final int MAX_PER_FRAME = 8;

	// Snowfall.
	/** The share of snow nearby from which it snows. */
	static final double SNOW_SHARE = 0.35;
	/** The share of snow from which it snows instead of raining, and the lower one it goes on until. */
	static final double COLD_SHARE = 0.12;
	static final double THAW_SHARE = 0.06;
	/** How far from a water tile's middle effects may land: all of it in open water, and less beside a bank. */
	static final double OPEN_ROOM = Ground.TILE_SIZE / 2.0;
	static final double SHORE_ROOM = 20;
	/** Where in a water tile's numbers its room is. */
	private static final int ROOM_INDEX = 2;
	/** Flakes per second when everything nearby is snow. */
	static final double SNOW_RATE = 24;
	/** Flake start height range, in local units. */
	static final double FLAKE_LOW = 450;
	static final double FLAKE_HIGH = 650;
	/** Flake fall speed range, in local units per second. */
	static final double FLAKE_FALL_SLOW = 55;
	static final double FLAKE_FALL_FAST = 85;
	/** Sideways drift of a flake, either way, in local units per second. */
	static final double FLAKE_DRIFT = 14;
	/** Flake radius, in pixels. */
	static final float FLAKE_SIZE = 2.2f;
	/** Flakes live this many seconds past landing, so they always reach the ground. */
	static final double FLAKE_SPARE_SECONDS = 0.5;
	/** Flake colour: white. */
	static final int FLAKE_COLOUR = 0xFFFFFF;

	// Sand wisps.
	/** The share of sand nearby from which wisps blow (only away from water, so beaches stay calm). */
	static final double SAND_SHARE = 0.5;
	/** Wisps per second. */
	static final double WISP_RATE = 8;
	/** Wisp height range, in local units. */
	static final double WISP_LOW = 8;
	static final double WISP_HIGH = 40;
	/** Wisp speed range, in local units per second. */
	static final double WISP_SLOW = 160;
	static final double WISP_FAST = 240;
	/** Wisp life range, in seconds. */
	static final double WISP_SHORT = 1.0;
	static final double WISP_LONG = 1.6;
	/** The size every particle carries; the overlay draws a wisp from its own travel, so this isn't used to draw. */
	static final float WISP_SIZE = 26f;
	/** Wisp colour: paler than the sand, so the streaks show against it. */
	static final int WISP_COLOUR = 0xFBF1D6;
	/** How fast the wind turns, in radians per second. */
	static final double WIND_TURN = 0.05;

	// Pollen.
	/** The share of grass nearby from which pollen floats. */
	static final double GRASS_SHARE = 0.55;
	/** Motes per second. */
	static final double POLLEN_RATE = 4;
	/** Mote height range, in local units. */
	static final double POLLEN_LOW = 30;
	static final double POLLEN_HIGH = 150;
	/** How fast a mote wanders sideways, either way, in local units per second. */
	static final double POLLEN_WANDER = 12;
	/** Mote rise speed range, in local units per second. */
	static final double POLLEN_RISE_LOW = 4;
	static final double POLLEN_RISE_HIGH = 10;
	/** Mote life range, in seconds. */
	static final double POLLEN_SHORT = 3;
	static final double POLLEN_LONG = 5;
	/** The size every particle carries; the overlay draws motes at a fixed glow, so this isn't used to draw. */
	static final float POLLEN_SIZE = 2f;
	/** Mote colour: a pale yellow. */
	static final int POLLEN_COLOUR = 0xFFF3B0;

	// Embers.
	/** Embers per second for each lava tile nearby, and the most per second in all. */
	static final double EMBERS_PER_TILE = 0.5;
	static final double EMBER_MAX_RATE = 8;
	/** Ember rise speed range, in local units per second. */
	static final double EMBER_RISE_LOW = 60;
	static final double EMBER_RISE_HIGH = 110;
	/** Sideways drift of an ember, either way, in local units per second. */
	static final double EMBER_DRIFT = 15;
	/** Ember life range, in seconds. */
	static final double EMBER_SHORT = 1.2;
	static final double EMBER_LONG = 2.0;
	/** Ember radius, in pixels; its glow is a few times bigger. */
	static final float EMBER_SIZE = 2.4f;
	/** Ember colour: a hot orange. */
	static final int EMBER_COLOUR = 0xFF9A3C;

	// Water glints.
	/** Glints per second for each water tile nearby, and the most per second in all. */
	static final double GLINTS_PER_TILE = 0.25;
	static final double GLINT_MAX_RATE = 10;
	/** Glint life range, in seconds. */
	static final double GLINT_SHORT = 0.6;
	static final double GLINT_LONG = 1.0;
	/** How high a glint sits above the water, in local units. */
	static final double GLINT_HEIGHT = 2;
	/** How far a glint's arms reach at their brightest, in pixels. */
	static final float GLINT_SIZE = 4f;
	/** Glint colour: white. */
	static final int GLINT_COLOUR = 0xFFFFFF;

	// Falling ash.
	/** Lava tiles nearby from which ash falls. */
	static final int ASH_LAVA_TILES = 8;
	/** Ash flakes per second. */
	static final double ASH_RATE = 10;
	/** Ash fall speed range, in local units per second: slower and lighter than snow. */
	static final double ASH_FALL_SLOW = 30;
	static final double ASH_FALL_FAST = 50;
	/** Ash flake radius, in pixels. */
	static final float ASH_SIZE = 2f;
	/** Ash colour: a warm grey. */
	static final int ASH_COLOUR = 0x7D7873;

	// Butterflies.
	/** Butterflies per second over grassland. */
	static final double BUTTERFLY_RATE = 0.35;
	/** Butterfly height range, in local units. */
	static final double BUTTERFLY_LOW = 40;
	static final double BUTTERFLY_HIGH = 120;
	/** Butterfly speed range, in local units per second. */
	static final double BUTTERFLY_SLOW = 40;
	static final double BUTTERFLY_FAST = 70;
	/** Butterfly life range, in seconds. */
	static final double BUTTERFLY_SHORT = 7;
	static final double BUTTERFLY_LONG = 11;
	/** Butterfly wing length, in pixels. */
	static final float BUTTERFLY_SIZE = 6f;
	/** Butterfly colours: white, yellow, orange and blue. */
	static final int[] BUTTERFLY_COLOURS =
	{
		0xF2F2F2, 0xF5D547, 0xF08A3C, 0x7FB2F0
	};

	// Swamp fireflies and mist.
	/** Fireflies per second for each swamp tile nearby, and the most per second in all. */
	static final double FIREFLIES_PER_TILE = 0.15;
	static final double FIREFLY_MAX_RATE = 4;
	/** Firefly height range, in local units. */
	static final double FIREFLY_LOW = 20;
	static final double FIREFLY_HIGH = 90;
	/** Firefly speed range, in local units per second. */
	static final double FIREFLY_SLOW = 12;
	static final double FIREFLY_FAST = 25;
	/** Firefly life range, in seconds. */
	static final double FIREFLY_SHORT = 4;
	static final double FIREFLY_LONG = 7;
	/** Firefly core radius, in pixels; its glow is a few times bigger. */
	static final float FIREFLY_SIZE = 1.6f;
	/** Firefly colour: a yellow-green glow. */
	static final int FIREFLY_COLOUR = 0xD8F25A;
	/** Swamp mist puffs per second for each swamp tile nearby, and the most per second in all. */
	static final double SWAMP_MIST_PER_TILE = 0.08;
	static final double SWAMP_MIST_MAX_RATE = 2.5;
	/** Swamp mist height range, in local units: it hugs the water. */
	static final double SWAMP_MIST_LOW = 5;
	static final double SWAMP_MIST_HIGH = 25;
	/** Swamp mist drift speed along the wind, in local units per second. */
	static final double SWAMP_MIST_SLOW = 8;
	static final double SWAMP_MIST_FAST = 14;
	/** Swamp mist rise speed range, in local units per second. */
	static final double SWAMP_MIST_RISE_LOW = 2;
	static final double SWAMP_MIST_RISE_HIGH = 5;
	/** Swamp mist life range, in seconds. */
	static final double SWAMP_MIST_SHORT = 5;
	static final double SWAMP_MIST_LONG = 8;
	/** Swamp mist puff radius, in local units. */
	static final float SWAMP_MIST_SIZE = 70f;
	/** Swamp mist colour: a pale grey-green. */
	static final int SWAMP_MIST_COLOUR = 0xC9D6C2;

	// Indoor dust.
	/** The share of wooden or unknown floor nearby from which dust floats, so you're likely indoors. */
	static final double INDOOR_SHARE = 0.45;
	/** Dust motes per second indoors. */
	static final double INDOOR_DUST_RATE = 3;
	/** Dust mote height range, in local units. */
	static final double INDOOR_DUST_LOW = 40;
	static final double INDOOR_DUST_HIGH = 200;
	/** How fast a dust mote drifts, either way on each axis, in local units per second. */
	static final double INDOOR_DUST_DRIFT = 6;
	/** Dust mote life range, in seconds. */
	static final double INDOOR_DUST_SHORT = 4;
	static final double INDOOR_DUST_LONG = 7;
	/** The size every particle carries; motes are drawn at a fixed glow. */
	static final float INDOOR_DUST_SIZE = 1f;
	/** Dust mote colour: a warm white, like dust in a sunbeam. */
	static final int INDOOR_DUST_COLOUR = 0xFFF1D0;

	// Cold breath.
	/** Seconds between breaths in the cold. */
	static final double BREATH_EVERY = 2.8;
	/** Puffs in one breath. */
	static final int BREATH_PUFFS = 3;
	/** The mouth sits at this part of your height, this far in front of you, in local units. */
	static final double MOUTH_HEIGHT = 0.85;
	static final double MOUTH_REACH = 20;
	/** Breath speed range forward, and rise speed range, in local units per second. */
	static final double BREATH_SLOW = 25;
	static final double BREATH_FAST = 40;
	static final double BREATH_RISE_LOW = 6;
	static final double BREATH_RISE_HIGH = 12;
	/** How far the puffs of one breath spread sideways, in radians either way. */
	static final double BREATH_SPREAD = 0.35;
	/** Breath life range, in seconds. */
	static final double BREATH_SHORT = 1.0;
	static final double BREATH_LONG = 1.4;
	/** Breath puff base radius, in local units; the overlay draws it from 0.4 to 1.6 times this as it grows. */
	static final float BREATH_SIZE = 14f;
	/** Breath colour: a cold white. */
	static final int BREATH_COLOUR = 0xF2F6FF;

	// Room for footsteps.
	/** The share of the particle limit that ambience and scenery may fill, so footsteps always have room. */
	static final double AMBIENT_SHARE = 0.7;
	/** The ambient limit for a Particles whose limit was never set (MAX_PARTICLES). */
	static final int AMBIENT_LIMIT = (int) Math.round(Particles.MAX_PARTICLES * AMBIENT_SHARE);

	// The last survey.
	private double snowShare;
	/** Whether it's cold enough for snow instead of rain. */
	private boolean cold;
	private double sandShare;
	private double grassShare;
	private double indoorShare;
	/** Centres of the roofed tiles near you, where indoor dust floats. */
	private final List<double[]> roofed = new ArrayList<>();
	private final List<double[]> swamp = new ArrayList<>();
	private final List<double[]> water = new ArrayList<>();
	private final List<double[]> lava = new ArrayList<>();

	// Spawn timers: part-particles carried from frame to frame, so slow rates still add up.
	private double snowDue;
	private double wispDue;
	private double pollenDue;
	private double emberDue;
	private double glintDue;
	private double ashDue;
	private double butterflyDue;
	private double fireflyDue;
	private double swampMistDue;
	private double indoorDustDue;
	// Seconds since your last breath.
	private double breathTimer;
	/** The Particle range as a scale, 1 being normal. */
	private double range = 1;
	// The wind's direction, in radians.
	private double wind;

	/**
	 * WHAT: Makes the ambience with no survey yet.
	 * FUNCTION: Nothing to set up; the fields start empty.
	 * WHY: Injected by RuneLite, one per plugin; tests make their own.
	 * PRE: None.
	 * POST: Nothing spawns until refresh() or set().
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	@Inject
	Ambience()
	{
	}

	/**
	 * WHAT: Which kinds of ambience are on.
	 * FUNCTION: Plain switches, read from the config by the overlay each frame.
	 * WHY: Each can be turned off on its own.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	static final class Switches
	{
		boolean snow;
		boolean wisps;
		boolean pollen;
		boolean embers;
		boolean glints;
		boolean ash;
		boolean butterflies;
		boolean swampLife;
		boolean dust;
		boolean breath;
	}

	/**
	 * WHAT: Forgets the survey and timers.
	 * FUNCTION: Clears the shares, tile lists and timers.
	 * WHY: After a new area loads, the old survey is wrong.
	 * PRE: Client thread.
	 * POST: Nothing spawns until the next refresh().
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void clear()
	{
		set(0, 0, 0, new ArrayList<>(), new ArrayList<>());
		snowDue = 0;
		wispDue = 0;
		pollenDue = 0;
		emberDue = 0;
		glintDue = 0;
		setIndoorsAndSwamp(0, new ArrayList<>(), new ArrayList<>());
		ashDue = 0;
		butterflyDue = 0;
		fireflyDue = 0;
		swampMistDue = 0;
		indoorDustDue = 0;
		breathTimer = 0;
	}

	/**
	 * WHAT: Sets the survey directly.
	 * FUNCTION: Stores the shares and copies the tile centres.
	 * WHY: refresh() uses it, and tests can give a survey without a client.
	 * PRE: Shares are 0 to 1; each tile is {x, y} in local units, and water may add its room (see roomIn()).
	 * POST: The survey is replaced.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if a list is null.
	 */
	void set(double snow, double sand, double grass, List<double[]> waterTiles, List<double[]> lavaTiles)
	{
		snowShare = Motion.clamp(snow);
		sandShare = Motion.clamp(sand);
		grassShare = Motion.clamp(grass);
		cold = snowShare >= (cold ? THAW_SHARE : COLD_SHARE);
		water.clear();
		water.addAll(Checks.notNull(waterTiles, "waterTiles"));
		lava.clear();
		lava.addAll(Checks.notNull(lavaTiles, "lavaTiles"));
	}

	/**
	 * WHAT: Sets the indoor share, the roofed tiles and the swamp tiles directly.
	 * FUNCTION: Stores the share and copies the tile centres.
	 * WHY: refresh() uses it, and tests can give a survey without a client.
	 * PRE: indoor is 0 to 1; each tile is {x, y} in local units.
	 * POST: That part of the survey is replaced.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if roofedTiles or swampTiles is null.
	 */
	void setIndoorsAndSwamp(double indoor, List<double[]> roofedTiles, List<double[]> swampTiles)
	{
		indoorShare = Motion.clamp(indoor);
		roofed.clear();
		roofed.addAll(Checks.notNull(roofedTiles, "roofedTiles"));
		swamp.clear();
		swamp.addAll(Checks.notNull(swampTiles, "swampTiles"));
	}

	/**
	 * WHAT: Whether ambience may add more particles.
	 * FUNCTION: Compares the live count with AMBIENT_SHARE of the particle limit (AMBIENT_LIMIT by default).
	 * WHY: Weather and scenery are background; footsteps always get the last of the room.
	 * PRE: Client thread; particles isn't null.
	 * POST: Nothing changes.
	 * RETURN: true while fewer than that many are alive
	 * THROWS: Nothing.
	 */
	static boolean hasAmbientRoom(Particles particles)
	{
		return particles.getLive().size() < Math.round(particles.getLimit() * AMBIENT_SHARE);
	}

	/**
	 * WHAT: The centres of the open water tiles from the last survey.
	 * FUNCTION: A read-only view of the list.
	 * WHY: Caves puts fish only in pools the survey really found.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the tile centres, in local units
	 * THROWS: Nothing.
	 */
	List<double[]> getWater()
	{
		return Collections.unmodifiableList(water);
	}

	/**
	 * WHAT: Whether the ground here is snowy enough to snow on.
	 * FUNCTION: The snow share against SNOW_SHARE.
	 * WHY: The everyday snowfall and your breath need plenty of snow about. Weather goes by isCold() instead.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when snowy
	 * THROWS: Nothing.
	 */
	boolean isSnowy()
	{
		return snowShare >= SNOW_SHARE;
	}

	/**
	 * WHAT: Whether it's cold enough here for snow instead of rain.
	 * FUNCTION: True once COLD_SHARE of the ground is snow, until less than THAW_SHARE is.
	 * WHY: Snowy places have paths, rocks and buildings too, so it rained on their snow (World #8). Two limits stop it
	 * switching back and forth as you walk along the edge of a snowfield.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when cold
	 * THROWS: Nothing.
	 */
	boolean isCold()
	{
		return cold;
	}

	/**
	 * WHAT: How far from a water tile's middle there's water for sure.
	 * FUNCTION: The tile's third number: half a tile when it's open water all round, SHORE_ROOM beside a bank, and 0
	 * for a tile with a bank across it. A tile without one counts as open water.
	 * WHY: Light and rings stay this close to the middle, so they never land on the grass beside the water.
	 * PRE: tile is from getWater() or getSwamp().
	 * POST: Nothing changes.
	 * RETURN: the room, in local units
	 * THROWS: Nothing.
	 */
	static double roomIn(double[] tile)
	{
		return tile.length > ROOM_INDEX ? tile[ROOM_INDEX] : OPEN_ROOM;
	}

	/**
	 * WHAT: How much of the ground here is snow.
	 * FUNCTION: The snow share from the last survey.
	 * WHY: The HD look snows harder the more snow there is, as spawn() does.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the share, 0 to 1
	 * THROWS: Nothing.
	 */
	double getSnowShare()
	{
		return snowShare;
	}

	/**
	 * WHAT: Whether the ground here is sandy enough for sand to blow.
	 * FUNCTION: The sand share against SAND_SHARE.
	 * WHY: The HD look asks the same question as spawn().
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when sandy
	 * THROWS: Nothing.
	 */
	boolean isSandy()
	{
		return sandShare >= SAND_SHARE;
	}

	/**
	 * WHAT: Whether the ground here is green enough for a meadow.
	 * FUNCTION: The grass share against GRASS_SHARE.
	 * WHY: The HD look asks the same question as spawn().
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when grassy
	 * THROWS: Nothing.
	 */
	boolean isGrassy()
	{
		return grassShare >= GRASS_SHARE;
	}

	/**
	 * WHAT: Whether this is a room.
	 * FUNCTION: The indoor share against INDOOR_SHARE.
	 * WHY: The HD look asks the same question as spawn().
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when indoors
	 * THROWS: Nothing.
	 */
	boolean isIndoors()
	{
		return indoorShare >= INDOOR_SHARE;
	}

	/**
	 * WHAT: The centres of the lava tiles from the last survey.
	 * FUNCTION: A read-only view of the list.
	 * WHY: The HD look puts embers and bubbles on them.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the tile centres, in local units
	 * THROWS: Nothing.
	 */
	List<double[]> getLava()
	{
		return Collections.unmodifiableList(lava);
	}

	/**
	 * WHAT: The centres of the swamp water tiles from the last survey.
	 * FUNCTION: A read-only view of the list.
	 * WHY: The HD look puts fireflies and mist on them.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the tile centres, in local units
	 * THROWS: Nothing.
	 */
	List<double[]> getSwamp()
	{
		return Collections.unmodifiableList(swamp);
	}

	/**
	 * WHAT: The centres of the tiles under a roof from the last survey.
	 * FUNCTION: A read-only view of the list.
	 * WHY: The HD look puts dust in the light on them.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the tile centres, in local units
	 * THROWS: Nothing.
	 */
	List<double[]> getRoofed()
	{
		return Collections.unmodifiableList(roofed);
	}

	/**
	 * WHAT: Sets how far the ambience reaches.
	 * FUNCTION: Stores the scale; surveyRadius(), spawnArea(), area() and perFrame() follow it.
	 * WHY: The Particle range setting, read once a tick by the plugin.
	 * PRE: Client thread.
	 * POST: The next refresh() and spawn() use the new reach.
	 * RETURN: Nothing.
	 * THROWS: IllegalArgumentException if scale isn't a number above 0.
	 */
	void setRange(double scale)
	{
		range = Checks.above(scale, 0, "scale");
	}

	/**
	 * WHAT: How far the survey reaches now, in tiles each way.
	 * FUNCTION: SURVEY_RADIUS times the range, rounded.
	 * WHY: Water, lava and swamp effects come from surveyed tiles, so they reach as far as the range.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the radius, at least 1
	 * THROWS: Nothing.
	 */
	int surveyRadius()
	{
		return Math.max(1, (int) Math.round(SURVEY_RADIUS * range));
	}

	/**
	 * WHAT: How far from you snow, wisps, pollen, ash, butterflies, drips, bats and pool fish appear now, in local
	 * units each way.
	 * FUNCTION: SPAWN_AREA times the range.
	 * WHY: The overlay also fades those particles out towards this edge, so the square they fill has no hard rim.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the reach
	 * THROWS: Nothing.
	 */
	double spawnArea()
	{
		return SPAWN_AREA * range;
	}

	/**
	 * WHAT: How many times bigger the spawn area is than normal.
	 * FUNCTION: The range squared.
	 * WHY: Rates and caps grow with the area, so a wider range is about as full, up to the particle limit.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the area scale
	 * THROWS: Nothing.
	 */
	double area()
	{
		return range * range;
	}

	/**
	 * WHAT: The most particles one kind adds in a single frame now.
	 * FUNCTION: MAX_PER_FRAME times area(), rounded up.
	 * WHY: A wider range spawns more each second, so it may spawn more each frame too.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the count, at least 1
	 * THROWS: Nothing.
	 */
	int perFrame()
	{
		return Math.max(1, (int) Math.ceil(MAX_PER_FRAME * area()));
	}

	/**
	 * WHAT: Surveys the ground around a scene tile.
	 * FUNCTION: Reads every tile within surveyRadius() through ground, counts snow, sand and grass among the tiles that
	 * are some kind of ground, and keeps the centres of water, swamp and lava tiles. Wooden and NONE floors count
	 * towards the indoor share, out of every tile looked at. Tiles the game marks as under a roof, within
	 * the reach of spawnArea(), are kept for indoor dust, carpeted and unknown floors included.
	 * WHY: Once a tick is plenty; the ground doesn't change.
	 * PRE: Client thread; ground and view aren't null.
	 * POST: The survey is replaced.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void refresh(Ground ground, WorldView view, int sceneX, int sceneY)
	{
		int counted = 0;
		int snow = 0;
		int sand = 0;
		int grass = 0;
		int indoor = 0;
		int looked = 0;
		List<double[]> waterTiles = new ArrayList<>();
		List<double[]> swampTiles = new ArrayList<>();
		List<double[]> lavaTiles = new ArrayList<>();
		List<double[]> roofedTiles = new ArrayList<>();
		int radius = surveyRadius();
		int dustRadius = (int) (spawnArea() / Ground.TILE_SIZE);
		for (int dx = -radius; dx <= radius; dx++)
		{
			for (int dy = -radius; dy <= radius; dy++)
			{
				int x = sceneX + dx;
				int y = sceneY + dy;
				Surface.Kind kind = ground.kindAt(view, x, y);
				looked++;
				if (kind == Surface.Kind.NONE || kind == Surface.Kind.WOOD)
				{
					indoor++;
				}
				double[] centre =
				{
					x * Ground.TILE_SIZE + Ground.TILE_SIZE / 2.0, y * Ground.TILE_SIZE + Ground.TILE_SIZE / 2.0,
					kind == Surface.Kind.WATER ? roomAt(ground, view, x, y) : 0
				};
				if (Math.abs(dx) <= dustRadius && Math.abs(dy) <= dustRadius && underRoof(view, x, y))
				{
					roofedTiles.add(centre);
				}
				if (kind == Surface.Kind.NONE)
				{
					continue;
				}
				counted++;
				switch (kind)
				{
					case SNOW:
						snow++;
						break;
					case SAND:
						sand++;
						break;
					case GRASS:
						grass++;
						break;
					case WATER:
						if (ground.swampAt(view, x, y))
						{
							swampTiles.add(centre);
						}
						else
						{
							waterTiles.add(centre);
						}
						break;
					case LAVA:
						lavaTiles.add(centre);
						break;
					default:
						break;
				}
			}
		}
		double total = Math.max(1, counted);
		set(snow / total, sand / total, grass / total, waterTiles, lavaTiles);
		setIndoorsAndSwamp(indoor / (double) Math.max(1, looked), roofedTiles, swampTiles);
	}

	/**
	 * WHAT: How far from a water tile's middle there's water for sure.
	 * FUNCTION: 0 when the tile has a bank across it, OPEN_ROOM when it and its eight neighbours are water from edge
	 * to edge, otherwise SHORE_ROOM.
	 * WHY: See roomIn().
	 * PRE: Client thread; the tile is water.
	 * POST: The ground cache may fill in.
	 * RETURN: the room, in local units
	 * THROWS: Nothing.
	 */
	private static double roomAt(Ground ground, WorldView view, int x, int y)
	{
		if (!ground.fullWaterAt(view, x, y))
		{
			return 0;
		}
		for (int dx = -1; dx <= 1; dx++)
		{
			for (int dy = -1; dy <= 1; dy++)
			{
				if (!ground.fullWaterAt(view, x + dx, y + dy))
				{
					return SHORE_ROOM;
				}
			}
		}
		return OPEN_ROOM;
	}

	/**
	 * WHAT: Whether the game marks a scene tile as under a roof.
	 * FUNCTION: Passes the view's tile settings and plane to Occlusion.underRoof().
	 * WHY: Indoor dust should stay inside, not drift over the street outside the window.
	 * PRE: Client thread; view isn't null.
	 * POST: Nothing changes.
	 * RETURN: true when it's under a roof; false when it isn't or is outside the scene
	 * THROWS: Nothing.
	 */
	private static boolean underRoof(WorldView view, int sceneX, int sceneY)
	{
		return Occlusion.underRoof(view.getTileSettings(), view.getPlane(), sceneX, sceneY);
	}

	/**
	 * WHAT: Adds this frame's ambience particles around (x, y).
	 * FUNCTION: For each kind that's on and has enough of its ground nearby, adds rate * amount * step to its timer
	 * (step is dt capped at Particles.MAX_STEP; snow also times its share; weather spread over the area also times
	 * area(), and the per-tile caps grow with it) and makes a particle for each whole one, up to perFrame():
	 * - snow: flakes fall from above anywhere within spawnArea();
	 * - wisps: low streaks blow along the wind, which turns slowly (deserts only, not beside water);
	 * - pollen: pale motes wander and rise;
	 * - embers: sparks rise from random lava tiles;
	 * - glints: twinkles on random water tiles.
	 * Then spawnLiving() adds the living extras. Nothing is added while the ambient share of the limit is full.
	 * WHY: Called every frame, so the ambience is smooth at any frame rate.
	 * PRE: Client thread. dt is seconds; amount is the Particle density (1 is normal).
	 * POST: Particles are added; timers move on.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if particles or on is null.
	 */
	void spawn(Particles particles, Switches on, double x, double y, double dt, double amount)
	{
		Checks.notNull(particles, "particles");
		Checks.notNull(on, "on");
		double step = dt > 0 ? Math.min(dt, Particles.MAX_STEP) : 0;
		wind += WIND_TURN * step;
		if (!hasAmbientRoom(particles))
		{
			return;
		}
		double grow = area() * amount * step;
		int most = perFrame();
		boolean snowing = on.snow && snowShare >= SNOW_SHARE;
		snowDue = snowing ? snowDue + SNOW_RATE * snowShare * grow : 0;
		for (int i = 0; snowDue >= 1 && i < most; i++, snowDue--)
		{
			double z = particles.between(FLAKE_LOW, FLAKE_HIGH);
			double fall = particles.between(FLAKE_FALL_SLOW, FLAKE_FALL_FAST);
			particles.drift(Particles.Kind.FLAKE, x + spread(particles), y + spread(particles), z,
				particles.between(-FLAKE_DRIFT, FLAKE_DRIFT), particles.between(-FLAKE_DRIFT, FLAKE_DRIFT), -fall,
				z / fall + FLAKE_SPARE_SECONDS, FLAKE_SIZE, FLAKE_COLOUR);
		}
		boolean blowing = on.wisps && sandShare >= SAND_SHARE && water.isEmpty();
		wispDue = blowing ? wispDue + WISP_RATE * grow : 0;
		for (int i = 0; wispDue >= 1 && i < most; i++, wispDue--)
		{
			double speed = particles.between(WISP_SLOW, WISP_FAST);
			particles.drift(Particles.Kind.WISP, x + spread(particles), y + spread(particles),
				particles.between(WISP_LOW, WISP_HIGH), Math.cos(wind) * speed, Math.sin(wind) * speed, 0,
				particles.between(WISP_SHORT, WISP_LONG), WISP_SIZE, WISP_COLOUR);
		}
		boolean blooming = on.pollen && grassShare >= GRASS_SHARE;
		pollenDue = blooming ? pollenDue + POLLEN_RATE * grow : 0;
		for (int i = 0; pollenDue >= 1 && i < most; i++, pollenDue--)
		{
			particles.drift(Particles.Kind.MOTE, x + spread(particles), y + spread(particles),
				particles.between(POLLEN_LOW, POLLEN_HIGH), particles.between(-POLLEN_WANDER, POLLEN_WANDER),
				particles.between(-POLLEN_WANDER, POLLEN_WANDER), particles.between(POLLEN_RISE_LOW, POLLEN_RISE_HIGH),
				particles.between(POLLEN_SHORT, POLLEN_LONG), POLLEN_SIZE, POLLEN_COLOUR);
		}
		double emberRate = Math.min(EMBER_MAX_RATE * area(), lava.size() * EMBERS_PER_TILE);
		emberDue = on.embers && !lava.isEmpty() ? emberDue + emberRate * amount * step : 0;
		for (int i = 0; emberDue >= 1 && i < most; i++, emberDue--)
		{
			double[] tile = pick(particles, lava);
			particles.drift(Particles.Kind.EMBER, tile[0] + within(particles), tile[1] + within(particles), 0,
				particles.between(-EMBER_DRIFT, EMBER_DRIFT), particles.between(-EMBER_DRIFT, EMBER_DRIFT),
				particles.between(EMBER_RISE_LOW, EMBER_RISE_HIGH), particles.between(EMBER_SHORT, EMBER_LONG),
				EMBER_SIZE, EMBER_COLOUR);
		}
		double glintRate = Math.min(GLINT_MAX_RATE * area(), water.size() * GLINTS_PER_TILE);
		glintDue = on.glints && !water.isEmpty() ? glintDue + glintRate * amount * step : 0;
		for (int i = 0; glintDue >= 1 && i < most; i++, glintDue--)
		{
			double[] tile = pick(particles, water);
			double room = roomIn(tile);
			if (room > 0)
			{
				particles.single(Particles.Kind.GLINT, tile[0] + particles.between(-room, room),
					tile[1] + particles.between(-room, room), GLINT_HEIGHT, particles.between(GLINT_SHORT, GLINT_LONG),
					GLINT_SIZE, GLINT_COLOUR);
			}
		}
		spawnLiving(particles, on, x, y, step, amount);
	}

	/**
	 * WHAT: Adds this frame's ash, butterflies, swamp fireflies and mist, and indoor dust.
	 * FUNCTION: Works like the weather in spawn(), one timer per kind:
	 * - ash: grey flakes fall slowly when ASH_LAVA_TILES or more lava tiles are near;
	 * - butterflies: wander over grassland, flapping, in one of four colours;
	 * - fireflies: blink and wander low over swamp water;
	 * - swamp mist: wide pale puffs hug the swamp and drift with the wind;
	 * - dust: warm motes hang in the air over roofed tiles near you, when INDOOR_SHARE or more of the tiles near
	 *   you are wood or unknown.
	 * WHY: Keeps spawn() readable; these are the living extras on top of the weather.
	 * PRE: Client thread. step is the capped frame time in seconds; amount is the Particle density.
	 * POST: Particles may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void spawnLiving(Particles particles, Switches on, double x, double y, double step, double amount)
	{
		double grow = area() * amount * step;
		int most = perFrame();
		boolean ashing = on.ash && lava.size() >= ASH_LAVA_TILES;
		ashDue = ashing ? ashDue + ASH_RATE * grow : 0;
		for (int i = 0; ashDue >= 1 && i < most; i++, ashDue--)
		{
			double z = particles.between(FLAKE_LOW, FLAKE_HIGH);
			double fall = particles.between(ASH_FALL_SLOW, ASH_FALL_FAST);
			particles.drift(Particles.Kind.FLAKE, x + spread(particles), y + spread(particles), z,
				particles.between(-FLAKE_DRIFT, FLAKE_DRIFT), particles.between(-FLAKE_DRIFT, FLAKE_DRIFT), -fall,
				z / fall + FLAKE_SPARE_SECONDS, ASH_SIZE, ASH_COLOUR);
		}
		boolean meadow = on.butterflies && grassShare >= GRASS_SHARE;
		butterflyDue = meadow ? butterflyDue + BUTTERFLY_RATE * grow : 0;
		for (int i = 0; butterflyDue >= 1 && i < most; i++, butterflyDue--)
		{
			int colour = BUTTERFLY_COLOURS[(int) particles.between(0, BUTTERFLY_COLOURS.length)
				% BUTTERFLY_COLOURS.length];
			particles.wander(Particles.Kind.BUTTERFLY, x + spread(particles), y + spread(particles),
				particles.between(BUTTERFLY_LOW, BUTTERFLY_HIGH), particles.between(BUTTERFLY_SLOW, BUTTERFLY_FAST),
				particles.between(0, Particles.FULL_CIRCLE), particles.between(BUTTERFLY_SHORT, BUTTERFLY_LONG),
				BUTTERFLY_SIZE, colour);
		}
		double fireflyRate = Math.min(FIREFLY_MAX_RATE * area(), swamp.size() * FIREFLIES_PER_TILE);
		fireflyDue = on.swampLife && !swamp.isEmpty() ? fireflyDue + fireflyRate * amount * step : 0;
		for (int i = 0; fireflyDue >= 1 && i < most; i++, fireflyDue--)
		{
			double[] tile = pick(particles, swamp);
			particles.wander(Particles.Kind.FIREFLY, tile[0] + within(particles), tile[1] + within(particles),
				particles.between(FIREFLY_LOW, FIREFLY_HIGH), particles.between(FIREFLY_SLOW, FIREFLY_FAST),
				particles.between(0, Particles.FULL_CIRCLE), particles.between(FIREFLY_SHORT, FIREFLY_LONG),
				FIREFLY_SIZE, FIREFLY_COLOUR);
		}
		double mistRate = Math.min(SWAMP_MIST_MAX_RATE * area(), swamp.size() * SWAMP_MIST_PER_TILE);
		swampMistDue = on.swampLife && !swamp.isEmpty() ? swampMistDue + mistRate * amount * step : 0;
		for (int i = 0; swampMistDue >= 1 && i < most; i++, swampMistDue--)
		{
			double[] tile = pick(particles, swamp);
			double speed = particles.between(SWAMP_MIST_SLOW, SWAMP_MIST_FAST);
			particles.drift(Particles.Kind.MIST, tile[0] + within(particles), tile[1] + within(particles),
				particles.between(SWAMP_MIST_LOW, SWAMP_MIST_HIGH), Math.cos(wind) * speed, Math.sin(wind) * speed,
				particles.between(SWAMP_MIST_RISE_LOW, SWAMP_MIST_RISE_HIGH),
				particles.between(SWAMP_MIST_SHORT, SWAMP_MIST_LONG), SWAMP_MIST_SIZE, SWAMP_MIST_COLOUR);
		}
		boolean indoors = on.dust && indoorShare >= INDOOR_SHARE && !roofed.isEmpty();
		indoorDustDue = indoors ? indoorDustDue + INDOOR_DUST_RATE * amount * step : 0;
		for (int i = 0; indoorDustDue >= 1 && i < most; i++, indoorDustDue--)
		{
			double[] tile = pick(particles, roofed);
			particles.drift(Particles.Kind.MOTE, tile[0] + within(particles), tile[1] + within(particles),
				particles.between(INDOOR_DUST_LOW, INDOOR_DUST_HIGH),
				particles.between(-INDOOR_DUST_DRIFT, INDOOR_DUST_DRIFT),
				particles.between(-INDOOR_DUST_DRIFT, INDOOR_DUST_DRIFT),
				particles.between(-INDOOR_DUST_DRIFT, INDOOR_DUST_DRIFT),
				particles.between(INDOOR_DUST_SHORT, INDOOR_DUST_LONG), INDOOR_DUST_SIZE, INDOOR_DUST_COLOUR);
		}
	}

	/**
	 * WHAT: Your breath in the cold: a little white puff every few seconds on snowy ground.
	 * FUNCTION: While Cold breath is on and the snow share is at least SNOW_SHARE, a timer counts up; every
	 * BREATH_EVERY seconds it lets out about BREATH_PUFFS puffs (scaled by the Particle density, at least 1) from your
	 * mouth (MOUTH_HEIGHT of your height, MOUTH_REACH in front of you) that drift forward, fanning out by up to
	 * BREATH_SPREAD, and rise a little as they fade.
	 * WHY: Nothing says cold like seeing your breath.
	 * PRE: Client thread. (x, y) is where you stand and height how tall you are, in local units; facing is the way you
	 * face in radians, as atan2 of local y over local x; dt is in seconds; amount is the Particle density.
	 * POST: A few breath particles may be added.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if particles or on is null.
	 */
	void breath(Particles particles, Switches on, double x, double y, double height, double facing, double dt,
		double amount)
	{
		Checks.notNull(particles, "particles");
		Checks.notNull(on, "on");
		if (!on.breath || snowShare < SNOW_SHARE)
		{
			breathTimer = 0;
			return;
		}
		breathTimer += dt > 0 ? Math.min(dt, Particles.MAX_STEP) : 0;
		if (breathTimer < BREATH_EVERY || !hasAmbientRoom(particles))
		{
			return;
		}
		breathTimer = 0;
		double mouthX = x + Math.cos(facing) * MOUTH_REACH;
		double mouthY = y + Math.sin(facing) * MOUTH_REACH;
		int puffs = Math.max(1, (int) Math.round(BREATH_PUFFS * amount));
		for (int i = 0; i < puffs; i++)
		{
			double angle = facing + particles.between(-BREATH_SPREAD, BREATH_SPREAD);
			double speed = particles.between(BREATH_SLOW, BREATH_FAST);
			particles.drift(Particles.Kind.BREATH, mouthX, mouthY, height * MOUTH_HEIGHT, Math.cos(angle) * speed,
				Math.sin(angle) * speed, particles.between(BREATH_RISE_LOW, BREATH_RISE_HIGH),
				particles.between(BREATH_SHORT, BREATH_LONG), BREATH_SIZE, BREATH_COLOUR);
		}
	}

	/**
	 * WHAT: A random offset within spawnArea() either way.
	 * FUNCTION: particles.between(-spawnArea(), spawnArea()).
	 * WHY: Keeps the spawn lines short.
	 * PRE: None.
	 * POST: The dice move on.
	 * RETURN: the offset
	 * THROWS: Nothing.
	 */
	private double spread(Particles particles)
	{
		double reach = spawnArea();
		return particles.between(-reach, reach);
	}

	/**
	 * WHAT: A random tile from a list.
	 * FUNCTION: Picks an index with the particles' dice.
	 * WHY: Embers, glints, fireflies, swamp mist and indoor dust appear on random tiles of their kind.
	 * PRE: tiles isn't empty.
	 * POST: The random sequence moves on.
	 * RETURN: the tile centre
	 * THROWS: Nothing.
	 */
	private static double[] pick(Particles particles, List<double[]> tiles)
	{
		int index = (int) particles.between(0, tiles.size());
		return tiles.get(Math.min(index, tiles.size() - 1));
	}

	/**
	 * WHAT: A random offset that stays inside a tile.
	 * FUNCTION: Up to half a tile either way from the centre.
	 * WHY: Spreads embers, glints, fireflies, swamp mist and indoor dust across their tile.
	 * PRE: None.
	 * POST: The random sequence moves on.
	 * RETURN: the offset, in local units
	 * THROWS: Nothing.
	 */
	private static double within(Particles particles)
	{
		return particles.between(-Ground.TILE_SIZE / 2.0, Ground.TILE_SIZE / 2.0);
	}
}
