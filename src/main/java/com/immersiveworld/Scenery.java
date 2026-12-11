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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.DecorativeObject;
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
 * WHAT: The living scenery around you: leaves falling from trees, smoke and sparks from fires, mist at fountains,
 * and underground, spores from fungus and dust in torch light.
 * FUNCTION:
 * 1. refresh() looks at the objects within radius() once a game tick, names each one with sourceOf(), and
 *    keeps the trees, fires, fountains and fungus as Spots with their centre and top.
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
	/** Mist and droplets start at this part of the fountain's height. */
	static final double MIST_HEIGHT = 0.6;
	/** How far from the middle mist and droplets may start, either way on each axis, in local units. */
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
	 * FUNCTION: TREE drops leaves, FIRE smokes and sparks (and lights dust underground), FOUNTAIN mists, FUNGUS gives
	 * off spores underground; NONE does nothing.
	 * WHY: Names one job per object, so spawn() just reads the list for each.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	enum Source
	{
		TREE, FIRE, FOUNTAIN, FUNGUS, NONE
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
		// Two colours to pick between, such as two shades of leaf.
		final int colourA;
		final int colourB;

		/**
		 * WHAT: Makes a spot.
		 * FUNCTION: Stores every value given.
		 * WHY: refresh() and tests build these.
		 * PRE: source isn't null; top is above 0.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: NullPointerException if source is null; IllegalArgumentException if top isn't above 0.
		 */
		Spot(Source source, double x, double y, double top, int colourA, int colourB)
		{
			this.source = Checks.notNull(source, "source");
			this.x = x;
			this.y = y;
			this.top = Checks.above(top, 0, "top");
			this.colourA = colourA;
			this.colourB = colourB;
		}
	}

	private final Client client;
	// What each object name gives off, so the words are only matched once per name.
	private final Map<String, Source> sources = new HashMap<>();
	// The last survey, one list per source.
	private final List<Spot> trees = new ArrayList<>();
	private final List<Spot> fires = new ArrayList<>();
	private final List<Spot> fountains = new ArrayList<>();
	private final List<Spot> fungi = new ArrayList<>();
	/** The Particle range as a scale, 1 being normal. */
	private double range = 1;
	// Spawn timers: part-particles carried from frame to frame, so slow rates still add up.
	private double leafDue;
	private double smokeDue;
	private double sparkDue;
	private double mistDue;
	private double dropletDue;
	private double sporeDue;
	private double torchDustDue;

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
		boolean smoke;
		boolean mist;
		/** Spores from fungus; the overlay sets it only underground with Cave life on. */
		boolean spores;
		/** Dust in torch light; the overlay sets it only underground with Cave life on. */
		boolean torchDust;
	}

	/**
	 * WHAT: What an object with this name gives off.
	 * FUNCTION: Lower-cases the name, then checks in order:
	 * 1. names with "dead", "dying", "stump", "patch", "fallen", "burnt", "unlit", "altar" or "wood" are NONE;
	 * 2. "fountain" or "waterfall" is a FOUNTAIN;
	 * 3. "fire", "torch" or "brazier" is a FIRE;
	 * 4. "fungus", "fungi", "mushroom" or "toadstool" is FUNGUS;
	 * 5. "tree", anything ending in " tree", or a bare oak, willow, maple, yew, teak or mahogany is a TREE.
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
		for (String skip : SKIP_WORDS)
		{
			if (lower.contains(skip))
			{
				return Source.NONE;
			}
		}
		if (lower.contains("fountain") || lower.contains("waterfall"))
		{
			return Source.FOUNTAIN;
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
	 * FUNCTION: Empties the spot lists and zeroes the timers; the source cache stays, since names never change.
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
		smokeDue = 0;
		sparkDue = 0;
		mistDue = 0;
		dropletDue = 0;
		sporeDue = 0;
		torchDustDue = 0;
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
	 * WHAT: How far the survey reaches now, in tiles each way.
	 * FUNCTION: SCENERY_RADIUS times the range, rounded.
	 * WHY: A wider range finds trees, fires, fountains and fungus further away.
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
					add(object.getId(), object.getLocalLocation(), object.getRenderable(), spots);
				}
			}
		}
		WallObject wall = tile.getWallObject();
		if (wall != null)
		{
			add(wall.getId(), wall.getLocalLocation(), wall.getRenderable1(), spots);
		}
		DecorativeObject decoration = tile.getDecorativeObject();
		if (decoration != null)
		{
			add(decoration.getId(), decoration.getLocalLocation(), decoration.getRenderable(), spots);
		}
	}

	/**
	 * WHAT: Adds one object as a Spot, if it gives off anything.
	 * FUNCTION: Reads the name showing now, looks up what that name gives off (sorting it once per name), and if
	 * it's not NONE, builds a Spot at the object's centre with its top from topOf().
	 * WHY: One place that turns an object into a spot.
	 * PRE: Client thread.
	 * POST: spots may grow; the source cache may fill in.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void add(int id, LocalPoint at, Renderable model, List<Spot> spots)
	{
		if (at == null)
		{
			return;
		}
		String name = nameOf(id);
		if (name == null)
		{
			return;
		}
		Source source = sources.computeIfAbsent(name, Scenery::sourceOf);
		if (source == Source.NONE)
		{
			return;
		}
		int colourA = 0;
		int colourB = 0;
		if (source == Source.TREE)
		{
			int[] colours = leafColours(name);
			colourA = colours[0];
			colourB = colours[1];
		}
		spots.add(new Spot(source, at.getX(), at.getY(), topOf(source, model), colourA, colourB));
	}

	/**
	 * WHAT: The name of an object, following a changing object to what it shows right now.
	 * FUNCTION: Reads the object's definition; if it has impostors (it changes with quest or farming progress),
	 * reads the one showing now.
	 * WHY: A grown tree in a farming patch is an impostor of the patch.
	 * PRE: Client thread.
	 * POST: Nothing changes.
	 * RETURN: the name, or null if there's no definition or no impostor is showing
	 * THROWS: Nothing.
	 */
	private String nameOf(int id)
	{
		ObjectComposition definition = client.getObjectDefinition(id);
		if (definition == null)
		{
			return null;
		}
		if (definition.getImpostorIds() != null)
		{
			ObjectComposition showing = definition.getImpostor();
			return showing == null ? null : showing.getName();
		}
		return definition.getName();
	}

	/**
	 * WHAT: How tall an object is.
	 * FUNCTION: Uses the height the object reports when it's above 0. Animated objects, such as many torches,
	 * can report no height, so it then measures the shape the object would draw through meshHeight(). If that
	 * gives nothing either, it uses the source's default. The result is clamped to MIN_TOP..MAX_TOP.
	 * WHY: Leaves should fall from the canopy and smoke rise from the flame, whatever size the object is.
	 * PRE: Client thread when model isn't null; model may be null.
	 * POST: Nothing changes.
	 * RETURN: the top, in local units
	 * THROWS: Nothing.
	 */
	static double topOf(Source source, Renderable model)
	{
		int height = 0;
		if (model != null)
		{
			height = model.getModelHeight();
			if (height <= 0)
			{
				height = meshHeight(model.getModel());
			}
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
	 * RETURN: TREE_TOP, FIRE_TOP, FOUNTAIN_TOP or FUNGUS_TOP, and MIN_TOP for NONE
	 * THROWS: Nothing.
	 */
	private static int defaultTop(Source source)
	{
		switch (source)
		{
			case TREE:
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
		smokeDue = due(smokeDue, on.smoke, fires, SMOKE_PER_FIRE, SMOKE_MAX_RATE, amount * step);
		sparkDue = due(sparkDue, on.smoke, fires, SPARKS_PER_FIRE, SPARK_MAX_RATE, amount * step);
		mistDue = due(mistDue, on.mist, fountains, MIST_PER_FOUNTAIN, MIST_MAX_RATE, amount * step);
		dropletDue = due(dropletDue, on.mist, fountains, DROPLETS_PER_FOUNTAIN, DROPLET_MAX_RATE, amount * step);
		sporeDue = due(sporeDue, on.spores, fungi, SPORES_PER_FUNGUS, SPORE_MAX_RATE, amount * step);
		torchDustDue = due(torchDustDue, on.torchDust, fires, DUST_PER_TORCH, TORCH_DUST_MAX_RATE, amount * step);
		if (!Ambience.hasAmbientRoom(particles))
		{
			return;
		}
		int most = perFrame();
		for (int i = 0; leafDue >= 1 && i < most; i++, leafDue--)
		{
			leaf(particles, pick(particles, trees));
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
			particles.drift(Particles.Kind.MIST, fountain.x + near(particles, SPRAY_REACH),
				fountain.y + near(particles, SPRAY_REACH), fountain.top * MIST_HEIGHT, 0, 0,
				particles.between(MIST_RISE_LOW, MIST_RISE_HIGH), particles.between(MIST_SHORT, MIST_LONG),
				FOUNTAIN_MIST_SIZE, FOUNTAIN_MIST_COLOUR);
		}
		for (int i = 0; dropletDue >= 1 && i < most; i++, dropletDue--)
		{
			Spot fountain = pick(particles, fountains);
			particles.burst(Particles.Kind.DROPLET, fountain.x + near(particles, SPRAY_REACH),
				fountain.y + near(particles, SPRAY_REACH), fountain.top * MIST_HEIGHT, 1, 1, Effects.SPLASH_COLOUR);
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
	 * WHY: Spreads the particles over every tree, fire, fountain or fungus.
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
