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

import com.immersiveworld.hd.HdCanvas;
import com.immersiveworld.hd.HdField;
import com.immersiveworld.hd.Lamps;
import com.immersiveworld.hd.Places;
import com.immersiveworld.hd.Rate;
import com.immersiveworld.hd.Steps;
import com.immersiveworld.hd.TreeLook;
import com.immersiveworld.hd.Wind;
import java.awt.Graphics2D;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.runelite.api.WorldView;

/**
 * WHAT: The HD look: everything the plugin shows when "HD look" is on.
 * FUNCTION: Each frame the overlay tells it what's around you, one method per kind of place: air() for the ground's
 * ambience, scenery() for trees, fires, fountains and fungus, caves() for life underground, and the weather sends it
 * its drops. Each method works out how many things are due and asks Places or Steps to add them. update() then moves
 * everything and draw() draws it.
 * WHY: The original look keeps its own classes untouched, so turning HD off brings it back exactly. Both looks read the
 * same surveys, settings and walls, so they agree on where everything goes.
 * PRE: Client thread. Positions are local units, dt is seconds, and amount is the Particle density (1 is normal).
 * POST: Holds everything alive in the HD look and what's owed to each rate.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class HdWorld implements Weather.Shower
{
	/** How far from you bats start at most, so they fly past you before they're gone, and the most ground they fill. */
	static final double BATS_FROM = 470;
	private static final double BATS_AREA = 3;
	/** How big a leaping fish is, before its species' own size. */
	static final double LEAPER_SIZE = 6;
	/** How far a waterfall's mist and glints reach, as shares of its width. */
	private static final double SPRAY_REACH = 0.7;
	private static final double GLINT_REACH = 0.6;
	/** How low and high a waterfall's mist starts and glints show, as shares of its height. */
	private static final double LOWEST_SPRAY = 0.07;
	private static final double HIGHEST_SPRAY = 0.31;
	private static final double LOWEST_GLINT = 0.15;
	private static final double HIGHEST_GLINT = 0.9;
	/** How often a breath shows in the cold, per second; the same as the original look. */
	private static final double BREATH_RATE = 1 / Ambience.BREATH_EVERY;
	private static final long DICE_SEED = 0x1D5L;

	/**
	 * WHAT: Everything that's added at a steady rate.
	 * FUNCTION: Each has how many a second one source adds, and the most a second at the normal range.
	 * WHY: One table to tune, and one Rate for each.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Not applicable.
	 * THROWS: Not applicable.
	 */
	enum Thing
	{
		SNOW(30, 30), SNOW_DRIFT(1.6, 1.6), SAND(6, 6), SAND_DUST(1.8, 1.8), WHIRL(1 / 45.0, 1 / 45.0), POLLEN(6, 6),
		SEED(0.5, 0.5), BUTTERFLY(0.35, 0.35), LAVA_EMBER(0.67, 10.7), LAVA_GLOW(0.12, 2), LAVA_BUBBLE(0.083, 1.3),
		ASH(9, 9), SHIMMER(0.275, 11), GLINT(0.125, 5), RIPPLE(0.005, 0.4), WATER_MIST(0.0027, 0.22),
		FIREFLY(0.104, 2.8), SWAMP_MIST(0.038, 1.2), SWAMP_BUBBLE(0.028, 0.9), ROOM_DUST(4.5, 4.5), LEAF(0.6, 12),
		TREE_DRIP(0.5, 12), GHOST(0.22, 3), DRY_LEAF(0.2, 2), GRAVE_MIST(0.24, 2.4), SMOKE(5, 36),
		SPARK(3, 18), HAZE(1.2, 8), TORCH_DUST(1.8, 12), SPRAY(3, 12), SPILL_HIGH(9, 36), SPILL_LOW(18, 72),
		FOUNTAIN_GLINT(1.6, 6), SPORE(1.3, 8), FUNGUS_GLOW(0.5, 4), CAVE_DRIP(5, 5),
		CAVE_MIST(0.65, 0.65), BATS(0.04, 0.12), LEAP(Caves.FISH_PER_TILE, Caves.FISH_MAX_RATE),
		RISE(Caves.RISES_PER_TILE, Caves.RISE_MAX_RATE), RAIN_MIST(0.55, 0.55), BREATH(BREATH_RATE, BREATH_RATE);

		final double each;
		final double most;

		/**
		 * WHAT: Makes an entry.
		 * FUNCTION: Stores how many a second one source adds, and the most a second.
		 * WHY: Enum constructor.
		 * PRE: Both are above 0.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Thing(double each, double most)
		{
			this.each = each;
			this.most = most;
		}
	}

	/**
	 * WHAT: Paints one of the plugin's fish at the pen's 0, 0, facing right.
	 * FUNCTION: The overlay's own fish painting.
	 * WHY: Both looks show the same fish.
	 * PRE: None.
	 * POST: Nothing changes but the picture.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	interface FishPainter
	{
		/**
		 * WHAT: Paints one fish.
		 * FUNCTION: Draws the species this big in pixels, at this age in seconds, this far out of step with the others,
		 * and this strong.
		 * WHY: The swim depends on the age and the phase, so no two fish move as one.
		 * PRE: pen isn't null, and its 0, 0 is the middle of the fish; alpha is 0 to 1.
		 * POST: The fish is drawn.
		 * RETURN: Nothing.
		 * THROWS: Nothing.
		 */
		void paint(Graphics2D pen, Caves.FishSpecies species, double size, double age, double phase, double alpha);
	}

	private final HdField field = new HdField(DICE_SEED);
	private final HdCanvas canvas;
	private final GameEye eye;
	private final FishPainter fishPainter;
	private final Map<Thing, Rate> rates = new EnumMap<>(Thing.class);
	private final Lamps lamps = new Lamps();
	/** The most of one thing added in a frame, and how much more ground than normal your range covers. */
	private int perFrame = 1;
	private double area = 1;
	private boolean glowing = true;
	private double shownFor;

	/**
	 * WHAT: Makes an empty HD world.
	 * FUNCTION: Stores the camera and the fish painter, and gives every Thing its Rate.
	 * WHY: One per overlay.
	 * PRE: Neither is null.
	 * POST: Nothing shows until something is added.
	 * RETURN: Not applicable.
	 * THROWS: NullPointerException if either is null.
	 */
	HdWorld(GameEye eye, FishPainter fishPainter)
	{
		this.eye = Checks.notNull(eye, "eye");
		this.fishPainter = Checks.notNull(fishPainter, "fishPainter");
		canvas = new HdCanvas(eye);
		for (Thing thing : Thing.values())
		{
			rates.put(thing, new Rate());
		}
	}

	/**
	 * WHAT: Gets ready for a frame.
	 * FUNCTION: Stores the limit and glow of the Particle quality and how far your range reaches.
	 * WHY: Every method that adds things follows them.
	 * PRE: quality and ambience aren't null.
	 * POST: The limits are set.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if either is null.
	 */
	void begin(ImmersiveWorldConfig.Quality quality, Ambience ambience)
	{
		field.setLimit(Checks.notNull(quality, "quality").limit);
		field.setEdge(0, false);
		glowing = quality.glow;
		perFrame = Checks.notNull(ambience, "ambience").perFrame();
		area = ambience.area();
	}

	/**
	 * WHAT: How many of a thing to add this frame.
	 * FUNCTION: Its rate for this many sources, up to its most, which grows with your range. Then the density.
	 * WHY: The one place rates are worked out.
	 * PRE: step is seconds.
	 * POST: The thing's Rate moves on.
	 * RETURN: how many
	 * THROWS: Nothing.
	 */
	private int due(Thing thing, boolean on, double sources, double amount, double step)
	{
		double perSecond = Math.min(thing.most * area, thing.each * sources) * amount;
		return rates.get(thing).count(on && sources > 0, perSecond, step, perFrame);
	}

	/**
	 * WHAT: The same for something the wind brings, which comes in gusts.
	 * FUNCTION: Counts it at the pace of the strongest gust. Each one is then kept only as often as blows() says.
	 * WHY: Leaves and sand should come in waves that roll past, not at an even pace.
	 * PRE: As due().
	 * POST: As due().
	 * RETURN: how many to try
	 * THROWS: Nothing.
	 */
	private int blown(Thing thing, boolean on, double sources, double amount, double step)
	{
		return due(thing, on, sources, amount * Wind.MOST_BLOWN, step);
	}

	/**
	 * WHAT: Whether the wind at a spot brings something now.
	 * FUNCTION: Always at the height of a gust there, seldom in the calm.
	 * WHY: See blown().
	 * PRE: None.
	 * POST: The dice roll once.
	 * RETURN: true when it does
	 * THROWS: Nothing.
	 */
	private boolean blows(double x, double y)
	{
		return field.chance(field.getWind().blown(x, y) / Wind.MOST_BLOWN);
	}

	/**
	 * WHAT: Whether there's room for more things that are always around.
	 * FUNCTION: The same share of the limit as in the original look.
	 * WHY: Leaves room for steps and rain.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when there's room
	 * THROWS: Nothing.
	 */
	private boolean hasRoom()
	{
		return field.roomIn(Ambience.AMBIENT_SHARE) > 0;
	}

	/**
	 * WHAT: One footstep.
	 * FUNCTION: Works out where the foot lands, FOOT_OFFSET to the step's side, and asks Steps for the ground's own
	 * dust, splash or print. On wood only running shows, as in the original look.
	 * WHY: Called by Footsteps for every step.
	 * PRE: step isn't null and isn't an arrival.
	 * POST: Dust and a print may be added.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if ground or step is null.
	 */
	void foot(Surface.Kind ground, Walker.Step step, double amount, double printSeconds, boolean puffs)
	{
		Steps.Ground kind = groundOf(ground);
		Checks.notNull(step, "step");
		if (kind == null)
		{
			return;
		}
		double side = step.heading + (step.left ? Effects.QUARTER_TURN : -Effects.QUARTER_TURN);
		double x = step.x + Math.cos(side) * Effects.FOOT_OFFSET;
		double y = step.y + Math.sin(side) * Effects.FOOT_OFFSET;
		boolean shows = puffs && (kind != Steps.Ground.WOOD || step.running);
		Steps.foot(field, kind, x, y, step.heading, step.running, amount, printSeconds, shows);
	}

	/**
	 * WHAT: The dust when you land from a teleport.
	 * FUNCTION: Asks Steps for the ground's own ring of dust and wreath of mist.
	 * WHY: Called by Footsteps on an arrival.
	 * PRE: ground isn't null.
	 * POST: Dust and mist may be added.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if ground is null.
	 */
	void arrive(Surface.Kind ground, double x, double y, double amount)
	{
		Steps.Ground kind = groundOf(ground);
		if (kind != null)
		{
			Steps.arrive(field, kind, x, y, amount);
		}
	}

	/**
	 * WHAT: The ripples a step beside water sends out.
	 * FUNCTION: Asks Steps.
	 * WHY: Called by Footsteps, which found the spot on the water.
	 * PRE: None.
	 * POST: Ripples are added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void shore(double x, double y)
	{
		Steps.shore(field, x, y);
	}

	/**
	 * WHAT: The kind of ground in the HD look.
	 * FUNCTION: Matches each Surface.Kind that shows steps with its Steps.Ground.
	 * WHY: The HD package doesn't know about the game's surfaces.
	 * PRE: kind isn't null.
	 * POST: Nothing changes.
	 * RETURN: the ground, or null for lava and nothing, which show no steps
	 * THROWS: NullPointerException if kind is null.
	 */
	static Steps.Ground groundOf(Surface.Kind kind)
	{
		switch (Checks.notNull(kind, "kind"))
		{
			case GRASS:
				return Steps.Ground.GRASS;
			case SAND:
				return Steps.Ground.SAND;
			case DIRT:
				return Steps.Ground.DIRT;
			case SNOW:
				return Steps.Ground.SNOW;
			case STONE:
				return Steps.Ground.STONE;
			case WOOD:
				return Steps.Ground.WOOD;
			case WATER:
				return Steps.Ground.WATER;
			default:
				return null;
		}
	}

	/**
	 * WHAT: The air around you: snow, sand, pollen, lava, water, swamps and rooms.
	 * FUNCTION: Follows the same switches and the same shares of ground as Ambience.spawn(). Things that fill the air
	 * land anywhere within your range and fade towards its edge; things that belong to a tile start on one.
	 * WHY: The HD look's version of Ambience.spawn().
	 * PRE: Client thread, after begin(). (x, y) is where you stand.
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if ambience or on is null.
	 */
	void air(Ambience ambience, Ambience.Switches on, double x, double y, double dt, double amount)
	{
		Checks.notNull(ambience, "ambience");
		Checks.notNull(on, "on");
		if (!hasRoom())
		{
			return;
		}
		double step = stepOf(dt);
		double reach = ambience.spawnArea();
		field.setEdge(reach, false);
		openAir(ambience, on, x, y, reach, amount, step);
		field.setEdge(0, false);
		lava(ambience.getLava(), on, amount, step);
		water(ambience.getWater(), on, amount, step);
		swamp(ambience.getSwamp(), on, amount, step);
		List<double[]> roofed = ambience.getRoofed();
		boolean indoors = on.dust && ambience.isIndoors() && !roofed.isEmpty();
		double dusty = Thing.ROOM_DUST.each * amount;
		for (int i = rates.get(Thing.ROOM_DUST).count(indoors, dusty, step, perFrame); i > 0; i--)
		{
			double[] tile = pick(roofed);
			Places.roomDust(field, tile[0] + within(), tile[1] + within());
		}
	}

	/**
	 * WHAT: What fills the open air: snow, blown sand, a meadow's pollen and butterflies, and ash.
	 * FUNCTION: One loop for each, as described in air().
	 * WHY: Keeps air() short.
	 * PRE: As air(); reach is how far your range goes.
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void openAir(Ambience ambience, Ambience.Switches on, double x, double y, double reach, double amount,
		double step)
	{
		boolean snowing = on.snow && ambience.isSnowy();
		for (int i = due(Thing.SNOW, snowing, ambience.getSnowShare() * area, amount, step); i > 0; i--)
		{
			Places.snow(field, x + field.near(reach), y + field.near(reach));
		}
		scatter(Thing.SNOW_DRIFT, snowing, x, y, reach, amount, step, Places::snowDrift);
		boolean blowing = on.wisps && ambience.isSandy() && ambience.getWater().isEmpty();
		scatter(Thing.SAND, blowing, x, y, reach, amount, step, Places::sand);
		scatter(Thing.SAND_DUST, blowing, x, y, reach, amount, step, Places::sandDust);
		scatter(Thing.WHIRL, blowing, x, y, reach, amount, step, Places::whirl);
		boolean meadow = ambience.isGrassy();
		scatter(Thing.POLLEN, on.pollen && meadow, x, y, reach, amount, step, Places::pollen);
		scatter(Thing.SEED, on.pollen && meadow, x, y, reach, amount, step, Places::seed);
		for (int i = due(Thing.BUTTERFLY, on.butterflies && meadow, area, amount, step); i > 0; i--)
		{
			Places.butterfly(field, x + field.near(reach), y + field.near(reach));
		}
		boolean ashing = on.ash && ambience.getLava().size() >= Ambience.ASH_LAVA_TILES;
		for (int i = due(Thing.ASH, ashing, area, amount, step); i > 0; i--)
		{
			Places.ash(field, x + field.near(reach), y + field.near(reach));
		}
	}

	/**
	 * WHAT: One thing added at a spot.
	 * FUNCTION: A method of Places that only needs the spot.
	 * WHY: Lets scatter() work for all of them.
	 * PRE: None.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	private interface Recipe
	{
		/**
		 * WHAT: Adds the thing at a spot.
		 * FUNCTION: Calls its recipe in the hd package.
		 * WHY: scatter() picks the spots, and this fills them.
		 * PRE: where isn't null; (x, y) is in local units.
		 * POST: The field may grow.
		 * RETURN: Nothing.
		 * THROWS: Nothing.
		 */
		void add(HdField field, double x, double y);
	}

	/**
	 * WHAT: Scatters something the wind brings over your range.
	 * FUNCTION: Tries spots at the pace of blown(), and adds the thing where the wind blows.
	 * WHY: Snow, sand and seeds all come in the same gusts.
	 * PRE: As air().
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void scatter(Thing thing, boolean on, double x, double y, double reach, double amount, double step,
		Recipe recipe)
	{
		for (int i = blown(thing, on, area, amount, step); i > 0; i--)
		{
			double spotX = x + field.near(reach);
			double spotY = y + field.near(reach);
			if (blows(spotX, spotY))
			{
				recipe.add(field, spotX, spotY);
			}
		}
	}

	/**
	 * WHAT: Adds something on tiles of one kind.
	 * FUNCTION: Picks a tile for each and a spot on it.
	 * WHY: Lava, water and swamps all work this way.
	 * PRE: As air(); tiles isn't null.
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void onTiles(Thing thing, boolean on, List<double[]> tiles, double amount, double step, Recipe recipe)
	{
		for (int i = due(thing, on, tiles.size(), amount, step); i > 0; i--)
		{
			double[] tile = pick(tiles);
			recipe.add(field, tile[0] + within(), tile[1] + within());
		}
	}

	/**
	 * WHAT: Life on lava: embers, glowing patches and bubbles that pop.
	 * FUNCTION: One onTiles() for each.
	 * WHY: Keeps air() short.
	 * PRE: As air().
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void lava(List<double[]> tiles, Ambience.Switches on, double amount, double step)
	{
		onTiles(Thing.LAVA_EMBER, on.embers, tiles, amount, step, Places::lavaEmber);
		onTiles(Thing.LAVA_GLOW, on.embers && glowing, tiles, amount, step, Places::lavaGlow);
		onTiles(Thing.LAVA_BUBBLE, on.embers, tiles, amount, step, Places::lavaBubble);
	}

	/**
	 * WHAT: Light on open water, slow ripples and a little mist.
	 * FUNCTION: One onTiles() for each; the shimmer comes with the gusts.
	 * WHY: Keeps air() short.
	 * PRE: As air().
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void water(List<double[]> tiles, Ambience.Switches on, double amount, double step)
	{
		for (int i = blown(Thing.SHIMMER, on.glints, tiles.size(), amount, step); i > 0; i--)
		{
			double[] tile = pick(tiles);
			double room = Ambience.roomIn(tile);
			if (room > 0 && blows(tile[0], tile[1]))
			{
				Places.shimmer(field, tile[0] + field.near(room), tile[1] + field.near(room));
			}
		}
		onWater(Thing.GLINT, on.glints, tiles, 0, amount, step,
			(where, x, y) -> Places.glint(where, x, y, Ambience.GLINT_HEIGHT));
		onWater(Thing.RIPPLE, on.glints, tiles, Ambience.SHORE_ROOM, amount, step, Places::ripple);
		onWater(Thing.WATER_MIST, on.glints, tiles, Ambience.SHORE_ROOM, amount, step, Places::waterMist);
	}

	/**
	 * WHAT: Puts a thing on random water tiles, clear of the bank.
	 * FUNCTION: As onTiles(), but it stays within the tile's room (Ambience.roomIn()), and tiles with no more room
	 * than least are passed over.
	 * WHY: Rings and mist spread, so they need open water all round. A glint only needs water under it.
	 * PRE: As onTiles(); least is in local units.
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void onWater(Thing thing, boolean on, List<double[]> tiles, double least, double amount, double step,
		Recipe recipe)
	{
		for (int i = due(thing, on, tiles.size(), amount, step); i > 0; i--)
		{
			double[] tile = pick(tiles);
			double room = Ambience.roomIn(tile);
			if (room > least)
			{
				recipe.add(field, tile[0] + field.near(room), tile[1] + field.near(room));
			}
		}
	}

	/**
	 * WHAT: Life in a swamp: fireflies, low mist and bubbles.
	 * FUNCTION: One onTiles() for each.
	 * WHY: Keeps air() short.
	 * PRE: As air().
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void swamp(List<double[]> tiles, Ambience.Switches on, double amount, double step)
	{
		onTiles(Thing.FIREFLY, on.swampLife, tiles, amount, step, Places::firefly);
		onTiles(Thing.SWAMP_MIST, on.swampLife, tiles, amount, step, Places::swampMist);
		onWater(Thing.SWAMP_BUBBLE, on.swampLife, tiles, 0, amount, step, Places::swampBubble);
	}

	/**
	 * WHAT: Your breath in the cold.
	 * FUNCTION: Every BREATH_EVERY seconds on snowy ground, adds a breath at your mouth, just as in the original look.
	 * WHY: The HD look's version of Ambience.breath().
	 * PRE: Client thread. height is yours and facing is the way you face, in radians.
	 * POST: A breath may be added.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if ambience or on is null.
	 */
	void breath(Ambience ambience, Ambience.Switches on, double x, double y, double height, double facing, double dt,
		double amount)
	{
		Checks.notNull(ambience, "ambience");
		boolean cold = Checks.notNull(on, "on").breath && ambience.isSnowy();
		if (rates.get(Thing.BREATH).count(cold, BREATH_RATE, stepOf(dt), 1) > 0 && hasRoom())
		{
			Places.breath(field, x + Math.cos(facing) * Ambience.MOUTH_REACH,
				y + Math.sin(facing) * Ambience.MOUTH_REACH, height * Ambience.MOUTH_HEIGHT, facing, amount);
		}
	}

	/**
	 * WHAT: The living scenery: trees, dead trees, fires, fountains and fungus.
	 * FUNCTION: Follows the same switches as Scenery.spawn(), from the same survey. Firelight is kept burning even when
	 * there's no room for anything else.
	 * WHY: The HD look's version of Scenery.spawn(). A light that went out whenever the screen got busy would blink.
	 * PRE: Client thread, after begin().
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if scenery or on is null.
	 */
	void scenery(Scenery scenery, Scenery.Switches on, double dt, double amount)
	{
		Checks.notNull(scenery, "scenery");
		Checks.notNull(on, "on");
		double step = stepOf(dt);
		if (!scenery.isDetailed())
		{
			return;
		}
		if (on.smoke && glowing)
		{
			for (Scenery.Spot fire : scenery.getFires())
			{
				lamps.keep(field, fire.x, fire.y, fire.top, fire.detail.size, amount);
			}
		}
		if (hasRoom())
		{
			trees(scenery.getTrees(), on, amount, step);
			graves(scenery.getDeadTrees(), on.deadTrees, amount, step);
			fires(scenery.getFires(), on, amount, step);
			fountains(scenery.getFountains(), on.mist, amount, step);
			fungi(scenery.getFungi(), on.spores, amount, step);
		}
	}

	/**
	 * WHAT: What falls from living trees: each one's own leaves, and drips in the wet.
	 * FUNCTION: Needles fall a bit less and fronds far less, so each tree counts for its look's plenty(), and is
	 * picked that often. Leaves come with the gusts.
	 * WHY: A pine sheds needles in ones and twos; a palm lets go of a frond now and then.
	 * PRE: As scenery().
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void trees(List<Scenery.Spot> trees, Scenery.Switches on, double amount, double step)
	{
		double plenty = 0;
		for (Scenery.Spot tree : trees)
		{
			plenty += tree.detail.look.plenty();
		}
		for (int i = blown(Thing.LEAF, on.leaves, plenty, amount, step); i > 0; i--)
		{
			Scenery.Spot tree = leafiest(trees, field.between(0, plenty));
			if (blows(tree.x, tree.y))
			{
				Places.tree(field, tree.detail.look, tree.x, tree.y, tree.top, tree.detail.wide);
			}
		}
		for (int i = due(Thing.TREE_DRIP, on.wet > 0, trees.size(), amount * on.wet, step); i > 0; i--)
		{
			Scenery.Spot tree = pick(trees);
			Places.drip(field, tree.x + field.near(tree.detail.wide), tree.y + field.near(tree.detail.wide),
				tree.top * Scenery.TREE_DRIP_HEIGHT, Weather.RAIN_COLOUR);
		}
	}

	/**
	 * WHAT: The tree a roll lands on.
	 * FUNCTION: Goes down the list, taking each tree's plenty() off the roll until nothing is left.
	 * WHY: See trees().
	 * PRE: trees isn't empty; roll is between 0 and the sum of every plenty().
	 * POST: Nothing changes.
	 * RETURN: the tree
	 * THROWS: Nothing.
	 */
	static Scenery.Spot leafiest(List<Scenery.Spot> trees, double roll)
	{
		double left = roll;
		for (Scenery.Spot tree : trees)
		{
			left -= tree.detail.look.plenty();
			if (left < 0)
			{
				return tree;
			}
		}
		return trees.get(trees.size() - 1);
	}

	/**
	 * WHAT: What haunts dead trees: ghostlights, a dry leaf now and then, and low mist.
	 * FUNCTION: One loop for each; the leaves come with the gusts.
	 * WHY: Keeps scenery() short.
	 * PRE: As scenery().
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void graves(List<Scenery.Spot> trees, boolean on, double amount, double step)
	{
		for (int i = due(Thing.GHOST, on, trees.size(), amount, step); i > 0; i--)
		{
			Scenery.Spot tree = pick(trees);
			Places.ghost(field, tree.x, tree.y, tree.top);
		}
		for (int i = blown(Thing.DRY_LEAF, on, trees.size(), amount, step); i > 0; i--)
		{
			Scenery.Spot tree = pick(trees);
			if (blows(tree.x, tree.y))
			{
				Places.tree(field, TreeLook.DRY, tree.x, tree.y, tree.top, tree.detail.wide);
			}
		}
		for (int i = due(Thing.GRAVE_MIST, on, trees.size(), amount, step); i > 0; i--)
		{
			Scenery.Spot tree = pick(trees);
			Places.graveMist(field, tree.x, tree.y);
		}
	}

	/**
	 * WHAT: What fires give off: smoke, sparks, hot air and, underground, lit dust.
	 * FUNCTION: One loop for each, starting where the flame is.
	 * WHY: Keeps scenery() short.
	 * PRE: As scenery().
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void fires(List<Scenery.Spot> fires, Scenery.Switches on, double amount, double step)
	{
		for (int i = due(Thing.SMOKE, on.smoke, fires.size(), amount, step); i > 0; i--)
		{
			Scenery.Spot fire = pick(fires);
			Places.fireSmoke(field, fire.x, fire.y, fire.top, fire.detail.flame, fire.detail.size);
		}
		for (int i = due(Thing.SPARK, on.smoke, fires.size(), amount, step); i > 0; i--)
		{
			Scenery.Spot fire = pick(fires);
			Places.fireSpark(field, fire.x, fire.y, fire.top, fire.detail.flame, fire.detail.size);
		}
		for (int i = due(Thing.HAZE, on.smoke && glowing, fires.size(), amount, step); i > 0; i--)
		{
			Scenery.Spot fire = pick(fires);
			Places.fireHaze(field, fire.x, fire.y, fire.top, fire.detail.flame, fire.detail.size);
		}
		for (int i = due(Thing.TORCH_DUST, on.torchDust, fires.size(), amount, step); i > 0; i--)
		{
			Scenery.Spot fire = pick(fires);
			Places.torchDust(field, fire.x, fire.y, fire.top);
		}
	}

	/**
	 * WHAT: What fountains and waterfalls give off: mist, glints, and water spilling from tier to tier.
	 * FUNCTION: One loop for each. Mist and glints start on the fountain's own water, or around a waterfall's middle.
	 * A waterfall has no tiers, so nothing spills there.
	 * WHY: Keeps scenery() short.
	 * PRE: As scenery().
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void fountains(List<Scenery.Spot> fountains, boolean on, double amount, double step)
	{
		for (int i = due(Thing.SPRAY, on, fountains.size(), amount, step); i > 0; i--)
		{
			Scenery.Spot fountain = pick(fountains);
			if (fountain.water != null)
			{
				double[] spot = fountain.water.spot(this::chance);
				Places.spray(field, fountain.x + spot[0], fountain.y + spot[1], spot[2], fountain.isBloody());
				continue;
			}
			double reach = fountain.detail.wide * SPRAY_REACH;
			Places.spray(field, fountain.x + field.near(reach), fountain.y + field.near(reach),
				fountain.top * field.between(LOWEST_SPRAY, HIGHEST_SPRAY), fountain.isBloody());
		}
		for (int i = due(Thing.SPILL_HIGH, on, fountains.size(), amount, step); i > 0; i--)
		{
			spill(pick(fountains), true);
		}
		for (int i = due(Thing.SPILL_LOW, on, fountains.size(), amount, step); i > 0; i--)
		{
			spill(pick(fountains), false);
		}
		for (int i = due(Thing.FOUNTAIN_GLINT, on, fountains.size(), amount, step); i > 0; i--)
		{
			Scenery.Spot fountain = pick(fountains);
			if (fountain.water != null)
			{
				double[] spot = fountain.water.spot(this::chance);
				Places.glint(field, fountain.x + spot[0], fountain.y + spot[1], spot[2], fountain.isBloody());
				continue;
			}
			double reach = fountain.detail.wide * GLINT_REACH;
			Places.glint(field, fountain.x + field.near(reach), fountain.y + field.near(reach),
				fountain.top * field.between(LOWEST_GLINT, HIGHEST_GLINT), fountain.isBloody());
		}
	}

	/**
	 * WHAT: One drop of a fountain.
	 * FUNCTION: Asks its water for a drop of its highest fall when high, otherwise of its lowest.
	 * WHY: Shared by the two loops in fountains().
	 * PRE: None.
	 * POST: A drop is added, unless the fountain has no falls to read or no spot suits.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void spill(Scenery.Spot fountain, boolean high)
	{
		double[] drop = fountain.water == null ? null : fountain.water.drop(high, this::chance);
		if (drop != null)
		{
			Places.spill(field, fountain.x, fountain.y, drop, fountain.isBloody());
		}
	}

	/** A random number from 0 to 1, for Water to pick its spots with. */
	private double chance()
	{
		return field.between(0, 1);
	}

	/**
	 * WHAT: What fungus gives off underground: glowing spores and a soft light on the ground.
	 * FUNCTION: One loop for each.
	 * WHY: Keeps scenery() short.
	 * PRE: As scenery().
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void fungi(List<Scenery.Spot> fungi, boolean on, double amount, double step)
	{
		for (int i = due(Thing.SPORE, on, fungi.size(), amount, step); i > 0; i--)
		{
			Scenery.Spot fungus = pick(fungi);
			Places.spore(field, fungus.x, fungus.y, fungus.top);
		}
		for (int i = due(Thing.FUNGUS_GLOW, on && glowing, fungi.size(), amount, step); i > 0; i--)
		{
			Scenery.Spot fungus = pick(fungi);
			Places.fungusGlow(field, fungus.x, fungus.y, fungus.top);
		}
	}

	/**
	 * WHAT: Life underground: drips, mist, bats and fish.
	 * FUNCTION: Follows the same switch as Caves.spawn(). Drips and mist go anywhere within your range, bats cross
	 * near you in threes, and fish leap from the pools Caves found.
	 * WHY: The HD look's version of Caves.spawn(). Fish that swim under the surface are still drawn by the original.
	 * PRE: Client thread, after begin(). (x, y) is where you stand.
	 * POST: Things may be added.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if caves or ambience is null.
	 */
	void caves(Caves caves, boolean on, Ambience ambience, double x, double y, double dt, double amount)
	{
		boolean below = Checks.notNull(caves, "caves").isUnderground() && on;
		double reach = Checks.notNull(ambience, "ambience").spawnArea();
		double step = stepOf(dt);
		if (!hasRoom())
		{
			return;
		}
		field.setEdge(reach, false);
		for (int i = due(Thing.CAVE_DRIP, below, area, amount, step); i > 0; i--)
		{
			Places.drip(field, x + field.near(reach), y + field.near(reach),
				field.between(Caves.DRIP_LOW, Caves.DRIP_HIGH), Caves.DRIP_COLOUR);
		}
		for (int i = due(Thing.CAVE_MIST, below, area, amount, step); i > 0; i--)
		{
			Places.caveMist(field, x + field.near(reach), y + field.near(reach));
		}
		field.setEdge(0, false);
		for (int i = due(Thing.BATS, below, Math.min(BATS_AREA, area), amount, step); i > 0; i--)
		{
			double from = field.near(Math.PI);
			double start = Math.min(BATS_FROM, reach * Caves.BAT_EDGE);
			Places.bats(field, x + Math.cos(from) * start, y + Math.sin(from) * start,
				from + Math.PI + field.near(Caves.BAT_AIM));
		}
		List<double[]> pool = caves.getPool();
		for (int i = due(Thing.LEAP, below, pool.size(), amount, step); i > 0; i--)
		{
			double[] tile = pick(pool);
			if (isNear(tile, x, y, reach))
			{
				Caves.FishSpecies species = Caves.speciesFor(field.between(0, Caves.FishSpecies.TOTAL_WEIGHT));
				Places.leap(field, tile[0], tile[1], field.near(Math.PI), LEAPER_SIZE * species.size,
					(pen, size, age, phase, alpha) -> fishPainter.paint(pen, species, size, age, phase, alpha));
			}
		}
		for (int i = due(Thing.RISE, below, pool.size(), amount, step); i > 0; i--)
		{
			double[] tile = pick(pool);
			if (isNear(tile, x, y, reach))
			{
				Places.rise(field, tile[0] + field.near(Caves.RISE_REACH), tile[1] + field.near(Caves.RISE_REACH));
			}
		}
	}

	/**
	 * WHAT: Whether a tile is within your range.
	 * FUNCTION: Compares the further of its two distances with reach.
	 * WHY: Caves surveys a little further than things show.
	 * PRE: tile holds x and y.
	 * POST: Nothing changes.
	 * RETURN: true when it is
	 * THROWS: Nothing.
	 */
	private static boolean isNear(double[] tile, double x, double y, double reach)
	{
		return Math.max(Math.abs(tile[0] - x), Math.abs(tile[1] - y)) <= reach;
	}

	/**
	 * WHAT: The low mist that hangs around in rain.
	 * FUNCTION: Adds mist within your range while it rains, more the wetter it is, but not under a roof.
	 * WHY: Rain in the HD look has a little haze under it.
	 * PRE: Client thread, after begin() and Weather.frame(). (x, y) is where you stand.
	 * POST: Mist may be added.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if weather or ambience is null.
	 */
	void rainMist(Weather weather, Ambience ambience, double x, double y, double dt, double amount)
	{
		Checks.notNull(ambience, "ambience");
		boolean raining = Checks.notNull(weather, "weather").isRaining();
		double reach = ambience.spawnArea();
		field.setEdge(reach, false);
		for (int i = due(Thing.RAIN_MIST, raining, area, amount * weather.wetness() * weather.getDensity(),
			stepOf(dt)); i > 0; i--)
		{
			double spotX = x + field.near(reach);
			double spotY = y + field.near(reach);
			if (!weather.sheltered(spotX, spotY))
			{
				Places.rainMist(field, spotX, spotY);
			}
		}
		field.setEdge(0, false);
	}

	/**
	 * WHAT: How many more drops the weather may add.
	 * FUNCTION: That share of the limit, less what's alive.
	 * WHY: The same share as in the original look.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: how many, 0 or less when full
	 * THROWS: Nothing.
	 */
	@Override
	public long room(double share)
	{
		return field.roomIn(share);
	}

	/**
	 * WHAT: The way the wind blows.
	 * FUNCTION: The HD look's wind.
	 * WHY: Sheets of rain should move the way the drops lean.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the angle in radians
	 * THROWS: Nothing.
	 */
	@Override
	public double angle()
	{
		return field.getWind().getAngle();
	}

	/**
	 * WHAT: One drip off a roof.
	 * FUNCTION: Asks Places for a drip in the colour of rain.
	 * WHY: Weather finds the eaves; this shows the drop.
	 * PRE: z is above the ground.
	 * POST: A drip may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	@Override
	public void drip(double x, double y, double z)
	{
		Places.drip(field, x, y, z, Weather.RAIN_COLOUR);
	}

	/**
	 * WHAT: One raindrop.
	 * FUNCTION: Asks Places for a drop that lands on the spot. It fades out towards edge, in a circle.
	 * WHY: Weather decides where it rains; this shows the drop.
	 * PRE: fall is above 0.
	 * POST: A drop may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	@Override
	public void rain(double landX, double landY, double z, double fall, double push, boolean pool, double edge)
	{
		field.setEdge(edge, true);
		Places.rain(field, landX, landY, z, fall, push, Weather.RAIN_COLOUR, pool);
		field.setEdge(0, false);
	}

	/**
	 * WHAT: One snowflake of a snowstorm.
	 * FUNCTION: Asks Places for a flake that comes down near the spot and fades out towards edge, as snowfall does.
	 * WHY: Weather decides where it snows; this shows the flake.
	 * PRE: Local units; edge is above 0.
	 * POST: The flake is falling, if there's room.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	@Override
	public void snow(double x, double y, double edge)
	{
		field.setEdge(edge, false);
		Places.snow(field, x, y);
		field.setEdge(0, false);
	}

	/**
	 * WHAT: Moves everything on.
	 * FUNCTION: Moves the wind and every thing by dt.
	 * WHY: Called once a frame.
	 * PRE: Client thread.
	 * POST: Finished things are gone.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void update(double dt)
	{
		shownFor += stepOf(dt);
		field.update(dt);
	}

	/**
	 * WHAT: Draws everything.
	 * FUNCTION: Points the eye and the canvas, then draws each thing through guard.
	 * WHY: Called once a frame, after Occlusion.collect().
	 * PRE: Client thread, while rendering. (x, y) is where you stand.
	 * POST: g may be left with another colour, stroke or transform, which guard puts back.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if g, quality, view or guard is null.
	 */
	void draw(Graphics2D g, ImmersiveWorldConfig.Quality quality, WorldView view, int plane, double x, double y,
		Consumer<Runnable> guard)
	{
		Checks.notNull(quality, "quality");
		eye.aim(view, plane, x, y);
		canvas.begin(g, quality.glow, quality.details, x, y, shownFor);
		field.draw(canvas, guard);
	}

	/**
	 * WHAT: Whether there's nothing to draw.
	 * FUNCTION: Asks the field.
	 * WHY: Lets the overlay stop early.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when it's empty
	 * THROWS: Nothing.
	 */
	boolean isEmpty()
	{
		return field.isEmpty();
	}

	/**
	 * WHAT: Drops everything.
	 * FUNCTION: Clears the field, the firelight and what's owed to every rate.
	 * WHY: For a new area, and when the HD look is switched.
	 * PRE: Client thread.
	 * POST: Nothing shows until something is added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void clear()
	{
		field.clear();
		lamps.clear();
		for (Rate rate : rates.values())
		{
			rate.clear();
		}
	}

	/**
	 * WHAT: The field, for tests.
	 * FUNCTION: Returns it.
	 * WHY: Tests count what was added.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the field
	 * THROWS: Nothing.
	 */
	HdField getField()
	{
		return field;
	}

	/**
	 * WHAT: A safe step in time.
	 * FUNCTION: dt, but never below 0 or above Particles.MAX_STEP.
	 * WHY: A frozen client shouldn't add a flood of things.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the step in seconds
	 * THROWS: Nothing.
	 */
	private static double stepOf(double dt)
	{
		return dt > 0 ? Math.min(dt, Particles.MAX_STEP) : 0;
	}

	/**
	 * WHAT: One of a list, at random.
	 * FUNCTION: Rolls the dice for an index.
	 * WHY: Picks a tree, a fire or a tile.
	 * PRE: all isn't empty.
	 * POST: The dice roll once.
	 * RETURN: the one picked
	 * THROWS: Nothing.
	 */
	private <T> T pick(List<T> all)
	{
		return all.get(Math.min(all.size() - 1, (int) field.between(0, all.size())));
	}

	/**
	 * WHAT: How far from a tile's middle to put something.
	 * FUNCTION: Anywhere on the tile.
	 * WHY: Keeps things from lining up in a grid.
	 * PRE: None.
	 * POST: The dice roll once.
	 * RETURN: the distance along one axis
	 * THROWS: Nothing.
	 */
	private double within()
	{
		return field.near(Ground.TILE_SIZE / 2.0);
	}
}
