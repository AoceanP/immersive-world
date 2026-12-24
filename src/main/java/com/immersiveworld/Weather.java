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
 * WHAT: Weather fronts that roll through each region.
 * FUNCTION:
 * 1. forecast() picks the sky. Each region has a Climate; every hour a front arrives, clear or wet as the climate
 *    leans. A wet front builds from drizzle to its peak and eases off again over its six ten-minute spells.
 * 2. plan() takes that sky; the old one fades out over FADE_SECONDS before the new one fades in.
 * 3. frame() runs every frame: rain falls on a gusty wind across the ground you can see (setReach()), thinning
 *    softly at its rim and coming in sheets, never on a roofed tile; it rings on water and puddles, drips from roof
 *    edges, and soaks the ground, which dries slowly after (wetness()).
 * 4. veil() tints the sky, capped in PvP areas.
 * WHY: Weather that changes with the place makes walking somewhere feel like going somewhere. The sky comes only from
 * the clock and the place, and the rain only from your own spot, your own camera, the roofs and the ground, so
 * everyone in a region sees the same sky and it never reveals anyone. Nothing here reads another player or creature.
 * PRE: Client thread. Positions are local units; world x and y are game tiles.
 * POST: Remembers the sky, its strength, the wind, the wetness, the spawn timers and the maps of roofs, pools and
 * roof edges.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
@Singleton
class Weather
{
	// The forecast.
	/** How long one spell of weather lasts, in seconds; a front lasts FRONT_SPELLS spells. */
	static final long SPELL_SECONDS = 600;
	static final int FRONT_SPELLS = 6;
	static final long FRONT_SECONDS = SPELL_SECONDS * FRONT_SPELLS;
	/** Each region's clock runs this many seconds ahead of the one before it, so they don't all turn at once. */
	static final long SPELL_STAGGER = 97;
	/** World y from which the map is other realms (Zanaris, the Abyss, TzHaar), with no weather unless listed. */
	static final int SURFACE_TOP = 4160;
	/** How long the sky takes to fade out, or in, in seconds. */
	static final double FADE_SECONDS = 40;
	/** A wet front's sky in each spell, as DRIZZLE (1) or RAIN (2), never above its peak: it builds and eases. */
	private static final int[] WET_SHAPE =
	{
		1, 2, 2, 2, 2, 1
	};
	/** Added to the place for each roll, so whether a front is wet and how wet are separate dice. */
	static final int FAMILY_SALT = 100;
	static final int PEAK_SALT = 200;

	// The dice: the SplitMix64 mixer, so a front and a place always roll the same number.
	private static final long SPELL_GAMMA = 0x9E3779B97F4A7C15L;
	private static final long PLACE_GAMMA = 0x632BE59BD9B4E019L;
	private static final long MIX_ONE = 0xBF58476D1CE4E5B9L;
	private static final long MIX_TWO = 0x94D049BB133111EBL;
	private static final int SHIFT_ONE = 30;
	private static final int SHIFT_TWO = 27;
	private static final int SHIFT_THREE = 31;
	/** A double holds 53 bits of fraction; the top 53 bits of the hash over 2^53 give 0 to just under 1. */
	private static final int FRACTION_BITS = 53;
	private static final int LONG_BITS = 64;
	private static final double FRACTION_UNIT = 1.0 / (1L << FRACTION_BITS);

	// Wind, room and rain.
	/** How much a gust adds to or takes from the rain and wind, and how fast its two waves run, in radians/second. */
	static final double GUST_DEPTH = 0.35;
	static final double GUST_SPEED = 0.23;
	static final double GUST_SPEED_TWO = 0.61;
	/** How fast the wind turns, in radians per second. */
	static final double WIND_TURN = 0.03;
	/** The share of the particle limit the weather may fill, so the rest of the world keeps room. */
	static final double WEATHER_SHARE = 0.55;
	/** Even at the highest Weather density, it never fills more than this. */
	static final double MOST_SHARE = 0.9;
	/** Rain falls thick and fast, so it may add this many times Ambience.perFrame() in one frame. */
	static final int PER_FRAME_BOOST = 4;
	/**
	 * Rain reaches this many times Ambience.spawnArea() from you, or out to the edge of the view when that is further
	 * (see setReach()), thinning from RIM_FROM of the way out.
	 */
	static final double RAIN_REACH = 1.4;
	/** Rain thins out from this share of the way to its reach. */
	static final double RIM_FROM = 0.5;
	/** The edge of the view counts for rain out to this many tiles from you; the occluders follow it. */
	static final int MAX_RAIN_TILES = 32;
	/** Raindrop start height range, in local units. */
	static final double RAIN_LOW = 600;
	static final double RAIN_HIGH = 900;
	/** How long a drop's splash lasts once it lands, and its rings on water or a puddle, in seconds. */
	static final double SPLASH_SECONDS = 0.3;
	static final double POOL_SECONDS = 0.6;
	/** Each drop's size, from DROP_SMALL to DROP_BIG, sets how long and wide its streak is drawn, so drops vary. */
	static final float DROP_SMALL = 0.7f;
	static final float DROP_BIG = 1.3f;
	/** Raindrop colour: a pale blue grey. */
	static final int RAIN_COLOUR = 0xC9D6E3;

	// Snow, which falls instead of rain in the cold.
	/** Flakes a second in the heaviest snow, on top of the everyday snowfall. */
	static final double STORM_FLAKES = 40;
	/** Snow may add this many times Ambience.perFrame() in one frame. */
	static final int STORM_BOOST = 2;
	/** The ground stops being wet this quickly in the cold, in seconds. */
	static final double FREEZE_SECONDS = 8;
	/** Piles of snow take this many seconds of heavy snow to grow. */
	static final double DRIFT_SECONDS = 240;
	/** After the snow stops, they take this many seconds to sink back. */
	static final double SETTLE_SECONDS = 1200;

	// Gust sheets: bands of heavier rain that sweep downwind.
	/** The sheets are this far apart, in local units, move at this many radians a second and are this much heavier. */
	static final double SHEET_SPACING = 1280;
	static final double SHEET_SPEED = 0.9;
	static final double SHEET_DEPTH = 0.45;

	// The sky tint.
	/** The tint at the bottom of the view is this share of the tint at the top. */
	static final double VEIL_BOTTOM_SHARE = 0.4;
	/** The far curtain: a paler band of rain haze this far down the view, this share of the top's strength. */
	static final float CURTAIN_STOP = 0.45f;
	static final double CURTAIN_SHARE = 0.7;
	static final int CURTAIN_COLOUR = 0x8E99A4;
	/** Under a roof the tint is this share of the tint outside. */
	static final double ROOFED_VEIL_SHARE = 0.5;
	/** In PvP areas the tint is never stronger than this, so weather never hides an attacker. */
	static final double PVP_VEIL_CAP = 0.08;

	// Wet ground and puddles.
	/** The ground takes this many seconds of full rain to soak, and this many to dry once the rain stops. */
	static final double SOAK_SECONDS = 120;
	static final double DRY_SECONDS = 300;
	/** Puddles are looked for this many tiles each way from you. */
	static final int PUDDLE_TILES = 12;
	/** About this share of open dirt and stone tiles holds a puddle. */
	static final double PUDDLE_SHARE = 0.1;
	/** Added to the tile's y for each puddle roll, so whether a tile has one and its shape are separate dice. */
	static final int PUDDLE_SALT = 400;
	static final int PUDDLE_SHAPE_SALT = 500;
	static final int PUDDLE_TURN_SALT = 600;
	/** Puddles only lie on tiles whose corners are within this many local units of each other. */
	static final int PUDDLE_SLOPE = 16;
	/** Half a tile, in tiles: a tile's middle. */
	static final double HALF_TILE = 0.5;
	/** A full puddle's long radius, in local units, from PUDDLE_SMALL to PUDDLE_BIG; it's PUDDLE_WIDTH as wide. */
	static final double PUDDLE_SMALL = 28;
	static final double PUDDLE_BIG = 52;
	static final double PUDDLE_WIDTH = 0.6;
	/** A puddle starts at this share of its full size as the ground gets wet, and fills with the wetness. */
	static final double PUDDLE_MIN_FILL = 0.35;

	// Drips from roof edges.
	/** Roof edges are kept this many tiles each way from you. */
	static final int EAVE_TILES = 12;
	/** Drips per second for each roof edge at full wetness, and the most per second in all. */
	static final double EAVE_DRIPS_PER_EDGE = 0.3;
	static final double EAVE_DRIP_MAX_RATE = 14;
	/** A drip starts this far out from the roofed tile, in local units, spread this far along the edge either way. */
	static final double EAVE_INSET = 10;
	static final double EAVE_SPREAD = 48;
	/** Eave drips start this high, in local units. */
	static final double EAVE_LOW = 230;
	static final double EAVE_HIGH = 300;

	/**
	 * WHAT: Every kind of sky.
	 * FUNCTION: Each holds raindrops a second, then the slowest and fastest fall and the wind (local units a second),
	 * then the sky tint's strength at the top of the view (0 to 1) and its colour.
	 * WHY: One table holds every sky's numbers, so each is easy to tune.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	enum Sky
	{
		CLEAR(0, 0, 0, 0, 0, 0),
		DRIZZLE(220, 700, 850, 25, 0.14, 0x56616E),
		RAIN(600, 1000, 1250, 60, 0.24, 0x47525F);

		final double rain;
		final double fallSlow;
		final double fallFast;
		final double wind;
		final double veil;
		final int veilColour;

		/**
		 * WHAT: Makes one sky.
		 * FUNCTION: Stores its tuning.
		 * WHY: Enum constructor.
		 * PRE: See the enum.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Sky(double rain, double fallSlow, double fallFast, double wind, double veil, int veilColour)
		{
			this.rain = rain;
			this.fallSlow = fallSlow;
			this.fallFast = fallFast;
			this.wind = wind;
			this.veil = veil;
			this.veilColour = veilColour;
		}
	}

	/**
	 * WHAT: The weather a region tends to have.
	 * FUNCTION: The chance of each Sky, in Sky's order; chances are weighed against each other, so needn't add up
	 * to 1.
	 * WHY: Morytania should be gloomy and the desert dry.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	enum Climate
	{
		TEMPERATE(0.68, 0.12, 0.2),
		GLOOMY(0.6, 0.2, 0.2),
		WILD(0.6, 0.1, 0.3),
		ARID(1, 0, 0),
		TROPICAL(0.55, 0.05, 0.4),
		COLD(0.65, 0.1, 0.25),
		MISTY(0.55, 0.3, 0.15),
		WARM(0.75, 0.03, 0.22);

		/** One number per Sky, in Sky's order. */
		final double[] chances;

		/**
		 * WHAT: Makes one climate.
		 * FUNCTION: Stores its chances.
		 * WHY: Enum constructor.
		 * PRE: One chance per Sky.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Climate(double... chances)
		{
			this.chances = chances;
		}
	}

	/**
	 * WHAT: The stretches of the map with their own climate.
	 * FUNCTION: Each holds its Climate and its box in world tiles, west to east and south to north, both edges
	 * inclusive. The first that holds you decides, and its ordinal seeds its dice; anywhere else below SURFACE_TOP is
	 * temperate, at place Region.values().length.
	 * WHY: Regions are rough boxes, and a name per box keeps the table readable.
	 * PRE: west <= east and south <= north.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	enum Region
	{
		WILDERNESS(Climate.WILD, 2944, 3520, 3392, 3967),
		MORYTANIA(Climate.GLOOMY, 3395, 3150, 3905, 3615),
		DESERT(Climate.ARID, 3150, 2600, 3560, 3135),
		AL_KHARID(Climate.ARID, 3265, 3135, 3340, 3230),
		KARAMJA_WEST(Climate.TROPICAL, 2740, 2870, 2899, 3240),
		KARAMJA_EAST(Climate.TROPICAL, 2900, 2870, 2990, 3195),
		FELDIP_HILLS(Climate.TROPICAL, 2440, 2840, 2735, 3010),
		APE_ATOLL(Climate.TROPICAL, 2690, 2690, 2820, 2820),
		FOSSIL_ISLAND(Climate.TROPICAL, 3650, 3690, 3860, 3910),
		FREMENNIK(Climate.COLD, 2050, 3580, 2943, 3990),
		TIRANNWN(Climate.MISTY, 2140, 3020, 2370, 3340),
		PRIFDDINAS(Climate.MISTY, 3170, 5960, 3360, 6160),
		VARLAMORE(Climate.WARM, 1150, 2850, 1950, 3399);

		final Climate climate;
		final int west;
		final int south;
		final int east;
		final int north;

		/**
		 * WHAT: Makes one region.
		 * FUNCTION: Stores its climate and edges.
		 * WHY: Enum constructor.
		 * PRE: See the enum.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Region(Climate climate, int west, int south, int east, int north)
		{
			this.climate = climate;
			this.west = west;
			this.south = south;
			this.east = east;
			this.north = north;
		}
	}

	/** placeAt()'s answer where there's no weather. */
	static final int NO_PLACE = -1;

	/**
	 * WHAT: Where the weather sends its drops when the HD look is on.
	 * FUNCTION: Says how many more fit and which way the wind blows, and takes each drop and drip.
	 * WHY: The HD look has its own rain and its own wind.
	 * PRE: None.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	interface Shower
	{
		/**
		 * WHAT: How many more drops fit.
		 * FUNCTION: This share of the limit, less what's already alive.
		 * WHY: Rain must never crowd everything else out.
		 * PRE: share is 0 to 1.
		 * POST: Nothing changes.
		 * RETURN: how many, 0 or less when it's full
		 * THROWS: Nothing.
		 */
		long room(double share);

		/**
		 * WHAT: The way the wind blows.
		 * FUNCTION: The heading of the HD look's own wind.
		 * WHY: The rain should slant the same way the leaves fly.
		 * PRE: None.
		 * POST: Nothing changes.
		 * RETURN: the heading in radians
		 * THROWS: Nothing.
		 */
		double angle();

		/**
		 * WHAT: Takes a drip off a roof or a tree.
		 * FUNCTION: Drops it from z above (x, y).
		 * WHY: The HD look has drips of its own that splash.
		 * PRE: Local units; z is above 0.
		 * POST: The drip is falling, if there's room.
		 * RETURN: Nothing.
		 * THROWS: Nothing.
		 */
		void drip(double x, double y, double z);

		/**
		 * WHAT: Takes a raindrop.
		 * FUNCTION: Starts it z above the ground and upwind, so it lands at (landX, landY). Push is how windy it is, 1
		 * being full rain; pool is whether it lands in water; edge is how far from you the rain reaches.
		 * WHY: The HD look draws its own drops and splashes.
		 * PRE: Local units; z, fall (units a second) and edge are above 0.
		 * POST: The drop is falling, if there's room.
		 * RETURN: Nothing.
		 * THROWS: Nothing.
		 */
		void rain(double landX, double landY, double z, double fall, double push, boolean pool, double edge);

		/**
		 * WHAT: Takes a snowflake.
		 * FUNCTION: Starts it high above (x, y) to drift down; edge is how far from you the snow reaches.
		 * WHY: The HD look has flakes of its own.
		 * PRE: Local units; edge is above 0.
		 * POST: The flake is falling, if there's room.
		 * RETURN: Nothing.
		 * THROWS: Nothing.
		 */
		void snow(double x, double y, double edge);
	}

	/**
	 * WHAT: Says whether rain landing at a ground spot can be seen on screen.
	 * FUNCTION: The overlay projects the spot and the spot RAIN_HIGH above it; tests can say yes or no to everything.
	 * WHY: Rain that can't be seen is never made, so the particle limit goes where you can see.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Not applicable.
	 */
	@FunctionalInterface
	interface Sight
	{
		/**
		 * WHAT: Whether a ground spot is on screen.
		 * FUNCTION: Implemented by the caller.
		 * WHY: frame() asks before making each drop.
		 * PRE: (x, y) is in local units.
		 * POST: Nothing changes.
		 * RETURN: true when it's on screen
		 * THROWS: Nothing.
		 */
		boolean sees(double x, double y);
	}

	// The sky now, the one it's turning into, and how strong the one now is (0 to 1).
	private Sky current = Sky.CLEAR;
	private Sky target = Sky.CLEAR;
	private double strength;
	/** Whether the next plan() should start the sky at full, as after a teleport. */
	private boolean snap = true;
	// Seconds of weather so far, for the gusts, and the wind's direction in radians.
	private double clock;
	private double wind;
	/** Part-drops and part-drips carried from frame to frame. */
	private double rainDue;
	private double snowDue;
	private double eaveDue;
	/** How wet the ground is, 0 to 1: it soaks while it rains and dries slowly after. */
	private double wet;
	/** How deep the snow lies in its piles, 0 to 1: it grows while it snows and sinks slowly after. */
	private double drifts;
	/** Whether it's cold here, so what falls is snow. */
	private boolean cold;
	/** Whether it was cold before the last clear(), so the piles may be ones you've already seen. */
	private boolean wasCold;
	/** Whether the sky has just been set after a teleport, before the first frame. */
	private boolean arrived;
	/** How thick the weather is, 1 being normal, from setDensity(). */
	private double density = 1;
	/** How far the rain reaches this frame, in local units, from setReach(); 0 or less means the normal reach. */
	private double reach;
	// The roofed tiles near you, by scene tile from (shelterX, shelterY).
	private boolean[][] shelter = new boolean[0][0];
	private int shelterX;
	private int shelterY;
	// The water and puddle tiles, on the same grid as the shelter map, and the puddles and roof edges near you.
	private boolean[][] pools = new boolean[0][0];
	private List<double[]> puddles = new ArrayList<>();
	private List<double[]> eaves = new ArrayList<>();

	/**
	 * WHAT: Makes the weather, clear.
	 * FUNCTION: Nothing to set up.
	 * WHY: Injected by RuneLite, one per plugin; tests make their own.
	 * PRE: None.
	 * POST: Clear sky until plan().
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	@Inject
	Weather()
	{
	}

	/**
	 * WHAT: Sets how far the rain reaches, for weather that fills the view.
	 * FUNCTION: Stores the reach; reach() never goes below the normal reach.
	 * WHY: On a big window with a long draw distance, a fixed circle of rain left an edge you could see (World #4).
	 * PRE: reach is in local units; 0 or less means the normal reach.
	 * POST: reach() and frame() use it.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void setReach(double reach)
	{
		this.reach = reach;
	}

	/**
	 * WHAT: Sets how thick the weather is.
	 * FUNCTION: Stores it; frame() makes this many times the drops and flakes, and gives them as much more or less of
	 * the particle limit.
	 * WHY: The Weather density setting. Rain is the heaviest thing here to draw, so less of it helps a slow computer.
	 * PRE: Client thread.
	 * POST: The next frame() uses it.
	 * RETURN: Nothing.
	 * THROWS: IllegalArgumentException if thick isn't a number above 0.
	 */
	void setDensity(double thick)
	{
		density = Checks.above(thick, 0, "thick");
	}

	/**
	 * WHAT: How thick the weather is.
	 * FUNCTION: What setDensity() stored; 1 is normal.
	 * WHY: The haze under the rain follows it.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the density
	 * THROWS: Nothing.
	 */
	double getDensity()
	{
		return density;
	}

	/**
	 * WHAT: How deep the snow lies in its piles.
	 * FUNCTION: 0 for the little that always lies there to 1 after a long, heavy snowfall.
	 * WHY: SnowPiles sizes its piles by it.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the depth, 0 to 1
	 * THROWS: Nothing.
	 */
	double getDrifts()
	{
		return drifts;
	}

	/**
	 * WHAT: How far the rain reaches now, in local units.
	 * FUNCTION: The bigger of the normal reach (Ambience.spawnArea() times RAIN_REACH) and the reach set by
	 * setReach().
	 * WHY: Shared by frame(), the roof map, the edge fade and the occluders, so all four cover the same ground.
	 * PRE: ambience isn't null.
	 * POST: Nothing changes.
	 * RETURN: the reach
	 * THROWS: NullPointerException if ambience is null.
	 */
	double reach(Ambience ambience)
	{
		return Math.max(Checks.notNull(ambience, "ambience").spawnArea() * RAIN_REACH, reach);
	}

	/**
	 * WHAT: Whether rain is falling now.
	 * FUNCTION: True when the sky showing has rain and some strength, and it isn't falling as snow.
	 * WHY: The occluders only stretch out to the rain's reach while it's falling.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when it's raining
	 * THROWS: Nothing.
	 */
	boolean isRaining()
	{
		return strength > 0 && current.rain > 0 && !cold;
	}

	/**
	 * WHAT: Forgets the sky, timers, wetness, reach, shelter, pools and puddles, but not how deep the snow lies.
	 * FUNCTION: Back to a clear sky, and the next plan() starts its sky at full strength.
	 * WHY: After a teleport or logging in you arrive in the weather, rather than watching it roll in.
	 * PRE: Client thread.
	 * POST: Clear sky; snap is set.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void clear()
	{
		current = Sky.CLEAR;
		target = Sky.CLEAR;
		strength = 0;
		snap = true;
		rainDue = 0;
		snowDue = 0;
		eaveDue = 0;
		wet = 0;
		wasCold |= cold;
		cold = false;
		arrived = false;
		reach = 0;
		setShelter(0, 0, new boolean[0][0]);
		setPools(new boolean[0][0], new ArrayList<>());
	}

	/**
	 * WHAT: Which region holds a world tile.
	 * FUNCTION: The ordinal of the first Region that holds it; otherwise Region.values().length below SURFACE_TOP,
	 * else NO_PLACE.
	 * WHY: The place picks the climate and seeds the dice.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the place, or NO_PLACE in other realms with no weather
	 * THROWS: Nothing.
	 */
	static int placeAt(int x, int y)
	{
		for (Region r : Region.values())
		{
			if (x >= r.west && x <= r.east && y >= r.south && y <= r.north)
			{
				return r.ordinal();
			}
		}
		return y < SURFACE_TOP ? Region.values().length : NO_PLACE;
	}

	/**
	 * WHAT: The climate of a place.
	 * FUNCTION: Its Region's climate, or TEMPERATE past the list.
	 * WHY: forecast() and the tests read it.
	 * PRE: place is 0 or more.
	 * POST: Nothing changes.
	 * RETURN: the climate
	 * THROWS: Nothing.
	 */
	static Climate climateOf(int place)
	{
		return place < Region.values().length ? Region.values()[place].climate : Climate.TEMPERATE;
	}

	/**
	 * WHAT: The sky at a world tile at a moment.
	 * FUNCTION: The place's front and spell come from the moment plus its stagger (fronts are FRONT_SECONDS long).
	 * roll(front, place + FAMILY_SALT) picks whether the front is clear or wet from the climate's chances; a wet
	 * front rolls its peak with PEAK_SALT and follows WET_SHAPE up to it. Other realms are always clear.
	 * WHY: The same moment and place always give the same sky, so the weather is shared, and a front's shape makes
	 * rain build and ease off rather than jump between spells.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the sky
	 * THROWS: Nothing.
	 */
	static Sky forecast(int x, int y, long epochSeconds)
	{
		int place = placeAt(x, y);
		if (place == NO_PLACE)
		{
			return Sky.CLEAR;
		}
		long shifted = epochSeconds + place * SPELL_STAGGER;
		long front = Math.floorDiv(shifted, FRONT_SECONDS);
		int spell = (int) Math.floorMod(Math.floorDiv(shifted, SPELL_SECONDS), (long) FRONT_SPELLS);
		double[] chance = climateOf(place).chances;
		double drizzle = chance[Sky.DRIZZLE.ordinal()];
		double rain = chance[Sky.RAIN.ordinal()];
		if (pick(roll(front, place + FAMILY_SALT), chance[Sky.CLEAR.ordinal()], drizzle + rain) == 0)
		{
			return Sky.CLEAR;
		}
		int peak = 1 + pick(roll(front, place + PEAK_SALT), drizzle, rain);
		return Sky.values()[Math.min(WET_SHAPE[spell], peak)];
	}

	/**
	 * WHAT: Picks one of several weights with a roll.
	 * FUNCTION: Walks the weights, taking each from the roll times their total, until it runs out.
	 * WHY: forecast() picks whether a front is wet, and its peak, this way.
	 * PRE: roll is 0 to just under 1; weights are 0 or more and not all 0.
	 * POST: Nothing changes.
	 * RETURN: the index of the weight picked
	 * THROWS: Nothing.
	 */
	static int pick(double roll, double... weights)
	{
		double total = 0;
		for (double weight : weights)
		{
			total += weight;
		}
		double left = roll * total;
		for (int i = 0; i < weights.length; i++)
		{
			left -= weights[i];
			if (left < 0)
			{
				return i;
			}
		}
		return 0;
	}

	/**
	 * WHAT: A steady random number for a front and a place.
	 * FUNCTION: Mixes them with the SplitMix64 finaliser and keeps the top FRACTION_BITS bits as a fraction.
	 * WHY: Every player's client gets the same number with no network, so everyone sees the same weather.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: 0 to just under 1
	 * THROWS: Nothing.
	 */
	static double roll(long front, int place)
	{
		long z = front * SPELL_GAMMA + place * PLACE_GAMMA;
		z = (z ^ (z >>> SHIFT_ONE)) * MIX_ONE;
		z = (z ^ (z >>> SHIFT_TWO)) * MIX_TWO;
		z ^= z >>> SHIFT_THREE;
		return (z >>> (LONG_BITS - FRACTION_BITS)) * FRACTION_UNIT;
	}

	/**
	 * WHAT: Takes the sky to turn to.
	 * FUNCTION: Stores it. Right after clear(), the sky starts at full strength (or none, for CLEAR), and the ground
	 * as wet as that sky would leave it.
	 * WHY: The plugin calls it once a tick; frame() fades between skies. Arriving in rain, the ground is already wet.
	 * PRE: Client thread; sky isn't null.
	 * POST: The target is set.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if sky is null.
	 */
	void plan(Sky sky)
	{
		target = Checks.notNull(sky, "sky");
		if (snap)
		{
			current = target;
			strength = target == Sky.CLEAR ? 0 : 1;
			wet = soakOf(target);
			arrived = true;
			snap = false;
		}
	}

	/**
	 * WHAT: Notes which tiles near you are roofed, which hold water, and where the puddles and roof edges are.
	 * FUNCTION: Reads the roof flag of every scene tile within across (local units) of yours, plus one, through
	 * Occlusion.underRoof(); setShelter() finds the roof edges from them. Marks the water tiles given and, while
	 * the ground is wet or it's raining, finds puddles within PUDDLE_TILES (or the map, if smaller) by puddleAt() on
	 * open ground that's close to flat. Water tiles with a bank across them don't count as water.
	 * WHY: Rain never falls indoors, rings on water, and gathers in the same puddles for everyone.
	 * PRE: Client thread; none of the arguments are null. water holds tile centres in local units.
	 * POST: The shelter, pool, puddle and roof edge maps are replaced.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if view, ground or water is null.
	 */
	void refresh(WorldView view, Ground ground, List<double[]> water, int sceneX, int sceneY, double across)
	{
		Checks.notNull(ground, "ground");
		Checks.notNull(water, "water");
		int radius = (int) Math.ceil(across / Ground.TILE_SIZE) + 1;
		byte[][][] settings = view.getTileSettings();
		int plane = view.getPlane();
		boolean[][] roofed = new boolean[radius * 2 + 1][radius * 2 + 1];
		for (int dx = -radius; dx <= radius; dx++)
		{
			for (int dy = -radius; dy <= radius; dy++)
			{
				roofed[dx + radius][dy + radius] = Occlusion.underRoof(settings, plane, sceneX + dx, sceneY + dy);
			}
		}
		setShelter(sceneX - radius, sceneY - radius, roofed);
		boolean[][] wetTiles = new boolean[radius * 2 + 1][radius * 2 + 1];
		for (double[] tile : water)
		{
			int tileX = (int) Math.floor(tile[0] / Ground.TILE_SIZE) - shelterX;
			int tileY = (int) Math.floor(tile[1] / Ground.TILE_SIZE) - shelterY;
			if (Ambience.roomIn(tile) > 0 && tileX >= 0 && tileX < wetTiles.length && tileY >= 0
				&& tileY < wetTiles[tileX].length)
			{
				wetTiles[tileX][tileY] = true;
			}
		}
		List<double[]> found = new ArrayList<>();
		int span = Math.min(PUDDLE_TILES, radius);
		if (wet > 0 || isRaining())
		{
			for (int dx = -span; dx <= span; dx++)
			{
				for (int dy = -span; dy <= span; dy++)
				{
					int x = sceneX + dx;
					int y = sceneY + dy;
					boolean dry = roofed[dx + radius][dy + radius]
						|| !Ground.isFlat(view.getTileHeights(), plane, x, y, PUDDLE_SLOPE);
					double[] puddle = dry ? null
						: puddleAt(view.getBaseX() + x, view.getBaseY() + y, ground.kindAt(view, x, y));
					if (puddle != null)
					{
						puddle[0] += x * Ground.TILE_SIZE;
						puddle[1] += y * Ground.TILE_SIZE;
						found.add(puddle);
					}
				}
			}
		}
		setPools(wetTiles, found);
	}

	/**
	 * WHAT: The puddle on a world tile, if it has one.
	 * FUNCTION: A dirt or stone tile holds one when roll(x, y + PUDDLE_SALT) is under PUDDLE_SHARE;
	 * roll(x, y + PUDDLE_SHAPE_SALT) then sets its size (small ones sit further off the middle) and
	 * roll(x, y + PUDDLE_TURN_SALT) its turn and which way it sits off.
	 * WHY: The world tile picks it, so the puddles stay put as you walk and everyone sees the same ones.
	 * PRE: kind may be null.
	 * POST: Nothing changes.
	 * RETURN: {x, y within the tile, long radius, short radius, heading}, in local units and radians, or null
	 * THROWS: Nothing.
	 */
	static double[] puddleAt(int x, int y, Surface.Kind kind)
	{
		if ((kind != Surface.Kind.DIRT && kind != Surface.Kind.STONE) || roll(x, y + PUDDLE_SALT) >= PUDDLE_SHARE)
		{
			return null;
		}
		double shape = roll(x, y + PUDDLE_SHAPE_SALT);
		double turn = roll(x, y + PUDDLE_TURN_SALT) * Particles.FULL_CIRCLE;
		double along = PUDDLE_SMALL + (PUDDLE_BIG - PUDDLE_SMALL) * shape;
		// The puddle sits off the tile's middle by up to the room its length leaves, so they don't line up.
		double off = (Ground.TILE_SIZE * HALF_TILE - along) * (1 - shape);
		return new double[]
		{
			Ground.TILE_SIZE * HALF_TILE + Math.cos(turn) * off, Ground.TILE_SIZE * HALF_TILE + Math.sin(turn) * off,
			along, along * PUDDLE_WIDTH, turn
		};
	}

	/**
	 * WHAT: How full puddles are, as a share of their full size.
	 * FUNCTION: PUDDLE_MIN_FILL at the first wetness, growing to 1 when soaked.
	 * WHY: Shared by inPool() and the overlay, so rain rings exactly where a puddle is drawn.
	 * PRE: wetness is 0 to 1.
	 * POST: Nothing changes.
	 * RETURN: PUDDLE_MIN_FILL to 1
	 * THROWS: Nothing.
	 */
	static double puddleFill(double wetness)
	{
		return PUDDLE_MIN_FILL + (1 - PUDDLE_MIN_FILL) * Motion.clamp(wetness);
	}

	/**
	 * WHAT: Sets the pool map and the puddles directly.
	 * FUNCTION: Stores both; the pool map shares the shelter map's grid.
	 * WHY: refresh() uses it, and tests can give them without a client.
	 * PRE: Neither is null; wetTiles' cells are [x][y] from the shelter map's first tile.
	 * POST: The pool map and puddles are replaced.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if either is null.
	 */
	void setPools(boolean[][] wetTiles, List<double[]> found)
	{
		pools = Checks.notNull(wetTiles, "wetTiles");
		puddles = Checks.notNull(found, "found");
	}

	/**
	 * WHAT: The puddles near you.
	 * FUNCTION: Each is {x, y, long radius, short radius, heading} in local units and radians, at full size.
	 * WHY: The overlay draws them, filling with wetness().
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the puddles, read only
	 * THROWS: Nothing.
	 */
	List<double[]> getPuddles()
	{
		return Collections.unmodifiableList(puddles);
	}

	/**
	 * WHAT: Whether a spot lands in water or a puddle.
	 * FUNCTION: True when its tile is water on the pool map (off the map counts as dry), or, while the ground is wet,
	 * it lies inside a puddle at puddleFill() of its size: turned back by the puddle's heading, inside its oval.
	 * WHY: Rain rings on water and puddles instead of splashing.
	 * PRE: (x, y) is in local units.
	 * POST: Nothing changes.
	 * RETURN: true when it lands in water
	 * THROWS: Nothing.
	 */
	boolean inPool(double x, double y)
	{
		int tileX = (int) Math.floor(x / Ground.TILE_SIZE) - shelterX;
		int tileY = (int) Math.floor(y / Ground.TILE_SIZE) - shelterY;
		if (tileX >= 0 && tileX < pools.length && tileY >= 0 && tileY < pools[tileX].length && pools[tileX][tileY])
		{
			return true;
		}
		if (wet <= 0)
		{
			return false;
		}
		double fill = puddleFill(wet);
		for (double[] puddle : puddles)
		{
			double dx = x - puddle[0];
			double dy = y - puddle[1];
			double along = (dx * Math.cos(puddle[4]) + dy * Math.sin(puddle[4])) / (puddle[2] * fill);
			double across = (dy * Math.cos(puddle[4]) - dx * Math.sin(puddle[4])) / (puddle[3] * fill);
			if (along * along + across * across <= 1)
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * WHAT: Sets the shelter map directly, and finds its roof edges.
	 * FUNCTION: Stores the map and the scene tile its first cell stands for, then keeps eavesOf() within EAVE_TILES of
	 * the map's middle, where you stand.
	 * WHY: refresh() uses it, and tests can give one without a client.
	 * PRE: roofed isn't null; its cells are [x][y] from (originX, originY).
	 * POST: The shelter map and roof edges are replaced.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if roofed is null.
	 */
	void setShelter(int originX, int originY, boolean[][] roofed)
	{
		shelter = Checks.notNull(roofed, "roofed");
		shelterX = originX;
		shelterY = originY;
		eaves = eavesOf(roofed, originX, originY, roofed.length / 2, EAVE_TILES);
	}

	/**
	 * WHAT: The roof edges in a shelter map.
	 * FUNCTION: For every open cell within reach cells of (middle, middle), each side that touches a roofed cell gives
	 * a spot EAVE_INSET out from that roof, in the middle of the side.
	 * WHY: Rain runs off a roof and drips from its edge.
	 * PRE: roofed isn't null; its cells are [x][y] from (originX, originY).
	 * POST: Nothing changes.
	 * RETURN: the spots, {x, y, along x, along y} in local units, the last two the edge's direction
	 * THROWS: Nothing.
	 */
	static List<double[]> eavesOf(boolean[][] roofed, int originX, int originY, int middle, int reach)
	{
		List<double[]> found = new ArrayList<>();
		int[] stepX =
		{
			1, -1, 0, 0
		};
		int[] stepY =
		{
			0, 0, 1, -1
		};
		for (int x = Math.max(0, middle - reach); x <= Math.min(roofed.length - 1, middle + reach); x++)
		{
			for (int y = Math.max(0, middle - reach); y <= Math.min(roofed[x].length - 1, middle + reach); y++)
			{
				if (roofed[x][y])
				{
					continue;
				}
				for (int side = 0; side < stepX.length; side++)
				{
					int nx = x + stepX[side];
					int ny = y + stepY[side];
					if (nx >= 0 && nx < roofed.length && ny >= 0 && ny < roofed[nx].length && roofed[nx][ny])
					{
						double out = Ground.TILE_SIZE / 2.0 - EAVE_INSET;
						found.add(new double[]
						{
							(originX + x + HALF_TILE) * Ground.TILE_SIZE + stepX[side] * out,
							(originY + y + HALF_TILE) * Ground.TILE_SIZE + stepY[side] * out, stepY[side], stepX[side]
						});
					}
				}
			}
		}
		return found;
	}

	/**
	 * WHAT: Whether a spot is under a roof.
	 * FUNCTION: Finds its scene tile in the shelter map; anywhere off the map counts as open.
	 * WHY: Rain skips roofed spots.
	 * PRE: (x, y) is in local units.
	 * POST: Nothing changes.
	 * RETURN: true when roofed
	 * THROWS: Nothing.
	 */
	boolean sheltered(double x, double y)
	{
		int tileX = (int) Math.floor(x / Ground.TILE_SIZE) - shelterX;
		int tileY = (int) Math.floor(y / Ground.TILE_SIZE) - shelterY;
		return tileX >= 0 && tileX < shelter.length && tileY >= 0 && tileY < shelter[tileX].length
			&& shelter[tileX][tileY];
	}

	/**
	 * WHAT: Runs one frame of weather around (x, y).
	 * FUNCTION:
	 * 1. Ages the clock, turns the wind and fades: a sky that isn't the target weakens over FADE_SECONDS and, at 0,
	 *    becomes it; the target then strengthens to full (CLEAR stays at 0).
	 * 2. While the weather's share of the limit has room, adds this frame's rain at its rate times strength, gusts
	 *    (GUST_DEPTH times two slow waves, so rain comes in uneven waves), Ambience.area() and both densities.
	 *    The rate and the per-frame cap grow with the square of reach() over the normal reach, so a wider reach is as
	 *    thick until the weather's share of the limit is full; no frame adds more than the room left in it. Each drop
	 *    picks a spot evenly in the circle of reach(), kept with a chance falling from 1 at RIM_FROM of the way out to
	 *    0 at the rim, and only when sight sees it and it isn't on a roofed tile. It starts RAIN_LOW to RAIN_HIGH up
	 *    and upwind, falls at the sky's speed, and lives SPLASH_SECONDS past landing for its splash; one landing in
	 *    water or a puddle (inPool()) is POOL_RAIN, which rings for POOL_SECONDS. sheet() thins it between gust
	 *    sheets that sweep downwind, and each drop gets a size from DROP_SMALL to DROP_BIG. In the cold
	 *    (Ambience.isCold()) snow() falls instead.
	 * 3. Soaks or dries the ground towards soakOf() the sky, and drips from the roof edges near you as wet as it is, so
	 *    roofs keep dripping a while after the rain stops. In the cold the ground dries at once and the piles grow.
	 * WHY: Called every frame, so the weather is smooth at any frame rate, and a circle of rain that thins out has
	 * no edge to see.
	 * PRE: Client thread. dt is seconds; amount is the Particle density.
	 * POST: Particles may be added; the sky, wind and timer move on.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if particles, ambience or sight is null.
	 */
	void frame(Particles particles, Ambience ambience, Sight sight, double x, double y, double dt, double amount)
	{
		frame(particles, null, ambience, sight, x, y, dt, amount);
	}

	/**
	 * WHAT: One frame of weather in either look.
	 * FUNCTION: The steps described above. With a shower, its wind is used, its room counts, and every drop and drip
	 * goes to it instead of to particles.
	 * WHY: Where and when it rains is the same in both looks; only how a drop looks and leans differs.
	 * PRE: As above; shower is null in the original look.
	 * POST: As above; with a shower, particles gets nothing.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if particles, ambience or sight is null.
	 */
	void frame(Particles particles, Shower shower, Ambience ambience, Sight sight, double x, double y, double dt,
		double amount)
	{
		Checks.notNull(particles, "particles");
		Checks.notNull(ambience, "ambience");
		Checks.notNull(sight, "sight");
		double step = dt > 0 ? Math.min(dt, Particles.MAX_STEP) : 0;
		clock += step;
		wind = shower == null ? wind + WIND_TURN * step : shower.angle();
		if (current != target)
		{
			strength -= step / FADE_SECONDS;
			if (strength <= 0)
			{
				strength = 0;
				current = target;
			}
		}
		else
		{
			strength = current == Sky.CLEAR ? 0 : Math.min(1, strength + step / FADE_SECONDS);
		}
		cold = ambience.isCold();
		settle(step);
		double share = Math.min(MOST_SHARE, WEATHER_SHARE * density);
		long room = shower == null ? Math.round(particles.getLimit() * share) - particles.getLive().size()
			: shower.room(share);
		room -= drip(particles, shower, sight, x, y, ambience.spawnArea(), step * amount, room);
		if (strength <= 0 || current.rain <= 0 || room <= 0)
		{
			rainDue = 0;
			snowDue = 0;
			return;
		}
		if (cold)
		{
			rainDue = 0;
			snow(particles, shower, ambience, sight, x, y, step * amount, room);
			return;
		}
		snowDue = 0;
		double gust = 1 + GUST_DEPTH * Math.sin(clock * GUST_SPEED) * Math.sin(clock * GUST_SPEED_TWO);
		double speed = current.wind * strength * gust;
		double windX = Math.cos(wind) * speed;
		double windY = Math.sin(wind) * speed;
		double normal = ambience.spawnArea() * RAIN_REACH;
		double far = reach(ambience);
		double wider = (far / normal) * (far / normal);
		// Sheets keep (1 - depth) / (1 + depth) to all of the drops, so this many more are tried to keep the rate.
		double sheets = 1 + SHEET_DEPTH;
		rainDue += current.rain * gust * ambience.area() * wider * amount * density * step * strength * sheets;
		long most = Math.min(room, (long) Math.ceil(ambience.perFrame() * PER_FRAME_BOOST * wider * sheets
			* Math.max(1, density)));
		for (int i = 0; rainDue >= 1 && i < most; i++, rainDue--)
		{
			double angle = particles.between(0, Particles.FULL_CIRCLE);
			double out = Math.sqrt(particles.between(0, 1));
			double rim = Motion.clamp((out - RIM_FROM) / (1 - RIM_FROM));
			double landX = x + Math.cos(angle) * out * far;
			double landY = y + Math.sin(angle) * out * far;
			double keep = (1 - rim * rim) * sheet((landX - x) * Math.cos(wind) + (landY - y) * Math.sin(wind), clock);
			if (particles.between(0, 1) < keep && !sheltered(landX, landY) && sight.sees(landX, landY))
			{
				double z = particles.between(RAIN_LOW, RAIN_HIGH);
				double fall = particles.between(current.fallSlow, current.fallFast);
				double time = z / fall;
				boolean pool = inPool(landX, landY);
				if (shower != null)
				{
					shower.rain(landX, landY, z, fall, current.wind * strength / Sky.RAIN.wind, pool, far);
					continue;
				}
				particles.drift(pool ? Particles.Kind.POOL_RAIN : Particles.Kind.RAIN, landX - windX * time,
					landY - windY * time, z, windX, windY, -fall, time + (pool ? POOL_SECONDS : SPLASH_SECONDS),
					(float) particles.between(DROP_SMALL, DROP_BIG), RAIN_COLOUR);
			}
		}
	}

	/**
	 * WHAT: Moves on how wet the ground is and how deep the snow lies.
	 * FUNCTION: In the cold the ground dries over FREEZE_SECONDS (at once on arriving), and the piles grow over
	 * DRIFT_SECONDS while snow falls. Otherwise the ground soaks over SOAK_SECONDS or dries over DRY_SECONDS towards
	 * the sky's soakOf(). Piles sink back over SETTLE_SECONDS whenever they aren't growing. Arriving somewhere cold
	 * from anywhere warm, they're as deep as the snow falling now.
	 * WHY: Snow doesn't leave puddles, and it stays a good while after it stops falling. The map loads again every few
	 * dozen tiles you walk, so the depth has to last through a clear().
	 * PRE: step is seconds, 0 or more.
	 * POST: The wetness and the depth are up to date.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void settle(double step)
	{
		double falling = soakOf(current) * strength;
		if (arrived)
		{
			drifts = cold && !wasCold ? falling : drifts;
			wasCold = false;
		}
		boolean growing = cold && drifts < falling;
		drifts = growing ? Math.min(falling, drifts + step / DRIFT_SECONDS)
			: Math.max(0, drifts - step / SETTLE_SECONDS);
		if (cold)
		{
			wet = arrived ? 0 : Math.max(0, wet - step / FREEZE_SECONDS);
		}
		else
		{
			wet = wet < falling ? Math.min(falling, wet + step / SOAK_SECONDS)
				: Math.max(falling, wet - step / DRY_SECONDS);
		}
		arrived = false;
	}

	/**
	 * WHAT: Adds this frame's snow, for weather in the cold.
	 * FUNCTION: Makes STORM_FLAKES a second in the heaviest snow, times the sky's strength, the gusts,
	 * Ambience.area(), the density and scale. Each comes down somewhere within Ambience.spawnArea() that's open to the
	 * sky and that sight sees, as a FLAKE like the everyday snowfall's, or to the shower.
	 * WHY: The north got rain on its snow. Now a wet front there is a snowstorm.
	 * PRE: As frame(); scale is seconds times the Particle density; room is above 0.
	 * POST: Flakes may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void snow(Particles particles, Shower shower, Ambience ambience, Sight sight, double x, double y,
		double scale, long room)
	{
		double gust = 1 + GUST_DEPTH * Math.sin(clock * GUST_SPEED) * Math.sin(clock * GUST_SPEED_TWO);
		double near = ambience.spawnArea();
		snowDue += STORM_FLAKES * soakOf(current) * strength * gust * ambience.area() * density * scale;
		long most = Math.min(room, (long) Math.ceil(ambience.perFrame() * STORM_BOOST * Math.max(1, density)));
		for (int i = 0; snowDue >= 1 && i < most; i++, snowDue--)
		{
			double landX = x + particles.between(-near, near);
			double landY = y + particles.between(-near, near);
			if (sheltered(landX, landY) || !sight.sees(landX, landY))
			{
				continue;
			}
			if (shower != null)
			{
				shower.snow(landX, landY, near);
				continue;
			}
			double z = particles.between(Ambience.FLAKE_LOW, Ambience.FLAKE_HIGH);
			double fall = particles.between(Ambience.FLAKE_FALL_SLOW, Ambience.FLAKE_FALL_FAST);
			particles.drift(Particles.Kind.FLAKE, landX, landY, z,
				particles.between(-Ambience.FLAKE_DRIFT, Ambience.FLAKE_DRIFT),
				particles.between(-Ambience.FLAKE_DRIFT, Ambience.FLAKE_DRIFT), -fall,
				z / fall + Ambience.FLAKE_SPARE_SECONDS, Ambience.FLAKE_SIZE, Ambience.FLAKE_COLOUR);
		}
	}

	/**
	 * WHAT: How much of a gust sheet's rain falls at a spot.
	 * FUNCTION: One plus SHEET_DEPTH times a wave SHEET_SPACING long that moves downwind at SHEET_SPEED, over one plus
	 * SHEET_DEPTH, so it runs from (1 - depth) / (1 + depth) between sheets to 1 in one.
	 * WHY: Real rain comes in sheets that sweep across in the wind, not as an even mist.
	 * PRE: along is the spot's distance downwind of you, in local units; clock is seconds.
	 * POST: Nothing changes.
	 * RETURN: the share kept, above 0 up to 1
	 * THROWS: Nothing.
	 */
	static double sheet(double along, double clock)
	{
		double wave = Math.sin(Particles.FULL_CIRCLE * along / SHEET_SPACING - clock * SHEET_SPEED);
		return (1 + SHEET_DEPTH * wave) / (1 + SHEET_DEPTH);
	}

	/**
	 * WHAT: Drips from the roof edges near you.
	 * FUNCTION: Adds EAVE_DRIPS_PER_EDGE a second for each roof edge, at most EAVE_DRIP_MAX_RATE, times the wetness
	 * and scale; each whole drip picks an edge within near of (x, y), where drips still show, that sight sees, and
	 * falls as a DRIP from EAVE_LOW to EAVE_HIGH up, spread EAVE_SPREAD along the edge, at the cave drips' speed. With
	 * a shower, the drip goes to it.
	 * WHY: Roofs shed the rain in drips along their edges, and go on dripping while they dry.
	 * PRE: Client thread. (x, y) is you and near is Ambience.spawnArea(), in local units; scale is the step times the
	 * Particle density; room is how many may be added.
	 * POST: Drips may be added.
	 * RETURN: how many were added
	 * THROWS: Nothing.
	 */
	private int drip(Particles particles, Shower shower, Sight sight, double x, double y, double near, double scale,
		long room)
	{
		if (eaves.isEmpty() || wet <= 0)
		{
			eaveDue = 0;
			return 0;
		}
		eaveDue += Math.min(EAVE_DRIP_MAX_RATE, eaves.size() * EAVE_DRIPS_PER_EDGE) * wet * scale;
		int made = 0;
		for (; eaveDue >= 1 && made < room; eaveDue--)
		{
			double[] eave = eaves.get(Math.min(eaves.size() - 1, (int) particles.between(0, eaves.size())));
			double along = particles.between(-EAVE_SPREAD, EAVE_SPREAD);
			double dripX = eave[0] + eave[2] * along;
			double dripY = eave[1] + eave[3] * along;
			if (Math.hypot(dripX - x, dripY - y) <= near && sight.sees(dripX, dripY))
			{
				double z = particles.between(EAVE_LOW, EAVE_HIGH);
				if (shower != null)
				{
					shower.drip(dripX, dripY, z);
				}
				else
				{
					particles.drift(Particles.Kind.DRIP, dripX, dripY, z, 0, 0, -Caves.DRIP_FALL_SPEED,
						z / Caves.DRIP_FALL_SPEED + Caves.DRIP_RING_SECONDS, Caves.DRIP_SIZE, RAIN_COLOUR);
				}
				made++;
			}
		}
		eaveDue = Math.min(eaveDue, 1);
		return made;
	}

	/**
	 * WHAT: How wet a sky leaves the ground, 0 to 1.
	 * FUNCTION: Its rain over RAIN's.
	 * WHY: Drizzle soaks the ground less than rain; a clear sky lets it dry.
	 * PRE: sky isn't null.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	static double soakOf(Sky sky)
	{
		return sky.rain / Sky.RAIN.rain;
	}

	/**
	 * WHAT: How wet the ground is now.
	 * FUNCTION: 0 for dry to 1 for soaked.
	 * WHY: Puddles fill with it, and trees and roofs drip with it.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	double wetness()
	{
		return wet;
	}

	/**
	 * WHAT: Whether the weather has anything to show: a sky or wet ground.
	 * FUNCTION: True while a sky has strength or the ground is wet.
	 * WHY: The overlay keeps drawing the tint and puddles even when no particle is alive.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when there's weather to draw
	 * THROWS: Nothing.
	 */
	boolean showing()
	{
		return strength > 0 || wet > 0;
	}

	/**
	 * WHAT: How strong the sky tint is at the top of the view now.
	 * FUNCTION: veil() with the sky showing and its strength.
	 * WHY: The overlay draws the tint.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	double veil(boolean roofed, boolean pvp)
	{
		return veil(current.veil, strength, roofed, pvp);
	}

	/**
	 * WHAT: How strong a sky tint is.
	 * FUNCTION: The sky's tint times its strength, ROOFED_VEIL_SHARE of that under a roof, and never above
	 * PVP_VEIL_CAP in a PvP area.
	 * WHY: Indoors the sky should press in less, and in PvP areas weather must never hide an attacker.
	 * PRE: top and strength are 0 to 1.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	static double veil(double top, double strength, boolean roofed, boolean pvp)
	{
		double alpha = top * Motion.clamp(strength) * (roofed ? ROOFED_VEIL_SHARE : 1);
		return pvp ? Math.min(alpha, PVP_VEIL_CAP) : alpha;
	}

	/**
	 * WHAT: The sky tint's colour now.
	 * FUNCTION: The showing sky's colour as 0xRRGGBB.
	 * WHY: The overlay draws the tint.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the colour
	 * THROWS: Nothing.
	 */
	int veilColour()
	{
		return current.veilColour;
	}

	/**
	 * WHAT: How strong a sky is right now.
	 * FUNCTION: The strength, when that sky is the one showing; otherwise 0.
	 * WHY: Tests check the fades.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: 0 to 1
	 * THROWS: Nothing.
	 */
	double strengthOf(Sky sky)
	{
		return current == sky ? strength : 0;
	}
}
