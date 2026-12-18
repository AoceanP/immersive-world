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
 *    softly at its rim, never on a roofed tile.
 * WHY: Weather that changes with the place makes walking somewhere feel like going somewhere. The sky comes only from
 * the clock and the place, and the rain only from your own spot, your own camera, the roofs and the ground, so
 * everyone in a region sees the same sky and it never reveals anyone.
 * PRE: Client thread. Positions are local units; world x and y are game tiles.
 * POST: Remembers the sky, its strength, the wind, the spawn timer and the shelter map.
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
	/** How long a drop's splash lasts once it lands, in seconds. */
	static final double SPLASH_SECONDS = 0.3;
	/** The size every particle carries; a drop is drawn as a streak from its speed. */
	static final float RAIN_SIZE = 1f;
	/** Raindrop colour: a pale blue grey. */
	static final int RAIN_COLOUR = 0xC9D6E3;

	/**
	 * WHAT: Every kind of sky.
	 * FUNCTION: Each holds raindrops a second, then the slowest and fastest fall and the wind (local units a second).
	 * WHY: One table holds every sky's numbers, so each is easy to tune.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	enum Sky
	{
		CLEAR(0, 0, 0, 0),
		DRIZZLE(220, 700, 850, 25),
		RAIN(600, 1000, 1250, 60);

		final double rain;
		final double fallSlow;
		final double fallFast;
		final double wind;

		/**
		 * WHAT: Makes one sky.
		 * FUNCTION: Stores its tuning.
		 * WHY: Enum constructor.
		 * PRE: See the enum.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Sky(double rain, double fallSlow, double fallFast, double wind)
		{
			this.rain = rain;
			this.fallSlow = fallSlow;
			this.fallFast = fallFast;
			this.wind = wind;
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
	/** Part-drops carried from frame to frame. */
	private double rainDue;
	/** How far the rain reaches this frame, in local units, from setReach(); 0 or less means the normal reach. */
	private double reach;
	// The roofed tiles near you, by scene tile from (shelterX, shelterY).
	private boolean[][] shelter = new boolean[0][0];
	private int shelterX;
	private int shelterY;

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
	 * FUNCTION: True when the sky showing has rain and some strength.
	 * WHY: The occluders only stretch out to the rain's reach while it's falling.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when it's raining
	 * THROWS: Nothing.
	 */
	boolean isRaining()
	{
		return strength > 0 && current.rain > 0;
	}

	/**
	 * WHAT: Forgets the sky, timer, reach and shelter.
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
		reach = 0;
		setShelter(0, 0, new boolean[0][0]);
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
	 * FUNCTION: Stores it. Right after clear(), the sky starts at full strength (or none, for CLEAR).
	 * WHY: The plugin calls it once a tick; frame() fades between skies.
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
			snap = false;
		}
	}

	/**
	 * WHAT: Notes which tiles near you are roofed.
	 * FUNCTION: Reads the roof flag of every scene tile within across (local units) of yours, plus one, through
	 * Occlusion.underRoof().
	 * WHY: Rain never falls indoors.
	 * PRE: Client thread; view isn't null.
	 * POST: The shelter map is replaced.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void refresh(WorldView view, int sceneX, int sceneY, double across)
	{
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
	}

	/**
	 * WHAT: Sets the shelter map directly.
	 * FUNCTION: Stores the map and the scene tile its first cell stands for.
	 * WHY: refresh() uses it, and tests can give one without a client.
	 * PRE: roofed isn't null; its cells are [x][y] from (originX, originY).
	 * POST: The shelter map is replaced.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if roofed is null.
	 */
	void setShelter(int originX, int originY, boolean[][] roofed)
	{
		shelter = Checks.notNull(roofed, "roofed");
		shelterX = originX;
		shelterY = originY;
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
	 *    (GUST_DEPTH times two slow waves, so rain comes in uneven waves), Ambience.area() and the Particle density.
	 *    The rate and the per-frame cap grow with the square of reach() over the normal reach, so a wider reach is as
	 *    thick until the weather's share of the limit is full; no frame adds more than the room left in it. Each drop
	 *    picks a spot evenly in the circle of reach(), kept with a chance falling from 1 at RIM_FROM of the way out to
	 *    0 at the rim, and only when sight sees it and it isn't on a roofed tile. It starts RAIN_LOW to RAIN_HIGH up
	 *    and upwind, falls at the sky's speed, and lives SPLASH_SECONDS past landing for its splash. Snowy ground gets
	 *    none; Ambience's snowfall covers it.
	 * WHY: Called every frame, so the weather is smooth at any frame rate, and a circle of rain that thins out has
	 * no edge to see.
	 * PRE: Client thread. dt is seconds; amount is the Particle density.
	 * POST: Particles may be added; the sky, wind and timer move on.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if particles, ambience or sight is null.
	 */
	void frame(Particles particles, Ambience ambience, Sight sight, double x, double y, double dt, double amount)
	{
		Checks.notNull(particles, "particles");
		Checks.notNull(ambience, "ambience");
		Checks.notNull(sight, "sight");
		double step = dt > 0 ? Math.min(dt, Particles.MAX_STEP) : 0;
		clock += step;
		wind += WIND_TURN * step;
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
		long room = Math.round(particles.getLimit() * WEATHER_SHARE) - particles.getLive().size();
		if (strength <= 0 || current.rain <= 0 || ambience.isSnowy() || room <= 0)
		{
			rainDue = 0;
			return;
		}
		double gust = 1 + GUST_DEPTH * Math.sin(clock * GUST_SPEED) * Math.sin(clock * GUST_SPEED_TWO);
		double speed = current.wind * strength * gust;
		double windX = Math.cos(wind) * speed;
		double windY = Math.sin(wind) * speed;
		double normal = ambience.spawnArea() * RAIN_REACH;
		double far = reach(ambience);
		double wider = (far / normal) * (far / normal);
		rainDue += current.rain * gust * ambience.area() * wider * amount * step * strength;
		long most = Math.min(room, (long) Math.ceil(ambience.perFrame() * PER_FRAME_BOOST * wider));
		for (int i = 0; rainDue >= 1 && i < most; i++, rainDue--)
		{
			double angle = particles.between(0, Particles.FULL_CIRCLE);
			double out = Math.sqrt(particles.between(0, 1));
			double rim = Motion.clamp((out - RIM_FROM) / (1 - RIM_FROM));
			double landX = x + Math.cos(angle) * out * far;
			double landY = y + Math.sin(angle) * out * far;
			if (particles.between(0, 1) < 1 - rim * rim && !sheltered(landX, landY) && sight.sees(landX, landY))
			{
				double z = particles.between(RAIN_LOW, RAIN_HIGH);
				double fall = particles.between(current.fallSlow, current.fallFast);
				double time = z / fall;
				particles.drift(Particles.Kind.RAIN, landX - windX * time, landY - windY * time, z, windX, windY, -fall,
					time + SPLASH_SECONDS, RAIN_SIZE, RAIN_COLOUR);
			}
		}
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
