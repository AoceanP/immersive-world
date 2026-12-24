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
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.RuneLiteObject;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

/**
 * WHAT: Small piles of snow on snowy ground, made with the game's own snow models.
 * FUNCTION: refresh() runs once a tick and stands a pile on each tile near you that should have one: the world tile's
 * own dice pick it (more often beside walls, trees and rocks, where snow gathers), how big it is and how it's turned.
 * The piles grow while it snows and sink back slowly after. tread() flattens the ones you walk over. clear() takes
 * every pile away.
 * WHY: Rain leaves puddles, so snow should leave something too. The dice depend on the world tile only, so the piles
 * stay put as you walk. They're drawn on your client only: you can't click them and they never block you, and none
 * lies on top of an item or anything else on the ground.
 * PRE: Client thread. Local units, 128 to a tile.
 * POST: Remembers the piles standing now and the tiles you flattened.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
@Singleton
class SnowPiles
{
	/** The game's five snow piles (GUBLINCH_SNOW_1 to 5 in its files), from the tallest to the flattest. */
	private static final int[] PILE_MODELS =
	{
		20483, 20484, 20485, 20486, 20487
	};
	/** Piles stand this many tiles each way from you, and at most this many at once. */
	static final int PILE_TILES = 14;
	static final int MOST_PILES = 64;
	/** The share of open snow tiles with a pile, and of those beside something it can gather against. */
	static final double OPEN_SHARE = 0.03;
	static final double SHELTERED_SHARE = 0.2;
	/** A pile only stands on a tile whose corners are within this many local units of each other. */
	static final int PILE_SLOPE = 32;
	/** Piles come in this many sizes, from SMALLEST_SCALE to BIGGEST_SCALE out of the game's 128. */
	static final int SIZE_STEPS = 8;
	private static final int SMALLEST_SCALE = 40;
	private static final int BIGGEST_SCALE = 112;
	/** With no fresh snow a pile is this share of its full size. */
	static final double SETTLED_SIZE = 0.4;
	/** The smallest a pile can be at full size, as a share of the biggest. */
	private static final double LEAST_FULL = 0.45;
	/** How far off the tile's middle a pile sits, towards what it gathers against, or any way in the open. */
	private static final double OFF_MIDDLE = 22;
	/** You flatten piles this near you, and they come back once you're this many tiles away. */
	private static final double TREAD_REACH = 80;
	static final int REGROW_TILES = 10;
	/** Added to the tile's y for each roll, so whether, which, how big and which way are separate dice. */
	private static final int PILE_SALT = 700;
	private static final int MODEL_SALT = 800;
	private static final int SIZE_SALT = 900;
	private static final int TURN_SALT = 1000;
	/** The game's full turn. */
	private static final int FULL_TURN = 2048;
	/** Where a tile's middle is, and how far a key's x is shifted past its y. */
	private static final int TILE_MIDDLE = Ground.TILE_SIZE / 2;
	private static final int KEY_SHIFT = 32;
	private static final long KEY_MASK = 0xFFFFFFFFL;

	private final Client client;
	/** The piles standing now, by world tile, and the tiles whose piles you flattened. */
	private final Map<Long, Pile> piles = new HashMap<>();
	private final Set<Long> flattened = new HashSet<>();
	/** The models made so far, by model id and size. */
	private final Map<Integer, Model> models = new HashMap<>();

	/**
	 * WHAT: One pile.
	 * FUNCTION: Holds the object the game draws and what it shows now.
	 * WHY: A pile keeps its object while it grows.
	 * PRE: None.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	private static final class Pile
	{
		private final RuneLiteObject object;
		private final int plane;
		private int size;

		/**
		 * WHAT: Makes a pile.
		 * FUNCTION: Stores the object and its floor; it has no size yet.
		 * WHY: Built by refresh().
		 * PRE: object isn't null.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		private Pile(RuneLiteObject object, int plane)
		{
			this.object = object;
			this.plane = plane;
			size = -1;
		}
	}

	/**
	 * WHAT: A tile that should have a pile.
	 * FUNCTION: Holds its place, key and lean, and how far it is from you in tiles.
	 * WHY: The nearest ones go first when there are more than MOST_PILES.
	 * PRE: None.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	private static final class Spot
	{
		private final int x;
		private final int y;
		private final long key;
		private final double lean;
		private final double away;

		/**
		 * WHAT: Makes a spot.
		 * FUNCTION: Stores what it's given.
		 * WHY: Built by refresh().
		 * PRE: lean is in radians or NaN.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		private Spot(int x, int y, long key, double lean, double away)
		{
			this.x = x;
			this.y = y;
			this.key = key;
			this.lean = lean;
			this.away = away;
		}
	}

	/**
	 * WHAT: Makes the snow piles, with none standing.
	 * FUNCTION: Stores the client.
	 * WHY: Injected by RuneLite, one per plugin.
	 * PRE: client isn't null.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	@Inject
	SnowPiles(Client client)
	{
		this.client = client;
	}

	/**
	 * WHAT: Stands, grows and takes away piles around you.
	 * FUNCTION: Looks at every tile within PILE_TILES of (sceneX, sceneY) and keeps the MOST_PILES
	 * nearest that isBare() allows and holdsPile() picks, sized by sizeOf(). Piles that no longer belong are taken
	 * away. Flattened tiles further than REGROW_TILES are forgotten, so their piles come back.
	 * WHY: Once a tick is plenty; snow doesn't hurry.
	 * PRE: Client thread; view, ground and weather aren't null.
	 * POST: The piles match the ground and the weather.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if view, ground or weather is null.
	 */
	void refresh(WorldView view, Ground ground, Weather weather, int sceneX, int sceneY)
	{
		Checks.notNull(view, "view");
		Checks.notNull(ground, "ground");
		double depth = Checks.notNull(weather, "weather").getDrifts();
		int plane = view.getPlane();
		Tile[][][] tiles = view.getScene().getTiles();
		if (plane < 0 || plane >= tiles.length)
		{
			clear();
			return;
		}
		int worldX = view.getBaseX() + sceneX;
		int worldY = view.getBaseY() + sceneY;
		flattened.removeIf(key -> !isWithin(key, worldX, worldY, REGROW_TILES));
		List<Spot> found = new ArrayList<>();
		for (int x = sceneX - PILE_TILES; x <= sceneX + PILE_TILES; x++)
		{
			for (int y = sceneY - PILE_TILES; y <= sceneY + PILE_TILES; y++)
			{
				if (ground.kindAt(view, x, y) != Surface.Kind.SNOW)
				{
					continue;
				}
				int tileX = view.getBaseX() + x;
				int tileY = view.getBaseY() + y;
				long key = keyOf(tileX, tileY);
				double roll = Weather.roll(tileX, tileY + PILE_SALT);
				// The dice first: they're quick, and rule out most tiles.
				if (roll >= SHELTERED_SHARE || flattened.contains(key) || !isBare(tiles[plane], x, y)
					|| weather.sheltered(middleOf(x), middleOf(y))
					|| !Ground.isFlat(view.getTileHeights(), plane, x, y, PILE_SLOPE))
				{
					continue;
				}
				double lean = leanAt(tiles[plane], x, y);
				if (holdsPile(roll, !Double.isNaN(lean)))
				{
					found.add(new Spot(x, y, key, lean, Math.hypot(x - sceneX, y - sceneY)));
				}
			}
		}
		found.sort(Comparator.comparingDouble(spot -> spot.away));
		Set<Long> wanted = new HashSet<>();
		for (Spot spot : found.subList(0, Math.min(MOST_PILES, found.size())))
		{
			if (stand(view, plane, spot.x, spot.y, spot.key, spot.lean, depth))
			{
				wanted.add(spot.key);
			}
		}
		Iterator<Map.Entry<Long, Pile>> each = piles.entrySet().iterator();
		while (each.hasNext())
		{
			Map.Entry<Long, Pile> pile = each.next();
			if (!wanted.contains(pile.getKey()))
			{
				pile.getValue().object.setActive(false);
				each.remove();
			}
		}
	}

	/**
	 * WHAT: Whether a tile's roll gives it a pile.
	 * FUNCTION: Under SHELTERED_SHARE beside something, under OPEN_SHARE in the open.
	 * WHY: Wind heaps snow against walls and trees.
	 * PRE: roll is 0 to just under 1.
	 * POST: Nothing changes.
	 * RETURN: true when it does
	 * THROWS: Nothing.
	 */
	static boolean holdsPile(double roll, boolean beside)
	{
		return roll < (beside ? SHELTERED_SHARE : OPEN_SHARE);
	}

	/**
	 * WHAT: Which of the SIZE_STEPS a pile is now.
	 * FUNCTION: Its full size, picked by roll from LEAST_FULL of the biggest up, times SETTLED_SIZE with no fresh
	 * snow, growing to all of it as depth reaches 1.
	 * WHY: A few steps keep the models few, and growing by one now and then looks like snow building up.
	 * PRE: roll and depth are 0 to 1.
	 * POST: Nothing changes.
	 * RETURN: the step, 0 to SIZE_STEPS - 1
	 * THROWS: Nothing.
	 */
	static int sizeOf(double roll, double depth)
	{
		double full = LEAST_FULL + (1 - LEAST_FULL) * roll;
		double now = full * (SETTLED_SIZE + (1 - SETTLED_SIZE) * Motion.clamp(depth));
		return (int) Math.round(now * (SIZE_STEPS - 1));
	}

	/**
	 * WHAT: Puts a pile on a tile, or grows the one there.
	 * FUNCTION: Picks its model, size and turn with the tile's dice. A new pile is placed OFF_MIDDLE of the way lean
	 * points, or the way its turn does in the open.
	 * WHY: Shared by new and standing piles.
	 * PRE: Client thread; (x, y) is a scene tile; lean is in radians or NaN; depth is 0 to 1.
	 * POST: The pile stands there, unless the game hasn't loaded its model yet.
	 * RETURN: true when it stands
	 * THROWS: Nothing.
	 */
	private boolean stand(WorldView view, int plane, int x, int y, long key, double lean, double depth)
	{
		int tileX = view.getBaseX() + x;
		int tileY = view.getBaseY() + y;
		int kind = (int) (Weather.roll(tileX, tileY + MODEL_SALT) * PILE_MODELS.length);
		int size = sizeOf(Weather.roll(tileX, tileY + SIZE_SALT), depth);
		Pile pile = piles.get(key);
		if (pile != null && pile.plane == plane && pile.size == size)
		{
			return true;
		}
		Model model = modelOf(PILE_MODELS[kind], size);
		if (model == null)
		{
			return pile != null && pile.plane == plane;
		}
		if (pile == null || pile.plane != plane)
		{
			remove(key);
			double turn = Weather.roll(tileX, tileY + TURN_SALT);
			double way = Double.isNaN(lean) ? turn * Particles.FULL_CIRCLE : lean;
			pile = new Pile(new RuneLiteObject(client), plane);
			pile.object.setOrientation((int) (turn * FULL_TURN));
			pile.object.setLocation(new LocalPoint((int) (middleOf(x) + Math.cos(way) * OFF_MIDDLE),
				(int) (middleOf(y) + Math.sin(way) * OFF_MIDDLE), view), plane);
			piles.put(key, pile);
		}
		pile.object.setModel(model);
		pile.object.setActive(true);
		pile.size = size;
		return true;
	}

	/**
	 * WHAT: A snow model at one of the sizes.
	 * FUNCTION: Loads the game's model, scales a copy of it and keeps it for next time.
	 * WHY: Every pile of the same kind and size shares one model.
	 * PRE: Client thread; size is 0 to SIZE_STEPS - 1.
	 * POST: The model may be kept.
	 * RETURN: the model, or null while the game is still loading it
	 * THROWS: Nothing.
	 */
	private Model modelOf(int id, int size)
	{
		int key = id * SIZE_STEPS + size;
		Model known = models.get(key);
		if (known != null)
		{
			return known;
		}
		ModelData data = client.loadModelData(id);
		if (data == null)
		{
			return null;
		}
		int scale = SMALLEST_SCALE + (BIGGEST_SCALE - SMALLEST_SCALE) * size / (SIZE_STEPS - 1);
		Model made = data.shallowCopy().cloneVertices().scale(scale, scale, scale).light();
		models.put(key, made);
		return made;
	}

	/**
	 * WHAT: Whether a tile has nothing on it.
	 * FUNCTION: False with a wall, a decoration, an item, anything laid on the ground, or any object that isn't a
	 * person or creature standing there.
	 * WHY: A pile must never cover an item or stick through something.
	 * PRE: Client thread; level isn't null.
	 * POST: Nothing changes.
	 * RETURN: true when it's bare; false outside the scene
	 * THROWS: Nothing.
	 */
	static boolean isBare(Tile[][] level, int x, int y)
	{
		Tile tile = tileAt(level, x, y);
		return tile != null && tile.getWallObject() == null && tile.getDecorativeObject() == null
			&& tile.getGroundObject() == null && tile.getItemLayer() == null && !hasObject(tile);
	}

	/**
	 * WHAT: Which way a pile leans: towards what stands beside its tile.
	 * FUNCTION: Looks at the four tiles around it for a wall or an object, and gives the heading of the first found.
	 * WHY: Snow gathers against things.
	 * PRE: Client thread; level isn't null.
	 * POST: Nothing changes.
	 * RETURN: the heading in radians, or NaN when there's nothing beside it
	 * THROWS: Nothing.
	 */
	static double leanAt(Tile[][] level, int x, int y)
	{
		int[] stepX =
		{
			1, 0, -1, 0
		};
		int[] stepY =
		{
			0, 1, 0, -1
		};
		for (int side = 0; side < stepX.length; side++)
		{
			Tile tile = tileAt(level, x + stepX[side], y + stepY[side]);
			if (tile != null && (tile.getWallObject() != null || hasObject(tile)))
			{
				return side * Effects.QUARTER_TURN;
			}
		}
		return Double.NaN;
	}

	/**
	 * WHAT: Whether an object stands on a tile.
	 * FUNCTION: Skips people and creatures, which the game lists as objects too.
	 * WHY: Someone walking by shouldn't make a pile come and go, and nothing here should tell you where they are.
	 * PRE: Client thread; tile isn't null.
	 * POST: Nothing changes.
	 * RETURN: true when one does
	 * THROWS: Nothing.
	 */
	private static boolean hasObject(Tile tile)
	{
		GameObject[] objects = tile.getGameObjects();
		if (objects != null)
		{
			for (GameObject object : objects)
			{
				if (object != null && !(object.getRenderable() instanceof Actor)
					&& !(object.getRenderable() instanceof RuneLiteObject))
				{
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * WHAT: One tile of a floor.
	 * FUNCTION: Looks it up, minding the edges.
	 * WHY: Tiles beside the scene's edge have no neighbours.
	 * PRE: level isn't null.
	 * POST: Nothing changes.
	 * RETURN: the tile, or null when there's none
	 * THROWS: Nothing.
	 */
	private static Tile tileAt(Tile[][] level, int x, int y)
	{
		return x < 0 || y < 0 || x >= level.length || y >= level[x].length ? null : level[x][y];
	}

	/**
	 * WHAT: Flattens the piles you walk over.
	 * FUNCTION: Takes away each pile within TREAD_REACH of (x, y) and remembers its tile until you're further
	 * than REGROW_TILES from it.
	 * WHY: Walking through a pile would hide your feet.
	 * PRE: Client thread; (x, y) is where you stand, in local units.
	 * POST: Piles may be gone.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void tread(double x, double y)
	{
		Iterator<Map.Entry<Long, Pile>> each = piles.entrySet().iterator();
		while (each.hasNext())
		{
			Map.Entry<Long, Pile> pile = each.next();
			LocalPoint at = pile.getValue().object.getLocation();
			if (at != null && Math.hypot(at.getX() - x, at.getY() - y) < TREAD_REACH)
			{
				pile.getValue().object.setActive(false);
				flattened.add(pile.getKey());
				each.remove();
			}
		}
	}

	/**
	 * WHAT: Takes one pile away.
	 * FUNCTION: Stops the game drawing it and forgets it.
	 * WHY: A pile on another floor is made again.
	 * PRE: Client thread.
	 * POST: The tile has no pile.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void remove(long key)
	{
		Pile pile = piles.remove(key);
		if (pile != null)
		{
			pile.object.setActive(false);
		}
	}

	/**
	 * WHAT: Takes every pile away.
	 * FUNCTION: Stops the game drawing each, and forgets them, the flattened tiles and the models.
	 * WHY: For a new area, for when the setting is off, and for when the plugin stops.
	 * PRE: Client thread when any pile stands.
	 * POST: No piles.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void clear()
	{
		for (Pile pile : new ArrayList<>(piles.values()))
		{
			pile.object.setActive(false);
		}
		piles.clear();
		flattened.clear();
		models.clear();
	}

	/**
	 * WHAT: The piles standing now.
	 * FUNCTION: Copies their objects into a list.
	 * WHY: For tests.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the objects
	 * THROWS: Nothing.
	 */
	List<RuneLiteObject> getStanding()
	{
		List<RuneLiteObject> standing = new ArrayList<>();
		for (Pile pile : piles.values())
		{
			standing.add(pile.object);
		}
		return standing;
	}

	/**
	 * WHAT: The middle of a scene tile along one axis.
	 * FUNCTION: The tile times its size, plus half of it.
	 * WHY: Shared by the roof check and the placing.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the middle, in local units
	 * THROWS: Nothing.
	 */
	private static int middleOf(int tile)
	{
		return tile * Ground.TILE_SIZE + TILE_MIDDLE;
	}

	/**
	 * WHAT: One number for a world tile.
	 * FUNCTION: Packs x above y.
	 * WHY: The maps are keyed by it.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the key
	 * THROWS: Nothing.
	 */
	private static long keyOf(int x, int y)
	{
		return (long) x << KEY_SHIFT | y & KEY_MASK;
	}

	/**
	 * WHAT: Whether a key's tile is near another tile.
	 * FUNCTION: Unpacks it and compares the further of the two distances.
	 * WHY: Flattened piles come back once you've gone.
	 * PRE: key is from keyOf().
	 * POST: Nothing changes.
	 * RETURN: true when it's within most tiles
	 * THROWS: Nothing.
	 */
	private static boolean isWithin(long key, int x, int y, int most)
	{
		return Math.max(Math.abs((int) (key >> KEY_SHIFT) - x), Math.abs((int) key - y)) <= most;
	}
}
