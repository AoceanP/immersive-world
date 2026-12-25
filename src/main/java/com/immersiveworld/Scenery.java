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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.DecorativeObject;
import net.runelite.api.DynamicObject;
import net.runelite.api.GameObject;
import net.runelite.api.Model;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

/**
 * WHAT: The living scenery around you: leaves falling from trees, will-o'-wisps and grave mist at dead trees, smoke
 * and sparks from fires, mist at fountains, and underground, spores from fungus and dust in torch light.
 * FUNCTION:
 * 1. refresh() looks at the objects within radius() once a game tick, names each one with sourceOf(), and
 *    keeps the trees, dead trees, fires, fountains and fungus as Spots with their centre and top. Every living
 *    tree is checked by shapeOf() and TreeKinds, since the game gives bare trees the same names.
 * 2. spawn() runs every frame and adds particles at each source's rate, from a random spot of that source.
 * WHY: The ground makes the world answer your steps; the scenery makes it move on its own. Reading the objects the
 * game already draws means every tree and torch in the game joins in, with no list of places.
 * PRE: Client thread. Positions are local units.
 * POST: Remembers the last list of spots and the spawn timers.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
@Singleton
class Scenery
{
	/** How far the scenery survey reaches at the normal range, in tiles each way. */
	static final int SCENERY_RADIUS = 10;
	/** The most spots of one source kept, so a forest doesn't make a huge list. */
	static final int MAX_SPOTS = 40;
	/** The lowest and highest an object's top is taken to be, in local units, whatever its model says. */
	static final int MIN_TOP = 30;
	static final int MAX_TOP = 900;
	/** Words that mean an object gives off nothing, even if it sounds like a tree or a fire. */
	private static final String[] SKIP_WORDS =
	{
		"dead", "dying", "stump", "patch", "fallen", "burnt", "unlit", "altar", "wood"
	};
	/** Trees the game sometimes names without the word "tree". */
	private static final List<String> BARE_TREES = List.of("oak", "willow", "maple", "yew", "teak", "mahogany");
	/** Words that name a fungus. */
	private static final List<String> FUNGUS_WORDS = List.of("fungus", "fungi", "mushroom", "toadstool");
	/** Names of trees that are dead whatever their model, checked before the skip words. */
	private static final List<String> DEAD_TREE_NAMES = List.of("dead tree", "dying tree");
	/** Trees the original look leaves alone, as their names don't end in "tree": "Pine", "Palm" and "Jungle palm". */
	private static final String PINE_NAME = "pine";
	private static final String PALM_NAME = "palm";
	/** Palms in pots are too small to drop fronds. */
	private static final String POTTED_WORD = "potted";
	/** Words in the names of fountains and waterfalls with no water in them. */
	private static final List<String> NO_WATER_WORDS = List.of("broken", "(dry)", "rocks");
	/** Fires that are only lit some of the time under the same name. */
	private static final String HEARTH_WORD = "fireplace";
	/** Waterfalls keep to their middle: the water at their top is often the river behind them. */
	private static final String FALLS_WORD = "waterfall";
	/** The height the game reports for a model it hasn't measured yet. It isn't a real height. */
	static final int UNMEASURED_HEIGHT = 1000;
	/** The least a tree with leaves stands, in local units (a tile); lower ones are stumps with ferns around them. */
	static final double STANDING_TREE = Ground.TILE_SIZE;
	/** Trees whose leaves are red or see-through blue, which the leaf colours don't cover. */
	private static final List<String> COLOURED_TREES = List.of("maple", "crystal");

	// Falling leaves.
	/** Leaves per second for each tree nearby, and the most per second in all. */
	static final double LEAVES_PER_TREE = 0.6;
	static final double LEAF_MAX_RATE = 6;
	/** A tree's top when its model doesn't say, in local units. */
	static final int TREE_TOP = 380;
	/** Leaves start between this part of the tree's height and its top. */
	static final double CANOPY_LOW = 0.6;
	/** How far from the trunk a leaf may start, either way on each axis, in local units. */
	static final double CANOPY_REACH = 110;
	/** Rain drips per second for each living tree at full wetness, and the most per second in all. */
	static final double DRIPS_PER_TREE = 0.5;
	static final double TREE_DRIP_MAX_RATE = 12;
	/** Tree drips fall from this part of the tree's height. */
	static final double TREE_DRIP_HEIGHT = 0.7;
	/** Leaf fall speed range, in local units per second. */
	static final double LEAF_FALL_SLOW = 35;
	static final double LEAF_FALL_FAST = 55;
	/** Sideways drift of a leaf, either way, in local units per second. */
	static final double LEAF_DRIFT = 22;
	/** Leaves lie on the ground this many seconds after landing, fading away, before they go. */
	static final double LEAF_REST_SECONDS = 3;
	/** The share of leaves in a tree's first colour. */
	static final double LEAF_MIX = 0.5;
	/** Leaf half-length, in pixels; the leaf is drawn twice this long. */
	static final float LEAF_SIZE = 4.5f;
	/** Leaf colours: everyday trees, willows, maples, yews and magic trees. */
	static final int GREEN_LEAF = 0x6FA53A;
	static final int YELLOW_LEAF = 0xC9B547;
	static final int WILLOW_LEAF = 0xA8C35A;
	static final int MAPLE_LEAF = 0xD9622B;
	static final int MAPLE_GOLD = 0xE3A03A;
	static final int YEW_LEAF = 0x3F6B2E;
	static final int MAGIC_LEAF = 0x9FD8E8;
	/** Each tree's second colour, its own so the overlay can shape its leaves: willow, yew and magic. */
	static final int WILLOW_DARK = 0x8CAE48;
	static final int YEW_LIGHT = 0x587F3A;
	static final int MAGIC_PALE = 0xC6ECF4;

	// Dead trees: their shape, will-o'-wisps, dry leaves and grave mist.
	/** Where a colour's hue, saturation and lightness sit in the game's 16-bit HSL, and how wide each is. */
	private static final int HUE_SHIFT = 10;
	private static final int SATURATION_SHIFT = 7;
	private static final int HUE_MASK = 63;
	private static final int SATURATION_MASK = 7;
	private static final int LIGHTNESS_MASK = 127;
	/** A face the game doesn't draw: its third colour is this, or its transparency is INVISIBLE_FACE. */
	private static final int HIDDEN_FACE_COLOUR = -2;
	private static final int INVISIBLE_FACE = 255;
	/** Turns a signed byte into 0 to 255. */
	private static final int BYTE_MASK = 0xFF;
	/** A face with no texture has this texture id. */
	private static final int NO_TEXTURE = -1;
	/** The lowest hue that reads as a leaf (yellow, green and on round); below it is brown bark. */
	static final int LEAF_HUE = 9;
	/** The least saturation a leaf has; greyer faces are bark, ash or snow. */
	static final int LEAF_SATURATION = 2;
	/** The part of the faces up in a tree that must be leaves (by texture or hue) for it to count as alive. */
	static final double LEAFY_SHARE = 0.1;
	/** A grey face this light is snow, and a bare tree with this part of its faces snowy is left alone. */
	static final int SNOW_LIGHTNESS = 80;
	static final double SNOW_SHARE = 0.15;
	/** Will-o'-wisps per second for each dead tree nearby, and the most per second in all. */
	static final double GHOSTLIGHTS_PER_TREE = 0.3;
	static final double GHOSTLIGHT_MAX_RATE = 3;
	/** Wisps start between these parts of the tree's height. */
	static final double GHOSTLIGHT_LOW = 0.2;
	static final double GHOSTLIGHT_HIGH = 0.7;
	/** How far from the trunk a wisp may start, either way on each axis, in local units. */
	static final double GHOSTLIGHT_REACH = 90;
	/** Wisp speed range, in local units per second. */
	static final double GHOSTLIGHT_SLOW = 8;
	static final double GHOSTLIGHT_FAST = 18;
	/** Wisp life range, in seconds. */
	static final double GHOSTLIGHT_SHORT = 5;
	static final double GHOSTLIGHT_LONG = 8;
	/** Wisp core radius, in pixels; its glow is a few times bigger. */
	static final float GHOSTLIGHT_SIZE = 2.2f;
	/** Wisp colours: a pale ghostly green and a cold blue-white. */
	static final int GHOST_GREEN = 0x9FF5D8;
	static final int GHOST_BLUE = 0xC4D4FF;
	/** The share of wisps in green. */
	static final double GHOST_MIX = 0.6;
	/** Dry leaves per second for each dead tree nearby, and the most per second in all. */
	static final double DRY_LEAVES_PER_TREE = 0.15;
	static final double DRY_LEAF_MAX_RATE = 2;
	/** Dry leaf colours: a withered brown and an ashen grey. */
	static final int DRY_LEAF = 0x8A7B66;
	static final int ASH_LEAF = 0x6F6B64;
	/** Grave mist puffs per second for each dead tree nearby, and the most per second in all. */
	static final double GRAVE_MIST_PER_TREE = 0.4;
	static final double GRAVE_MIST_MAX_RATE = 4;
	/** How far from the trunk grave mist may start, either way on each axis, in local units. */
	static final double GRAVE_MIST_REACH = 100;
	/** Grave mist starts between these heights, in local units, hugging the ground. */
	static final double GRAVE_MIST_LOW = 5;
	static final double GRAVE_MIST_HIGH = 25;
	/** Grave mist rise speed range, in local units per second. */
	static final double GRAVE_MIST_RISE_LOW = 2;
	static final double GRAVE_MIST_RISE_HIGH = 6;
	/** Grave mist life range, in seconds. */
	static final double GRAVE_MIST_SHORT = 3;
	static final double GRAVE_MIST_LONG = 5;
	/** Grave mist puff radius, in local units, and colour: a cold blue-grey. */
	static final float GRAVE_MIST_SIZE = 45f;
	static final int GRAVE_MIST_COLOUR = 0x9AA6A8;

	// Fire smoke and sparks.
	/** Smoke puffs and sparks per second for each fire nearby, and the most per second in all. */
	static final double SMOKE_PER_FIRE = 1.4;
	static final double SMOKE_MAX_RATE = 10;
	static final double SPARKS_PER_FIRE = 2;
	static final double SPARK_MAX_RATE = 12;
	/** A fire's top when its model doesn't say, in local units. */
	static final int FIRE_TOP = 60;
	/** How far from the flame's middle smoke and sparks may start, either way, in local units. */
	static final double FLAME_REACH = 14;
	/** Smoke rise speed range, in local units per second. */
	static final double SMOKE_RISE_LOW = 45;
	static final double SMOKE_RISE_HIGH = 70;
	/** Sideways drift of smoke, either way, in local units per second. */
	static final double SMOKE_DRIFT = 10;
	/** Smoke life range, in seconds. */
	static final double SMOKE_SHORT = 2.5;
	static final double SMOKE_LONG = 3.5;
	/** Smoke puff base radius, in local units; the overlay draws it from 0.4 to 1.6 times this as it grows. */
	static final float SMOKE_SIZE = 30f;
	/** Smoke colour: a soft grey. */
	static final int SMOKE_COLOUR = 0x9A9792;
	/** Spark rise speed range, in local units per second. */
	static final double SPARK_RISE_LOW = 80;
	static final double SPARK_RISE_HIGH = 140;
	/** Sideways drift of a spark, either way, in local units per second. */
	static final double SPARK_DRIFT = 18;
	/** Spark life range, in seconds. */
	static final double SPARK_SHORT = 0.6;
	static final double SPARK_LONG = 1.1;
	/** Spark radius, in pixels. */
	static final float SPARK_SIZE = 1.6f;
	/** Spark colour: a bright orange. */
	static final int SPARK_COLOUR = 0xFFB04A;

	// Fountain mist.
	/** Mist puffs and droplets per second for each fountain nearby, and the most per second in all. */
	static final double MIST_PER_FOUNTAIN = 1.2;
	static final double MIST_MAX_RATE = 6;
	static final double DROPLETS_PER_FOUNTAIN = 3;
	static final double DROPLET_MAX_RATE = 12;
	/** A fountain's top when its model doesn't say, in local units. */
	static final int FOUNTAIN_TOP = 140;
	/** A waterfall's mist and droplets start at this part of its height. */
	static final double MIST_HEIGHT = 0.6;
	/** How far from a waterfall's middle they may start, either way on each axis, in local units. */
	static final double SPRAY_REACH = 60;
	/** Mist rise speed range, in local units per second. */
	static final double MIST_RISE_LOW = 8;
	static final double MIST_RISE_HIGH = 16;
	/** Mist life range, in seconds. */
	static final double MIST_SHORT = 1.5;
	static final double MIST_LONG = 2.5;
	/** Fountain mist puff radius, in local units. */
	static final float FOUNTAIN_MIST_SIZE = 50f;
	/** Fountain mist colour: a pale blue-white. */
	static final int FOUNTAIN_MIST_COLOUR = 0xE8F4FF;
	/** The mist and drops of a fountain that runs with blood. */
	static final int BLOOD_MIST_COLOUR = 0xB0302A;
	static final int BLOOD_DROP_COLOUR = 0x9E1414;
	/** A fountain runs with blood when this part of its faces are this strong a red, and few are water blue. */
	static final double BLOOD_SHARE = 0.025;
	static final int BLOOD_SATURATION = 5;
	/** The dry fountain of the Elid quest and the frozen one in Enakhra's Temple, which are only named "Fountain". */
	private static final Set<Integer> DRY_FOUNTAINS = Set.of(10437, 11007);
	/** The texture on the water of most old fountains, which Surface doesn't list as no floor uses it. */
	private static final int FOUNTAIN_TEXTURE = 17;
	/** There must be more than this many red faces for each blue one, or it's water beside something red. */
	static final int RED_FOR_BLUE = 2;
	/** The hues of the game's water, how strong they are at least, and how weak the palest water is. */
	static final int WATER_HUE_LOW = 24;
	static final int WATER_HUE_HIGH = 44;
	static final int WATER_SATURATION = 2;
	static final int PALE_SATURATION = 1;

	// Underground: fungus spores and dust in torch light, both drawn as glowing SPORE specks.
	/** A fungus's top when its model doesn't say, in local units. */
	static final int FUNGUS_TOP = 50;
	/** Spores per second for each fungus nearby, and the most per second in all. */
	static final double SPORES_PER_FUNGUS = 0.8;
	static final double SPORE_MAX_RATE = 8;
	/** How far from a fungus's middle spores may start, either way on each axis, in local units. */
	static final double SPORE_REACH = 40;
	/** Spore rise speed range and sideways drift either way, in local units per second. */
	static final double SPORE_RISE_LOW = 10;
	static final double SPORE_RISE_HIGH = 25;
	static final double SPORE_DRIFT = 8;
	/** Spore life range, in seconds. */
	static final double SPORE_SHORT = 3;
	static final double SPORE_LONG = 5;
	/** Spore size (core radius in pixels, before Lens) and colour: a pale glowing green. */
	static final float SPORE_SIZE = 1.6f;
	static final int SPORE_COLOUR = 0x8FF0C4;
	/** Dust specks per second for each torch or fire nearby, and the most per second in all. */
	static final double DUST_PER_TORCH = 1.5;
	static final double TORCH_DUST_MAX_RATE = 10;
	/** How far from a torch's middle dust may hang, either way on each axis, in local units. */
	static final double TORCH_DUST_REACH = 90;
	/** Dust hangs from this part of the torch's height to this part. */
	static final double TORCH_DUST_LOW = 0.5;
	static final double TORCH_DUST_HIGH = 1.8;
	/** The fastest torch dust drifts, either way on each axis, in local units per second. */
	static final double TORCH_DUST_DRIFT = 5;
	/** Torch dust life range, in seconds. */
	static final double TORCH_DUST_SHORT = 3;
	static final double TORCH_DUST_LONG = 6;
	/** Torch dust size (core radius in pixels, before Lens) and colour: a warm firelit gold. */
	static final float TORCH_DUST_SIZE = 1.1f;
	static final int TORCH_DUST_COLOUR = 0xFFD8A0;

	/**
	 * WHAT: What a scenery object gives off.
	 * FUNCTION: TREE drops leaves, DEAD_TREE gives off will-o'-wisps, dry leaves and grave mist, FIRE smokes and
	 * sparks (and lights dust underground), FOUNTAIN mists, FUNGUS gives off spores underground; NONE does nothing.
	 * WHY: Names one job per object, so spawn() just reads the list for each.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	enum Source
	{
		TREE, DEAD_TREE, FIRE, FOUNTAIN, FUNGUS, NONE
	}

	/**
	 * WHAT: One living object: where it is, how tall, and its two colours.
	 * FUNCTION: Plain fields set once by refresh() or a test.
	 * WHY: spawn() needs only these, not the game object.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Not applicable.
	 */
	static final class Spot
	{
		final Source source;
		// The object's centre, in local units, and its top, in local units above the ground.
		final double x;
		final double y;
		final double top;
		// Two colours to pick between, such as two shades of leaf; for a fountain, its mist's and its drops'.
		final int colourA;
		final int colourB;
		// What only the HD look needs, or null while it's off.
		final Detail detail;
		// A fountain's water, or null for anything else, waterfalls included.
		Water water;

		/**
		 * WHAT: Makes a spot for the original look.
		 * FUNCTION: The full constructor, with no detail.
		 * WHY: Only the HD look needs the detail.
		 * PRE: source isn't null; top is above 0.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: NullPointerException if source is null; IllegalArgumentException if top isn't above 0.
		 */
		Spot(Source source, double x, double y, double top, int colourA, int colourB)
		{
			this(source, x, y, top, colourA, colourB, null);
		}

		/**
		 * WHAT: Makes a spot.
		 * FUNCTION: Stores every value given.
		 * WHY: refresh() and tests build these.
		 * PRE: source isn't null; top is above 0; detail may be null.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: NullPointerException if source is null; IllegalArgumentException if top isn't above 0.
		 */
		Spot(Source source, double x, double y, double top, int colourA, int colourB, Detail detail)
		{
			this.detail = detail;
			this.source = Checks.notNull(source, "source");
			this.x = x;
			this.y = y;
			this.top = Checks.above(top, 0, "top");
			this.colourA = colourA;
			this.colourB = colourB;
		}

		/**
		 * WHAT: Whether it's a fountain that runs with blood.
		 * FUNCTION: By the colour of its drops.
		 * WHY: The HD look picks its own reds.
		 * PRE: None.
		 * POST: Nothing changes.
		 * RETURN: true when it does
		 * THROWS: Nothing.
		 */
		boolean isBloody()
		{
			return source == Source.FOUNTAIN && colourB == BLOOD_DROP_COLOUR;
		}

		/** Where a fountain's next mist or drop starts, as {x, y, height}: on its water, or by a waterfall's middle. */
		double[] start(Particles particles)
		{
			double[] spot = water != null ? water.spot(() -> particles.between(0, 1)) : new double[]
			{
				near(particles, SPRAY_REACH), near(particles, SPRAY_REACH), top * MIST_HEIGHT
			};
			spot[0] += x;
			spot[1] += y;
			return spot;
		}
	}

	/**
	 * WHAT: What was measured of one object, and what it looked like then.
	 * FUNCTION: Holds the name, the height and the detail.
	 * WHY: Tells detailFor() when an object has changed and must be measured again.
	 * PRE: Nothing is null.
	 * POST: Not applicable; it never changes once made.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	private static final class Measured
	{
		private final String name;
		private final double top;
		private final Detail detail;

		/**
		 * WHAT: Makes one.
		 * FUNCTION: Stores what it's given.
		 * WHY: detailFor() makes one for each object it measures.
		 * PRE: Nothing is null.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Measured(String name, double top, Detail detail)
		{
			this.name = name;
			this.top = top;
			this.detail = detail;
		}
	}

	private final Client client;
	// What each object name gives off, so the words are only matched once per name.
	private final Map<String, Source> sources = new HashMap<>();
	// What the model of each tree says it is, by id and number of faces, so each shape is only read once.
	private final Map<Long, Source> shapes = new HashMap<>();
	// What the HD look measured of each object, so each model is only measured once.
	private final Map<Integer, Measured> measured = new HashMap<>();
	/** Whether each fountain runs with blood, by object id, and its water, by id, place and number of faces. */
	private final Map<Integer, Boolean> bloody = new HashMap<>();
	private final Map<List<Integer>, Water> waters = new HashMap<>();
	// The last survey, one list per source.
	private final List<Spot> trees = new ArrayList<>();
	private final List<Spot> deadTrees = new ArrayList<>();
	private final List<Spot> fires = new ArrayList<>();
	private final List<Spot> fountains = new ArrayList<>();
	private final List<Spot> fungi = new ArrayList<>();
	/** The Particle range as a scale, 1 being normal. */
	private double range = 1;
	/** Whether the HD look is on, so spots carry a Detail and pines and palms named just that count as trees. */
	private boolean hdLook;
	// Spawn timers: part-particles carried from frame to frame, so slow rates still add up.
	private double leafDue;
	private double treeDripDue;
	private double smokeDue;
	private double sparkDue;
	private double mistDue;
	private double dropletDue;
	private double sporeDue;
	private double torchDustDue;
	private double ghostlightDue;
	private double dryLeafDue;
	private double graveMistDue;

	/**
	 * WHAT: Makes the scenery reader with no survey yet.
	 * FUNCTION: Stores the client.
	 * WHY: Injected by RuneLite, one per plugin; tests pass null and use set().
	 * PRE: None.
	 * POST: Nothing spawns until refresh() or set().
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	@Inject
	Scenery(Client client)
	{
		this.client = client;
	}

	/**
	 * WHAT: Which living scenery is on.
	 * FUNCTION: Plain switches, read from the config by the overlay each frame.
	 * WHY: Each can be turned off on its own.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	static final class Switches
	{
		boolean leaves;
		/** Will-o'-wisps, dry leaves and grave mist at dead trees. */
		boolean deadTrees;
		boolean smoke;
		boolean mist;
		/** Spores from fungus; the overlay sets it only underground with Cave life on. */
		boolean spores;
		/** Dust in torch light; the overlay sets it only underground with Cave life on. */
		boolean torchDust;
		/** How wet the ground is, 0 to 1, from Weather; trees drip as wet as it is. */
		double wet;
	}

	/**
	 * WHAT: What an object with this name gives off.
	 * FUNCTION: Lower-cases the name, then checks in order:
	 * 1. "dead tree" or "dying tree" is a DEAD_TREE;
	 * 2. names with "dead", "dying", "stump", "patch", "fallen", "burnt", "unlit", "altar" or "wood" are NONE;
	 * 3. "fountain" or "waterfall" is a FOUNTAIN, unless it's broken, dry or only the rocks beside one;
	 * 4. "fire", "torch" or "brazier" is a FIRE;
	 * 5. "fungus", "fungi", "mushroom" or "toadstool" is FUNGUS;
	 * 6. "tree", anything ending in " tree", or a bare oak, willow, maple, yew, teak or mahogany is a TREE.
	 * WHY: Names are how the game tells a tree from a rock, and they cover every area at once.
	 * PRE: None; null is NONE.
	 * POST: Nothing changes.
	 * RETURN: the source
	 * THROWS: Nothing.
	 */
	static Source sourceOf(String name)
	{
		if (name == null)
		{
			return Source.NONE;
		}
		String lower = name.toLowerCase(Locale.ROOT).trim();
		if (DEAD_TREE_NAMES.contains(lower))
		{
			return Source.DEAD_TREE;
		}
		for (String skip : SKIP_WORDS)
		{
			if (lower.contains(skip))
			{
				return Source.NONE;
			}
		}
		if (lower.contains("fountain") || lower.contains(FALLS_WORD))
		{
			return NO_WATER_WORDS.stream().anyMatch(lower::contains) ? Source.NONE : Source.FOUNTAIN;
		}
		if (lower.contains("fire") || lower.contains("torch") || lower.contains("brazier"))
		{
			return Source.FIRE;
		}
		for (String word : FUNGUS_WORDS)
		{
			if (lower.contains(word))
			{
				return Source.FUNGUS;
			}
		}
		if (lower.equals("tree") || lower.endsWith(" tree") || BARE_TREES.contains(lower))
		{
			return Source.TREE;
		}
		return Source.NONE;
	}

	/**
	 * WHAT: The two leaf colours for a tree's name.
	 * FUNCTION: Willows are pale green, maples orange and gold, yews dark green, magic trees pale blue, and every
	 * other tree a mix of green and yellow.
	 * WHY: Each tree should drop its own kind of leaf.
	 * PRE: None; null gets the everyday colours.
	 * POST: Nothing changes.
	 * RETURN: two colours as 0xRRGGBB
	 * THROWS: Nothing.
	 */
	static int[] leafColours(String name)
	{
		String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
		if (lower.contains("willow"))
		{
			return new int[]
			{
				WILLOW_LEAF, WILLOW_DARK
			};
		}
		if (lower.contains("maple"))
		{
			return new int[]
			{
				MAPLE_LEAF, MAPLE_GOLD
			};
		}
		if (lower.contains("yew"))
		{
			return new int[]
			{
				YEW_LEAF, YEW_LIGHT
			};
		}
		if (lower.contains("magic"))
		{
			return new int[]
			{
				MAGIC_LEAF, MAGIC_PALE
			};
		}
		return new int[]
		{
			GREEN_LEAF, YELLOW_LEAF
		};
	}

	/**
	 * WHAT: Forgets the survey and timers.
	 * FUNCTION: Empties the spot lists and zeroes the timers, and forgets the fountains; what else was read from names
	 * and models stays.
	 * WHY: After a new area loads, the old spots are wrong.
	 * PRE: Client thread.
	 * POST: Nothing spawns until the next refresh().
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void clear()
	{
		set(new ArrayList<>());
		leafDue = 0;
		treeDripDue = 0;
		smokeDue = 0;
		sparkDue = 0;
		mistDue = 0;
		dropletDue = 0;
		sporeDue = 0;
		torchDustDue = 0;
		ghostlightDue = 0;
		dryLeafDue = 0;
		graveMistDue = 0;
		waters.clear();
		bloody.clear();
	}

	/**
	 * WHAT: Sets the survey directly.
	 * FUNCTION: Sorts the spots into one list per source, keeping at most MAX_SPOTS times area() of each.
	 * WHY: refresh() uses it, and tests can give spots without a client.
	 * PRE: None.
	 * POST: The survey is replaced.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if spots is null.
	 */
	void set(List<Spot> spots)
	{
		trees.clear();
		deadTrees.clear();
		fires.clear();
		fountains.clear();
		fungi.clear();
		for (Spot spot : Checks.notNull(spots, "spots"))
		{
			List<Spot> list = listFor(spot.source);
			if (list != null && list.size() < MAX_SPOTS * area())
			{
				list.add(spot);
			}
		}
	}

	/**
	 * WHAT: Sets how far the scenery reaches.
	 * FUNCTION: Stores the scale; radius() and the rate caps in spawn() follow it.
	 * WHY: The Particle range setting, read once a tick by the plugin, as for Ambience.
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
	 * WHAT: Says whether the HD look is on.
	 * FUNCTION: Stores it for the next refresh().
	 * WHY: The original look must stay as it was, so only the HD look finds more trees and works out their details.
	 * PRE: Client thread.
	 * POST: The next refresh() follows it.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void setHdLook(boolean on)
	{
		hdLook = on;
	}

	/**
	 * WHAT: Whether the last survey was made for the HD look.
	 * FUNCTION: Every spot of such a survey has a detail, so it only looks at the first of each list.
	 * WHY: For a moment after the HD look is turned on, the survey may still be an old one.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when no spot lacks a detail
	 * THROWS: Nothing.
	 */
	boolean isDetailed()
	{
		return hasDetail(trees) && hasDetail(deadTrees) && hasDetail(fires) && hasDetail(fountains) && hasDetail(fungi);
	}

	/**
	 * WHAT: Whether one list of spots has details.
	 * FUNCTION: Looks at the first.
	 * WHY: Helps isDetailed().
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when it has, or when it's empty
	 * THROWS: Nothing.
	 */
	private static boolean hasDetail(List<Spot> spots)
	{
		return spots.isEmpty() || spots.get(0).detail != null;
	}

	/**
	 * WHAT: The living trees near you.
	 * FUNCTION: A read-only view of the list.
	 * WHY: The HD look drops their leaves.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the spots
	 * THROWS: Nothing.
	 */
	List<Spot> getTrees()
	{
		return Collections.unmodifiableList(trees);
	}

	/**
	 * WHAT: The dead trees near you.
	 * FUNCTION: A read-only view of the list.
	 * WHY: The HD look haunts them.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the spots
	 * THROWS: Nothing.
	 */
	List<Spot> getDeadTrees()
	{
		return Collections.unmodifiableList(deadTrees);
	}

	/**
	 * WHAT: The fires and torches near you.
	 * FUNCTION: A read-only view of the list.
	 * WHY: The HD look lights them.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the spots
	 * THROWS: Nothing.
	 */
	List<Spot> getFires()
	{
		return Collections.unmodifiableList(fires);
	}

	/**
	 * WHAT: The fountains and waterfalls near you.
	 * FUNCTION: A read-only view of the list.
	 * WHY: The HD look makes them flow.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the spots
	 * THROWS: Nothing.
	 */
	List<Spot> getFountains()
	{
		return Collections.unmodifiableList(fountains);
	}

	/**
	 * WHAT: The fungus near you.
	 * FUNCTION: A read-only view of the list.
	 * WHY: The HD look makes it glow.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the spots
	 * THROWS: Nothing.
	 */
	List<Spot> getFungi()
	{
		return Collections.unmodifiableList(fungi);
	}

	/**
	 * WHAT: How far the survey reaches now, in tiles each way.
	 * FUNCTION: SCENERY_RADIUS times the range, rounded.
	 * WHY: A wider range finds trees, dead trees, fires, fountains and fungus further away.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the radius, at least 1
	 * THROWS: Nothing.
	 */
	int radius()
	{
		return Math.max(1, (int) Math.round(SCENERY_RADIUS * range));
	}

	/**
	 * WHAT: How many times bigger the survey area is than normal.
	 * FUNCTION: The range squared, as in Ambience.area().
	 * WHY: Rate caps, spot counts and the per-frame cap grow with it, so a wider range is about as lively.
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
	 * WHAT: The most particles one source adds in a single frame now.
	 * FUNCTION: Ambience.MAX_PER_FRAME times area(), rounded up.
	 * WHY: A wider range spawns more each second, so it may spawn more each frame too.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the count, at least 1
	 * THROWS: Nothing.
	 */
	int perFrame()
	{
		return Math.max(1, (int) Math.ceil(Ambience.MAX_PER_FRAME * area()));
	}

	/**
	 * WHAT: Surveys the objects around a scene tile.
	 * FUNCTION: For every tile within radius() on the view's plane, looks at its game objects (once each, from
	 * their south-west tile), its wall object and its decoration. Each one that sourceOf() names is kept as a Spot
	 * at its centre, with its model's height as the top (or the source's default), clamped to MIN_TOP..MAX_TOP.
	 * WHY: Once a tick is plenty; scenery barely changes.
	 * PRE: Client thread; view isn't null.
	 * POST: The survey is replaced.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void refresh(WorldView view, int sceneX, int sceneY)
	{
		Scene scene = view.getScene();
		Tile[][][] tiles = scene.getTiles();
		int plane = view.getPlane();
		List<Spot> spots = new ArrayList<>();
		if (plane < 0 || plane >= tiles.length)
		{
			set(spots);
			return;
		}
		Tile[][] level = tiles[plane];
		int reach = radius();
		int lowX = Math.max(0, sceneX - reach);
		int highX = Math.min(level.length - 1, sceneX + reach);
		for (int x = lowX; x <= highX; x++)
		{
			int lowY = Math.max(0, sceneY - reach);
			int highY = Math.min(level[x].length - 1, sceneY + reach);
			for (int y = lowY; y <= highY; y++)
			{
				Tile tile = level[x][y];
				if (tile != null)
				{
					look(tile, spots);
				}
			}
		}
		set(spots);
	}

	/**
	 * WHAT: Adds a Spot for each living object on one tile.
	 * FUNCTION: Checks each game object (skipping big ones except on their south-west tile, so each counts once),
	 * then the wall object and the decoration, through add().
	 * WHY: Keeps refresh() short.
	 * PRE: Client thread; tile isn't null.
	 * POST: spots may grow.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void look(Tile tile, List<Spot> spots)
	{
		GameObject[] objects = tile.getGameObjects();
		if (objects != null)
		{
			for (GameObject object : objects)
			{
				if (object != null && tile.getSceneLocation().equals(object.getSceneMinLocation()))
				{
					add(object.getId(), object.getLocalLocation(), object.getRenderable(), object.getModelOrientation(),
						spots);
				}
			}
		}
		WallObject wall = tile.getWallObject();
		if (wall != null)
		{
			add(wall.getId(), wall.getLocalLocation(), wall.getRenderable1(), 0, spots);
		}
		DecorativeObject decoration = tile.getDecorativeObject();
		if (decoration != null)
		{
			add(decoration.getId(), decoration.getLocalLocation(), decoration.getRenderable(), 0, spots);
		}
	}

	/**
	 * WHAT: Adds one object as a Spot, if it gives off anything.
	 * FUNCTION: Asks sourceFor() what the object showing() now gives off. If it's not NONE, builds a Spot at
	 * the object's centre, with its top from topOf(). A tree gets its leaf colours, a dead tree DRY_LEAF and ASH_LEAF
	 * for its leaves, and a fountain its water and the colours of it; a fountain with none to read gives off
	 * nothing. In the HD look, living pines and palms not named "tree" count too, and all get a Detail.
	 * WHY: One place that turns an object into a spot.
	 * PRE: Client thread; turn is the object's model orientation, 0 to 2047.
	 * POST: spots may grow; the source, shape, measured and fountain caches may fill in.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void add(int id, LocalPoint at, Renderable model, int turn, List<Spot> spots)
	{
		ObjectComposition showing = at == null ? null : showing(id);
		String name = showing == null ? null : showing.getName();
		if (name == null)
		{
			return;
		}
		int kind = showing.getId();
		Source source = sourceFor(name, kind, model);
		if (source == Source.NONE && hdLook && isPineOrPalm(name))
		{
			source = leafyOf(name, shapeFor(kind, model), topOf(Source.TREE, model));
		}
		if (source == Source.NONE)
		{
			return;
		}
		int colourA = 0;
		int colourB = 0;
		Water water = null;
		if (source == Source.TREE)
		{
			int[] colours = leafColours(name);
			colourA = colours[0];
			colourB = colours[1];
		}
		else if (source == Source.DEAD_TREE)
		{
			colourA = DRY_LEAF;
			colourB = ASH_LEAF;
		}
		else if (source == Source.FOUNTAIN)
		{
			if (!name.toLowerCase(Locale.ROOT).contains(FALLS_WORD))
			{
				water = waterOf(id, at, meshOf(model), turn);
				if (water == null)
				{
					return;
				}
			}
			boolean blood = isBlood(id, model);
			colourA = blood ? BLOOD_MIST_COLOUR : FOUNTAIN_MIST_COLOUR;
			colourB = blood ? BLOOD_DROP_COLOUR : Effects.SPLASH_COLOUR;
		}
		double top = topOf(source, model);
		Detail detail = hdLook ? detailFor(kind, source, name, model, top) : null;
		Spot spot = new Spot(source, at.getX(), at.getY(), top, colourA, colourB, detail);
		spot.water = water;
		spots.add(spot);
	}

	/**
	 * WHAT: A fountain's water.
	 * FUNCTION: Reads it as the model shows it now, and returns the reading with the most water so far. Each place and
	 * number of faces has its own, as one id can be turned another way or change its model.
	 * WHY: Some of the water fades out for a moment now and then. A reading from such a moment, if it was kept, moved
	 * the spray until the next loading screen.
	 * PRE: Client thread; at isn't null; mesh may be null; turn is the object's model orientation.
	 * POST: The reading is remembered until clear().
	 * RETURN: the water, or null when the model isn't loaded yet or has never had any
	 * THROWS: Nothing.
	 */
	private Water waterOf(int id, LocalPoint at, Model mesh, int turn)
	{
		if (!hasColours(mesh))
		{
			return null;
		}
		List<Integer> key = List.of(id, at.getX(), at.getY(), mesh.getFaceCount());
		Water now = Water.of(mesh, turn);
		Water most = waters.get(key);
		if (now != null && (most == null || now.area > most.area))
		{
			waters.put(key, now);
			return now;
		}
		return most;
	}

	/** The model something shows now, or null. A still object is its own model, and gives null when asked for one. */
	static Model meshOf(Renderable renderable)
	{
		return renderable == null || renderable instanceof Model ? (Model) renderable : renderable.getModel();
	}

	/** Whether a model is there with colours to read. */
	static boolean hasColours(Model mesh)
	{
		return mesh != null && (mesh.getUnlitFaceColors() != null || mesh.getFaceColors1() != null);
	}

	/**
	 * WHAT: Whether a fountain or waterfall runs with blood.
	 * FUNCTION: Reads its model once through runsRed() and remembers the answer. A model that isn't loaded yet
	 * counts as water and is looked at again next time.
	 * WHY: The fountains of the vampyres and other dark places shouldn't throw white water.
	 * PRE: Client thread; model may be null.
	 * POST: The blood cache may fill in.
	 * RETURN: true when it does
	 * THROWS: Nothing.
	 */
	boolean isBlood(int id, Renderable model)
	{
		Boolean known = bloody.get(id);
		if (known != null)
		{
			return known;
		}
		Model mesh = meshOf(model);
		if (!hasColours(mesh))
		{
			return false;
		}
		boolean red = runsRed(mesh);
		bloody.put(id, red);
		return red;
	}

	/**
	 * WHAT: Whether the water in a model is red.
	 * FUNCTION: Counts the strongly red faces, and the ones that are water blue or have a water texture. It's blood
	 * with at least BLOOD_SHARE of the faces red, and more than RED_FOR_BLUE of them for each blue one. The unlit
	 * colours are read when the game keeps them, otherwise the lit ones, whose hue and strength are the same.
	 * WHY: Blood fountains share their names with every other fountain. Counting the blue faces too keeps a waterfall
	 * with red flowers beside it a waterfall.
	 * PRE: mesh isn't null.
	 * POST: Nothing changes.
	 * RETURN: true when it is
	 * THROWS: Nothing.
	 */
	static boolean runsRed(Model mesh)
	{
		short[] unlit = mesh.getUnlitFaceColors();
		int[] lit = mesh.getFaceColors1();
		short[] textures = mesh.getFaceTextures();
		int colours = unlit != null ? unlit.length : lit == null ? 0 : lit.length;
		int count = Math.min(mesh.getFaceCount(), colours);
		int red = 0;
		int blue = 0;
		for (int face = 0; face < count; face++)
		{
			if (textures != null && face < textures.length && textures[face] != NO_TEXTURE)
			{
				blue += textures[face] == FOUNTAIN_TEXTURE || Surface.isWaterTexture(textures[face]) ? 1 : 0;
				continue;
			}
			int hsl = unlit != null ? unlit[face] : lit[face];
			int hue = (hsl >> HUE_SHIFT) & HUE_MASK;
			int saturation = (hsl >> SATURATION_SHIFT) & SATURATION_MASK;
			if (hue == 0 && saturation >= BLOOD_SATURATION)
			{
				red++;
			}
			else if (hue >= WATER_HUE_LOW && hue <= WATER_HUE_HIGH && saturation >= WATER_SATURATION)
			{
				blue++;
			}
		}
		return red > 0 && red >= count * BLOOD_SHARE && red > blue * RED_FOR_BLUE;
	}

	/**
	 * WHAT: Whether a face is water.
	 * FUNCTION: A face the game draws is, with a water texture, or a water blue when it has no texture. In a fountain
	 * of blood, blood red counts instead of the blue.
	 * WHY: Water.of() finds a fountain's water with it.
	 * PRE: mesh has face colours, and face is one of its faces; least is how strong the blue must be, 0 to 7.
	 * POST: Nothing changes.
	 * RETURN: true when it is
	 * THROWS: Nothing.
	 */
	static boolean isWater(Model mesh, int face, boolean blood, int least)
	{
		int[] shown = mesh.getFaceColors3();
		byte[] clear = mesh.getFaceTransparencies();
		if (shown != null && shown[face] == HIDDEN_FACE_COLOUR
			|| clear != null && (clear[face] & BYTE_MASK) == INVISIBLE_FACE)
		{
			return false;
		}
		short[] textures = mesh.getFaceTextures();
		if (textures != null && textures[face] != NO_TEXTURE)
		{
			return textures[face] == FOUNTAIN_TEXTURE || Surface.isWaterTexture(textures[face]);
		}
		short[] unlit = mesh.getUnlitFaceColors();
		int hsl = unlit != null ? unlit[face] : mesh.getFaceColors1()[face];
		int hue = (hsl >> HUE_SHIFT) & HUE_MASK;
		int saturation = (hsl >> SATURATION_SHIFT) & SATURATION_MASK;
		return blood ? hue == 0 && saturation >= BLOOD_SATURATION
			: hue >= WATER_HUE_LOW && hue <= WATER_HUE_HIGH && saturation >= least;
	}

	/**
	 * WHAT: The detail of one object, measured once.
	 * FUNCTION: Returns what's cached for the id while its name and height are still the same; otherwise asks
	 * Detail.of() (and TreeKinds) and caches it. A model not loaded yet isn't cached, so the next survey tries again.
	 * WHY: Measuring walks every corner of a model, and a forest is surveyed every tick. Some objects change what
	 * they show under one id, such as a tree in a farming patch, so the name and height are checked too.
	 * PRE: Client thread; source and name aren't null; model may be null; top is above 0.
	 * POST: The measured cache may fill in.
	 * RETURN: the detail
	 * THROWS: Nothing.
	 */
	Detail detailFor(int id, Source source, String name, Renderable model, double top)
	{
		Measured known = measured.get(id);
		if (known != null && known.name.equals(name) && known.top == top)
		{
			return known.detail;
		}
		Model mesh = meshOf(model);
		Detail named = Detail.of(source, name, mesh, top);
		Detail detail = source == Source.TREE ? named.dropping(TreeKinds.lookOf(id, named.look)) : named;
		if (mesh != null)
		{
			measured.put(id, new Measured(name, top, detail));
		}
		return detail;
	}

	/**
	 * WHAT: Whether a name is a pine or palm that doesn't call itself a tree.
	 * FUNCTION: "Pine", or anything ending in "palm" that isn't in a pot, with none of SKIP_WORDS.
	 * WHY: Whole groves are named just "Pine" or "Palm", and the original look never saw them.
	 * PRE: name isn't null.
	 * POST: Nothing changes.
	 * RETURN: true when it is
	 * THROWS: Nothing.
	 */
	static boolean isPineOrPalm(String name)
	{
		String lower = name.toLowerCase(Locale.ROOT).trim();
		for (String skip : SKIP_WORDS)
		{
			if (lower.contains(skip))
			{
				return false;
			}
		}
		return lower.equals(PINE_NAME) || lower.endsWith(PALM_NAME) && !lower.contains(POTTED_WORD);
	}

	/**
	 * WHAT: What one object gives off, by its name and, for trees, its shape.
	 * FUNCTION: Looks up what the name gives off (sorting it once per name). A living tree is then checked against
	 * TreeKinds and, through shapeFor() and leafyOf(), its model, and a dead tree under snow gives off
	 * nothing. A fireplace gives off nothing while it isn't lit.
	 * WHY: The game gives living and bare trees the same names, and lit and cold fireplaces too, so the name alone
	 * can't tell. Every kind of tree is checked, as leaves fell from bare oaks and willows too (World #6).
	 * PRE: Client thread; name isn't null; model may be null.
	 * POST: The source and shape caches may fill in.
	 * RETURN: the source, or NONE
	 * THROWS: Nothing.
	 */
	Source sourceFor(String name, int id, Renderable model)
	{
		Source source = sources.computeIfAbsent(name, Scenery::sourceOf);
		String plain = name.trim();
		if (source == Source.FOUNTAIN && DRY_FOUNTAINS.contains(id))
		{
			return Source.NONE;
		}
		if (source == Source.FIRE && plain.toLowerCase(Locale.ROOT).contains(HEARTH_WORD))
		{
			return isBurning(model) ? Source.FIRE : Source.NONE;
		}
		if (source == Source.TREE)
		{
			return TreeKinds.isBare(id) ? Source.NONE : leafyOf(plain, shapeFor(id, model), topOf(source, model));
		}
		return source == Source.DEAD_TREE && shapeFor(id, model) == Source.NONE ? Source.NONE : source;
	}

	/**
	 * WHAT: Whether a fireplace is lit.
	 * FUNCTION: True when the game is playing an animation on it.
	 * WHY: Lit and cold fireplaces are both named "Fireplace", but only flames move. The cold ones smoked too.
	 * PRE: Client thread; model may be null, which counts as cold.
	 * POST: Nothing changes.
	 * RETURN: true when it's lit
	 * THROWS: Nothing.
	 */
	static boolean isBurning(Renderable model)
	{
		return model instanceof DynamicObject && ((DynamicObject) model).getAnimation() != null;
	}

	/**
	 * WHAT: What a tree with a living tree's name gives off.
	 * FUNCTION: A TREE when its model has leaves, or a name in COLOURED_TREES and could be read, and it stands at
	 * least STANDING_TREE tall. Otherwise NONE.
	 * WHY: Bare trunks and broken stumps are named "Tree" and "Pine tree" too, and leaves fell from them. They're not
	 * all haunted, so they give off nothing, not even wisps.
	 * PRE: name isn't null; shape is from shapeFor(), so null when it couldn't be read; top is in local units.
	 * POST: Nothing changes.
	 * RETURN: TREE or NONE
	 * THROWS: Nothing.
	 */
	static Source leafyOf(String name, Source shape, double top)
	{
		String lower = name.toLowerCase(Locale.ROOT);
		boolean leafy = shape == Source.TREE || shape != null && COLOURED_TREES.stream().anyMatch(lower::contains);
		return leafy && top >= STANDING_TREE ? Source.TREE : Source.NONE;
	}

	/**
	 * WHAT: What a tree object really is, read from its model once.
	 * FUNCTION: Returns the cached answer for the id; otherwise reads the model through shapeOf() and caches it. A
	 * model not loaded yet, or with no face colours to read, gives null and isn't cached, so it's read again next time.
	 * WHY: Reading every face of every tree each tick would be wasteful. Its number of faces tells when it's another.
	 * PRE: Client thread; model may be null.
	 * POST: The shape cache may fill in.
	 * RETURN: TREE, DEAD_TREE or NONE, or null when there's nothing to read
	 * THROWS: Nothing.
	 */
	Source shapeFor(int id, Renderable model)
	{
		Model mesh = meshOf(model);
		if (!hasColours(mesh))
		{
			return null;
		}
		return shapes.computeIfAbsent((long) id << Integer.SIZE | mesh.getFaceCount(), key -> shapeOf(mesh));
	}

	/**
	 * WHAT: Whether a tree's model has leaves.
	 * FUNCTION: Looks at every face the game draws (skipping hidden and fully see-through ones). A face is a leaf
	 * when it has a texture (the game's leaf canopies are textured) or its colour has at least LEAF_SATURATION and a
	 * hue of LEAF_HUE or more. A grey face at SNOW_LIGHTNESS or lighter is snow. With at least LEAFY_SHARE of the
	 * faces leaves, it's a TREE; else with SNOW_SHARE snowy, it's NONE; else it's a DEAD_TREE. The game keeps the
	 * unlit colours only while a GPU plugin asks for them; otherwise the lit colours are read instead, which keep
	 * their hue and saturation, but lighting changes their lightness, so snow isn't looked for then.
	 * Only faces above Detail.LEAVES_FROM of its height count for the leaves.
	 * WHY: The game names many bare trees, such as the Wilderness's, just "Tree". Their models are all brown or
	 * grey bark with no leaf texture, while every living "Tree" has a textured or green canopy (checked against
	 * the game's own models). A snowy bare tree shouldn't drop leaves or wisps. Falling back to the lit colours
	 * means the CPU renderer finds bare trees too. Ferns at a bare tree's foot aren't its leaves.
	 * PRE: None; mesh may be null.
	 * POST: Nothing changes.
	 * RETURN: TREE, DEAD_TREE or NONE; TREE when there's no model, no colours or nothing it draws
	 * THROWS: Nothing.
	 */
	static Source shapeOf(Model mesh)
	{
		short[] unlit = mesh == null ? null : mesh.getUnlitFaceColors();
		int[] lit = mesh == null || unlit != null ? null : mesh.getFaceColors1();
		if (unlit == null && lit == null)
		{
			return Source.TREE;
		}
		int[] shown = mesh.getFaceColors3();
		byte[] clear = mesh.getFaceTransparencies();
		short[] textures = mesh.getFaceTextures();
		int count = Math.min(mesh.getFaceCount(), unlit != null ? unlit.length : lit.length);
		double branches = meshHeight(mesh) * Detail.LEAVES_FROM;
		int high = 0;
		int drawn = 0;
		int leafy = 0;
		int snowy = 0;
		for (int face = 0; face < count; face++)
		{
			boolean hidden = shown != null && face < shown.length && shown[face] == HIDDEN_FACE_COLOUR;
			boolean invisible = clear != null && face < clear.length && (clear[face] & BYTE_MASK) == INVISIBLE_FACE;
			if (hidden || invisible)
			{
				continue;
			}
			drawn++;
			boolean up = topOfFace(mesh, face) >= branches;
			high += up ? 1 : 0;
			if (textures != null && face < textures.length && textures[face] != NO_TEXTURE)
			{
				leafy += up ? 1 : 0;
				continue;
			}
			int hsl = unlit != null ? unlit[face] : lit[face];
			int hue = (hsl >> HUE_SHIFT) & HUE_MASK;
			int saturation = (hsl >> SATURATION_SHIFT) & SATURATION_MASK;
			if (saturation >= LEAF_SATURATION && hue >= LEAF_HUE)
			{
				leafy += up ? 1 : 0;
			}
			else if (unlit != null && saturation < LEAF_SATURATION && (hsl & LIGHTNESS_MASK) >= SNOW_LIGHTNESS)
			{
				snowy++;
			}
		}
		if (drawn == 0 || leafy >= high * LEAFY_SHARE && leafy > 0)
		{
			return Source.TREE;
		}
		return snowy >= drawn * SNOW_SHARE ? Source.NONE : Source.DEAD_TREE;
	}

	/** How high the highest corner of a face is, or 0 when the model has no corners to read. */
	static double topOfFace(Model mesh, int face)
	{
		float[] ys = mesh.getVerticesY();
		int[] first = mesh.getFaceIndices1();
		int[] second = mesh.getFaceIndices2();
		int[] third = mesh.getFaceIndices3();
		return ys == null || first == null || second == null || third == null ? 0
			: -Math.min(ys[first[face]], Math.min(ys[second[face]], ys[third[face]]));
	}

	/**
	 * WHAT: Whether a model has snow on it.
	 * FUNCTION: Counts its untextured faces that are grey and at least SNOW_LIGHTNESS light, and asks for SNOW_SHARE
	 * of all its faces. It needs the unlit colours, as shapeOf() explains; without them it says no.
	 * WHY: The HD look drops snowy needles from snowy pines, and the game gives those the same names.
	 * PRE: None; mesh may be null.
	 * POST: Nothing changes.
	 * RETURN: true when there's snow
	 * THROWS: Nothing.
	 */
	static boolean snowOn(Model mesh)
	{
		short[] unlit = mesh == null ? null : mesh.getUnlitFaceColors();
		if (unlit == null)
		{
			return false;
		}
		short[] textures = mesh.getFaceTextures();
		int count = Math.min(mesh.getFaceCount(), unlit.length);
		int snowy = 0;
		for (int face = 0; face < count; face++)
		{
			boolean textured = textures != null && face < textures.length && textures[face] != NO_TEXTURE;
			int saturation = (unlit[face] >> SATURATION_SHIFT) & SATURATION_MASK;
			if (!textured && saturation < LEAF_SATURATION && (unlit[face] & LIGHTNESS_MASK) >= SNOW_LIGHTNESS)
			{
				snowy++;
			}
		}
		return snowy > 0 && snowy >= count * SNOW_SHARE;
	}

	/**
	 * WHAT: What an object is right now, following a changing object to what it shows.
	 * FUNCTION: Reads the object's definition; if it has impostors (it changes with quest or farming progress),
	 * gives the one showing now.
	 * WHY: A grown tree in a farming patch is an impostor of the patch, with its own name and id.
	 * PRE: Client thread.
	 * POST: Nothing changes.
	 * RETURN: the definition, or null if there's none or no impostor is showing
	 * THROWS: Nothing.
	 */
	private ObjectComposition showing(int id)
	{
		ObjectComposition definition = client.getObjectDefinition(id);
		return definition == null || definition.getImpostorIds() == null ? definition : definition.getImpostor();
	}

	/**
	 * WHAT: How tall an object is.
	 * FUNCTION: Measures the shape the object would draw, through meshHeight(). When that gives nothing it uses the
	 * height the object reports, unless that's UNMEASURED_HEIGHT, and then the source's default. The result is
	 * clamped to MIN_TOP..MAX_TOP.
	 * WHY: Leaves should fall from the canopy and smoke rise from the flame, whatever size the object is. The height an
	 * object reports is only a guess: UNMEASURED_HEIGHT until the game measures it, and another object's when it moves,
	 * as those share one scratch model.
	 * PRE: Client thread when model isn't null; model may be null.
	 * POST: Nothing changes.
	 * RETURN: the top, in local units
	 * THROWS: Nothing.
	 */
	static double topOf(Source source, Renderable model)
	{
		int height = meshHeight(meshOf(model));
		if (height <= 0 && model != null && model.getModelHeight() != UNMEASURED_HEIGHT)
		{
			height = model.getModelHeight();
		}
		if (height <= 0)
		{
			height = defaultTop(source);
		}
		return Math.max(MIN_TOP, Math.min(MAX_TOP, height));
	}

	/**
	 * WHAT: How far a model's shape reaches above its base.
	 * FUNCTION: Finds the lowest vertex height; the game counts heights downwards, so the top is its negative.
	 * WHY: Animated objects can report no height, but their shape is there to measure.
	 * PRE: None; mesh may be null.
	 * POST: Nothing changes.
	 * RETURN: the height in local units, or 0 when there's no shape
	 * THROWS: Nothing.
	 */
	static int meshHeight(Model mesh)
	{
		float[] heights = mesh == null ? null : mesh.getVerticesY();
		if (heights == null)
		{
			return 0;
		}
		float top = 0;
		int count = Math.min(mesh.getVerticesCount(), heights.length);
		for (int i = 0; i < count; i++)
		{
			top = Math.min(top, heights[i]);
		}
		return Math.round(-top);
	}

	/**
	 * WHAT: How tall a source is when its model gives no height.
	 * FUNCTION: A switch over the source.
	 * WHY: Keeps topOf() free of nested ternaries.
	 * PRE: source isn't null.
	 * POST: Nothing changes.
	 * RETURN: TREE_TOP (for trees and dead trees), FIRE_TOP, FOUNTAIN_TOP or FUNGUS_TOP, and MIN_TOP for NONE
	 * THROWS: Nothing.
	 */
	private static int defaultTop(Source source)
	{
		switch (source)
		{
			case TREE:
			case DEAD_TREE:
				return TREE_TOP;
			case FIRE:
				return FIRE_TOP;
			case FOUNTAIN:
				return FOUNTAIN_TOP;
			case FUNGUS:
				return FUNGUS_TOP;
			default:
				return MIN_TOP;
		}
	}

	/**
	 * WHAT: The list a source's spots go in.
	 * FUNCTION: A switch over the source.
	 * WHY: Shared by set() and the spot counts.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the list, or null for NONE
	 * THROWS: Nothing.
	 */
	private List<Spot> listFor(Source source)
	{
		switch (source)
		{
			case TREE:
				return trees;
			case DEAD_TREE:
				return deadTrees;
			case FIRE:
				return fires;
			case FOUNTAIN:
				return fountains;
			case FUNGUS:
				return fungi;
			default:
				return null;
		}
	}

	/**
	 * WHAT: How many spots of a source the last survey found.
	 * FUNCTION: The size of that source's list.
	 * WHY: For tests.
	 * PRE: source isn't null.
	 * POST: Nothing changes.
	 * RETURN: the count, 0 for NONE
	 * THROWS: NullPointerException if source is null.
	 */
	int count(Source source)
	{
		List<Spot> list = listFor(Checks.notNull(source, "source"));
		return list == null ? 0 : list.size();
	}

	/**
	 * WHAT: Adds this frame's scenery particles.
	 * FUNCTION: For each source that's on and has spots, adds its per-spot rate (capped) * amount * step to its timer
	 * and makes a particle for each whole one, up to perFrame(), from a random spot:
	 * - leaves: start in the canopy and fall slowly, swaying and tumbling;
	 * - dead trees (see haunt()): wisps wander round the trunk, a few dry leaves fall and grave mist hugs the ground;
	 * - rain drips: while the ground is wet, drips fall from living trees' canopies, as many as it's wet;
	 * - smoke: soft grey puffs rise from the flame and spread, with sparks shooting up between them;
	 * - mist: pale puffs hang around the fountain while droplets spatter down;
	 * - spores: glowing green specks rise from fungus (only when the spores switch is on);
	 * - torch dust: warm specks hang around torches and fires (only when the torch dust switch is on).
	 * Nothing spawns once the ambient share of the particle limit is full, so footsteps always have room.
	 * WHY: Called every frame, so the scenery moves smoothly at any frame rate.
	 * PRE: Client thread. dt is the frame time in seconds; amount is the Particle density.
	 * POST: Particles may be added.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if particles or on is null.
	 */
	void spawn(Particles particles, Switches on, double dt, double amount)
	{
		Checks.notNull(particles, "particles");
		Checks.notNull(on, "on");
		double step = dt > 0 ? Math.min(dt, Particles.MAX_STEP) : 0;
		leafDue = due(leafDue, on.leaves, trees, LEAVES_PER_TREE, LEAF_MAX_RATE, amount * step);
		treeDripDue = due(treeDripDue, on.wet > 0, trees, DRIPS_PER_TREE, TREE_DRIP_MAX_RATE,
			amount * step * on.wet);
		smokeDue = due(smokeDue, on.smoke, fires, SMOKE_PER_FIRE, SMOKE_MAX_RATE, amount * step);
		sparkDue = due(sparkDue, on.smoke, fires, SPARKS_PER_FIRE, SPARK_MAX_RATE, amount * step);
		mistDue = due(mistDue, on.mist, fountains, MIST_PER_FOUNTAIN, MIST_MAX_RATE, amount * step);
		dropletDue = due(dropletDue, on.mist, fountains, DROPLETS_PER_FOUNTAIN, DROPLET_MAX_RATE, amount * step);
		sporeDue = due(sporeDue, on.spores, fungi, SPORES_PER_FUNGUS, SPORE_MAX_RATE, amount * step);
		torchDustDue = due(torchDustDue, on.torchDust, fires, DUST_PER_TORCH, TORCH_DUST_MAX_RATE, amount * step);
		ghostlightDue = due(ghostlightDue, on.deadTrees, deadTrees, GHOSTLIGHTS_PER_TREE, GHOSTLIGHT_MAX_RATE,
			amount * step);
		dryLeafDue = due(dryLeafDue, on.deadTrees, deadTrees, DRY_LEAVES_PER_TREE, DRY_LEAF_MAX_RATE, amount * step);
		graveMistDue = due(graveMistDue, on.deadTrees, deadTrees, GRAVE_MIST_PER_TREE, GRAVE_MIST_MAX_RATE,
			amount * step);
		if (!Ambience.hasAmbientRoom(particles))
		{
			return;
		}
		int most = perFrame();
		for (int i = 0; leafDue >= 1 && i < most; i++, leafDue--)
		{
			leaf(particles, pick(particles, trees));
		}
		haunt(particles, most);
		for (int i = 0; treeDripDue >= 1 && i < most; i++, treeDripDue--)
		{
			Spot tree = pick(particles, trees);
			double z = tree.top * TREE_DRIP_HEIGHT;
			particles.drift(Particles.Kind.DRIP, tree.x + near(particles, CANOPY_REACH),
				tree.y + near(particles, CANOPY_REACH), z, 0, 0, -Caves.DRIP_FALL_SPEED,
				z / Caves.DRIP_FALL_SPEED + Caves.DRIP_RING_SECONDS, Caves.DRIP_SIZE, Weather.RAIN_COLOUR);
		}
		for (int i = 0; smokeDue >= 1 && i < most; i++, smokeDue--)
		{
			Spot fire = pick(particles, fires);
			particles.drift(Particles.Kind.SMOKE, fire.x + near(particles, FLAME_REACH),
				fire.y + near(particles, FLAME_REACH), fire.top, near(particles, SMOKE_DRIFT),
				near(particles, SMOKE_DRIFT), particles.between(SMOKE_RISE_LOW, SMOKE_RISE_HIGH),
				particles.between(SMOKE_SHORT, SMOKE_LONG), SMOKE_SIZE, SMOKE_COLOUR);
		}
		for (int i = 0; sparkDue >= 1 && i < most; i++, sparkDue--)
		{
			Spot fire = pick(particles, fires);
			particles.drift(Particles.Kind.EMBER, fire.x + near(particles, FLAME_REACH),
				fire.y + near(particles, FLAME_REACH), fire.top, near(particles, SPARK_DRIFT),
				near(particles, SPARK_DRIFT), particles.between(SPARK_RISE_LOW, SPARK_RISE_HIGH),
				particles.between(SPARK_SHORT, SPARK_LONG), SPARK_SIZE, SPARK_COLOUR);
		}
		for (int i = 0; mistDue >= 1 && i < most; i++, mistDue--)
		{
			Spot fountain = pick(particles, fountains);
			double[] start = fountain.start(particles);
			particles.drift(Particles.Kind.MIST, start[0], start[1], start[2], 0, 0,
				particles.between(MIST_RISE_LOW, MIST_RISE_HIGH), particles.between(MIST_SHORT, MIST_LONG),
				FOUNTAIN_MIST_SIZE, fountain.colourA);
		}
		for (int i = 0; dropletDue >= 1 && i < most; i++, dropletDue--)
		{
			Spot fountain = pick(particles, fountains);
			double[] start = fountain.start(particles);
			particles.burst(Particles.Kind.DROPLET, start[0], start[1], start[2], 1, 1, fountain.colourB);
		}
		for (int i = 0; sporeDue >= 1 && i < most; i++, sporeDue--)
		{
			Spot fungus = pick(particles, fungi);
			particles.drift(Particles.Kind.SPORE, fungus.x + near(particles, SPORE_REACH),
				fungus.y + near(particles, SPORE_REACH), particles.between(0, fungus.top), near(particles, SPORE_DRIFT),
				near(particles, SPORE_DRIFT), particles.between(SPORE_RISE_LOW, SPORE_RISE_HIGH),
				particles.between(SPORE_SHORT, SPORE_LONG), SPORE_SIZE, SPORE_COLOUR);
		}
		for (int i = 0; torchDustDue >= 1 && i < most; i++, torchDustDue--)
		{
			Spot torch = pick(particles, fires);
			particles.drift(Particles.Kind.SPORE, torch.x + near(particles, TORCH_DUST_REACH),
				torch.y + near(particles, TORCH_DUST_REACH),
				particles.between(torch.top * TORCH_DUST_LOW, torch.top * TORCH_DUST_HIGH),
				near(particles, TORCH_DUST_DRIFT), near(particles, TORCH_DUST_DRIFT), near(particles, TORCH_DUST_DRIFT),
				particles.between(TORCH_DUST_SHORT, TORCH_DUST_LONG), TORCH_DUST_SIZE, TORCH_DUST_COLOUR);
		}
	}

	/**
	 * WHAT: Adds this frame's dead tree particles.
	 * FUNCTION: For each whole particle due, up to most of each, from a random dead tree:
	 * - a will-o'-wisp (GHOSTLIGHT) wanders off from somewhere round the trunk, GHOST_GREEN or GHOST_BLUE;
	 * - a dry leaf falls through leaf(), in the tree's DRY_LEAF and ASH_LEAF;
	 * - a grave mist puff rises slowly from just above the ground.
	 * WHY: Dead trees used to give off nothing, or green leaves when the game named them just "Tree". A pale light
	 * drifting round a bare trunk over cold mist makes them feel haunted instead.
	 * PRE: Client thread; spawn() has added this frame's time to the timers.
	 * POST: Particles may be added; the timers drop by one for each.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void haunt(Particles particles, int most)
	{
		for (int i = 0; ghostlightDue >= 1 && i < most; i++, ghostlightDue--)
		{
			Spot tree = pick(particles, deadTrees);
			int colour = particles.between(0, 1) < GHOST_MIX ? GHOST_GREEN : GHOST_BLUE;
			particles.wander(Particles.Kind.GHOSTLIGHT, tree.x + near(particles, GHOSTLIGHT_REACH),
				tree.y + near(particles, GHOSTLIGHT_REACH),
				particles.between(tree.top * GHOSTLIGHT_LOW, tree.top * GHOSTLIGHT_HIGH),
				particles.between(GHOSTLIGHT_SLOW, GHOSTLIGHT_FAST), particles.between(0, Particles.FULL_CIRCLE),
				particles.between(GHOSTLIGHT_SHORT, GHOSTLIGHT_LONG), GHOSTLIGHT_SIZE, colour);
		}
		for (int i = 0; dryLeafDue >= 1 && i < most; i++, dryLeafDue--)
		{
			leaf(particles, pick(particles, deadTrees));
		}
		for (int i = 0; graveMistDue >= 1 && i < most; i++, graveMistDue--)
		{
			Spot tree = pick(particles, deadTrees);
			particles.drift(Particles.Kind.MIST, tree.x + near(particles, GRAVE_MIST_REACH),
				tree.y + near(particles, GRAVE_MIST_REACH), particles.between(GRAVE_MIST_LOW, GRAVE_MIST_HIGH), 0, 0,
				particles.between(GRAVE_MIST_RISE_LOW, GRAVE_MIST_RISE_HIGH),
				particles.between(GRAVE_MIST_SHORT, GRAVE_MIST_LONG), GRAVE_MIST_SIZE, GRAVE_MIST_COLOUR);
		}
	}

	/**
	 * WHAT: Drops one leaf from a tree.
	 * FUNCTION: Starts it somewhere in the canopy (between CANOPY_LOW of the height and the top, within CANOPY_REACH
	 * of the trunk), in one of the tree's two colours, falling at LEAF_FALL_SLOW to LEAF_FALL_FAST with a little
	 * drift, and living long enough to land and lie on the ground for LEAF_REST_SECONDS.
	 * WHY: Keeps spawn() short.
	 * PRE: Client thread; tree isn't null.
	 * POST: One particle may be added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void leaf(Particles particles, Spot tree)
	{
		double z = particles.between(tree.top * CANOPY_LOW, tree.top);
		double fall = particles.between(LEAF_FALL_SLOW, LEAF_FALL_FAST);
		int colour = particles.between(0, 1) < LEAF_MIX ? tree.colourA : tree.colourB;
		particles.drift(Particles.Kind.LEAF, tree.x + near(particles, CANOPY_REACH),
			tree.y + near(particles, CANOPY_REACH), z, near(particles, LEAF_DRIFT), near(particles, LEAF_DRIFT), -fall,
			z / fall + LEAF_REST_SECONDS, LEAF_SIZE, colour);
	}

	/**
	 * WHAT: A source's timer after this frame.
	 * FUNCTION: When the source is on and has spots, adds min(maxRate, spots * perSpot) * scale, holding at most
	 * Ambience.MAX_PER_FRAME; otherwise drops the timer to 0. The cap and the hold grow with the range's area.
	 * WHY: The same sum for every source, and a wider range finds more spots, so it needs a higher cap.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the new timer
	 * THROWS: Nothing.
	 */
	private double due(double timer, boolean on, List<Spot> spots, double perSpot, double maxRate, double scale)
	{
		if (!on || spots.isEmpty())
		{
			return 0;
		}
		double rate = Math.min(maxRate * area(), spots.size() * perSpot);
		return Math.min(perFrame(), timer + rate * scale);
	}

	/**
	 * WHAT: A random spot from a list.
	 * FUNCTION: Picks an index with the particles' dice.
	 * WHY: Spreads the particles over every tree, dead tree, fire, fountain or fungus.
	 * PRE: spots isn't empty.
	 * POST: The dice move on.
	 * RETURN: the spot
	 * THROWS: Nothing.
	 */
	private static Spot pick(Particles particles, List<Spot> spots)
	{
		int index = (int) particles.between(0, spots.size());
		return spots.get(Math.min(index, spots.size() - 1));
	}

	/**
	 * WHAT: A random offset either way.
	 * FUNCTION: particles.between(-reach, reach).
	 * WHY: Keeps the spawn lines short.
	 * PRE: reach is 0 or more.
	 * POST: The dice move on.
	 * RETURN: the offset
	 * THROWS: Nothing.
	 */
	private static double near(Particles particles, double reach)
	{
		return particles.between(-reach, reach);
	}
}
