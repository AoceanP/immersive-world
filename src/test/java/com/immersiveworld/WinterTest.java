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
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.ItemLayer;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.Player;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;

/** Tests for the cold: snow instead of rain, which floors are snow, how thick the weather is, and piles of snow. */
public class WinterTest
{
	private static final double FRAME_SECONDS = Particles.MAX_STEP;
	private static final int SCENE_TILES = 104;
	private static final int YOUR_TILE = 52;
	private static final double YOUR_SPOT = (YOUR_TILE + 0.5) * Ground.TILE_SIZE;
	private static final int BASE_X = 2816;
	private static final int BASE_Y = 3904;
	/** Dark, brownish blended ground, which the colour rule reads as dirt. */
	private static final int MUDDY_COLOUR = 5 << Surface.HUE_SHIFT | 2 << Surface.SATURATION_SHIFT | 40;

	/** What stands on each tile of the fake scene, by getter name, and how high the ground is. */
	private final Map<String, Object> onTile = new HashMap<>();
	private final Map<Integer, Map<String, Object>> special = new HashMap<>();
	private Surface.Kind floor = Surface.Kind.SNOW;

	/** An ambience with this share of snow. */
	private static Ambience snowy(double share)
	{
		Ambience ambience = new Ambience();
		ambience.set(share, 0, 0, new ArrayList<>(), new ArrayList<>());
		return ambience;
	}

	/** Runs the weather for so many seconds and returns its particles. */
	private static Particles run(Weather weather, Ambience ambience, double seconds)
	{
		Particles particles = new Particles(7);
		for (double t = 0; t < seconds; t += FRAME_SECONDS)
		{
			weather.frame(particles, ambience, (x, y) -> true, YOUR_SPOT, YOUR_SPOT, FRAME_SECONDS, 1);
			particles.update(FRAME_SECONDS);
		}
		return particles;
	}

	/** Snow falls instead of rain wherever a little of the ground is snow, and it never wets the ground. */
	@Test
	public void coldTurnsRainToSnow()
	{
		Weather weather = new Weather();
		weather.plan(Weather.Sky.RAIN);
		Particles seen = run(weather, snowy(0.2), 5);
		assertFalse(seen.getLive().isEmpty());
		assertTrue(seen.getLive().stream().allMatch(p -> p.kind == Particles.Kind.FLAKE));
		assertEquals(0, weather.wetness(), 0);
		assertFalse("no rain to darken the sky", weather.isRaining());
		weather.clear();
		weather.plan(Weather.Sky.RAIN);
		assertTrue(run(weather, snowy(0.02), 1).getLive().stream().noneMatch(p -> p.kind == Particles.Kind.FLAKE));
		assertTrue(weather.isRaining());
		weather.clear();
		weather.plan(Weather.Sky.CLEAR);
		assertTrue("nothing falls from a clear sky", run(weather, snowy(1), 1).getLive().isEmpty());
	}

	/** Walking along the edge of a snowfield doesn't switch between rain and snow at every step. */
	@Test
	public void coldHoldsOn()
	{
		Ambience ambience = snowy(0.09);
		assertFalse(ambience.isCold());
		ambience.set(0.13, 0, 0, new ArrayList<>(), new ArrayList<>());
		assertTrue(ambience.isCold());
		ambience.set(0.09, 0, 0, new ArrayList<>(), new ArrayList<>());
		assertTrue(ambience.isCold());
		ambience.set(0.05, 0, 0, new ArrayList<>(), new ArrayList<>());
		assertFalse(ambience.isCold());
	}

	/** Wet ground freezes soon after you walk into the cold. */
	@Test
	public void wetGroundFreezes()
	{
		Weather weather = new Weather();
		weather.plan(Weather.Sky.RAIN);
		run(weather, snowy(0), 1);
		assertTrue(weather.wetness() > 0.9);
		run(weather, snowy(1), 1);
		assertTrue(weather.wetness() > 0.5);
		run(weather, snowy(1), Weather.FREEZE_SECONDS);
		assertEquals(0, weather.wetness(), 0);
	}

	/** Piles grow while it snows, sink slowly after, and never grow in the rain. */
	@Test
	public void driftsGrowAndSettle()
	{
		Weather weather = new Weather();
		weather.plan(Weather.Sky.CLEAR);
		weather.plan(Weather.Sky.RAIN);
		run(weather, snowy(1), Weather.FADE_SECONDS + Weather.DRIFT_SECONDS / 2);
		double half = weather.getDrifts();
		assertTrue(half > 0.3 && half < 0.8);
		run(weather, snowy(1), Weather.DRIFT_SECONDS);
		assertEquals(1, weather.getDrifts(), 0.02);
		weather.plan(Weather.Sky.CLEAR);
		run(weather, snowy(1), Weather.SETTLE_SECONDS / 4);
		assertTrue(weather.getDrifts() > 0.6 && weather.getDrifts() < 0.9);
		double before = weather.getDrifts();
		weather.clear();
		weather.plan(Weather.Sky.RAIN);
		run(weather, snowy(1), 1);
		assertEquals("the map loading again changes nothing", before, weather.getDrifts(), 0.02);
	}

	/** Arriving in a snowstorm finds deep snow, but rain where you came from doesn't make any. */
	@Test
	public void arrivingInTheCold()
	{
		Weather weather = new Weather();
		weather.plan(Weather.Sky.RAIN);
		run(weather, snowy(1), FRAME_SECONDS);
		assertTrue(weather.getDrifts() > 0.9);
		Weather warm = new Weather();
		warm.plan(Weather.Sky.RAIN);
		run(warm, snowy(0), 1);
		run(warm, snowy(1), 1);
		assertTrue(warm.getDrifts() < 0.1);
	}

	/** In a dense wood the piles nearest you are the ones that stay. */
	@Test
	public void nearestPilesStay()
	{
		Map<String, Object> rock = new HashMap<>();
		rock.put("getRenderable", Fakes.fake(Renderable.class, new HashMap<>()));
		for (int x = 0; x < SCENE_TILES; x += 2)
		{
			for (int y = 0; y < SCENE_TILES; y++)
			{
				special.put(x * SCENE_TILES + y, objects(rock));
			}
		}
		SnowPiles piles = new SnowPiles(client(true));
		piles.refresh(scene(), ground(), new Weather(), YOUR_TILE, YOUR_TILE);
		assertEquals(SnowPiles.MOST_PILES, piles.getStanding().size());
		assertTrue(piles.getStanding().stream().anyMatch(p -> p.getX() > YOUR_SPOT + 6 * Ground.TILE_SIZE));
		assertTrue(piles.getStanding().stream().anyMatch(p -> p.getX() < YOUR_SPOT - 6 * Ground.TILE_SIZE));
	}

	/** Snowfields read as snow to their blended edges, and what lies on them keeps its own kind. */
	@Test
	public void snowFloorsAreKnown()
	{
		int plain = Surface.NO_TEXTURE;
		for (int underlay : numbers(58, 59, 151))
		{
			assertEquals(Surface.Kind.SNOW, Surface.classify(underlay, 0, MUDDY_COLOUR, plain));
			assertEquals(Surface.Kind.SNOW, Surface.classify(underlay, 1, MUDDY_COLOUR, plain));
			assertEquals(Surface.Kind.DIRT, Surface.classify(underlay, 22, MUDDY_COLOUR, plain));
			assertEquals(Surface.Kind.WATER, Surface.classify(underlay, 6, MUDDY_COLOUR, 1));
			assertEquals(Surface.Kind.NONE, Surface.classify(underlay, 0, Surface.HIDDEN_COLOUR, plain));
		}
		assertEquals(Surface.Kind.DIRT, Surface.classify(48, 0, MUDDY_COLOUR, plain));
	}

	/** Weather density thins or thickens the rain, and leaves more or less of the limit to everything else. */
	@Test
	public void densityScalesTheRain()
	{
		int[] drops = new int[3];
		double[] densities =
		{
			0.25, 1, 2
		};
		for (int i = 0; i < drops.length; i++)
		{
			Weather weather = new Weather();
			weather.setDensity(densities[i]);
			weather.plan(Weather.Sky.RAIN);
			drops[i] = run(weather, snowy(0), 3).getLive().size();
		}
		assertTrue(drops[0] > 0 && drops[0] < drops[1] / 2);
		assertTrue(drops[1] < drops[2]);
		assertTrue(drops[2] <= new Particles(7).getLimit() * Weather.MOST_SHARE + 1);
	}

	/** Puddles and piles need ground that's close to flat. */
	@Test
	public void slopesAreFound()
	{
		int[][][] heights = new int[1][3][3];
		heights[0][1][1] = -20;
		assertFalse(Ground.isFlat(heights, 0, 0, 0, 16));
		assertTrue(Ground.isFlat(heights, 0, 0, 0, 20));
		assertTrue("unknown ground counts as flat", Ground.isFlat(null, 0, 0, 0, 0));
		assertTrue(Ground.isFlat(heights, 0, 2, 2, 0));
	}

	/** A ground that's the same everywhere, or water with a bank across the tiles east of yours. */
	private Ground ground()
	{
		return new Ground(null)
		{
			@Override
			Surface.Kind kindAt(WorldView view, int x, int y)
			{
				return floor;
			}

			@Override
			boolean swampAt(WorldView view, int x, int y)
			{
				return false;
			}

			@Override
			boolean fullWaterAt(WorldView view, int x, int y)
			{
				return x < YOUR_TILE;
			}
		};
	}

	/** The original look's water light keeps off tiles with a bank across, and near the middle of those beside one. */
	@Test
	public void waterLightKeepsOffTheBank()
	{
		floor = Surface.Kind.WATER;
		Ambience ambience = new Ambience();
		ambience.refresh(ground(), scene(), YOUR_TILE, YOUR_TILE);
		for (double[] tile : ambience.getWater())
		{
			int x = (int) (tile[0] / Ground.TILE_SIZE);
			double room = x >= YOUR_TILE ? 0 : x == YOUR_TILE - 1 ? Ambience.SHORE_ROOM : Ambience.OPEN_ROOM;
			assertEquals(room, Ambience.roomIn(tile), 0);
		}
		Ambience.Switches on = new Ambience.Switches();
		on.glints = true;
		Particles original = new Particles(7);
		double bank = YOUR_TILE * Ground.TILE_SIZE;
		boolean lit = false;
		for (int i = 0; i < 400; i++)
		{
			ambience.spawn(original, on, YOUR_SPOT, YOUR_SPOT, FRAME_SECONDS, 1);
			assertTrue(original.getLive().stream().allMatch(p -> p.x < bank));
			lit |= !original.getLive().isEmpty();
			original.update(FRAME_SECONDS);
		}
		assertTrue("some light did show", lit);
	}

	/** These numbers as an array. */
	private static int[] numbers(int... values)
	{
		return values;
	}

	/** A shaped tile is all water only when every part that's drawn has a water texture. */
	@Test
	public void banksAreFound()
	{
		int hidden = Surface.HIDDEN_COLOUR;
		assertTrue(Ground.allWater(numbers(50, hidden, 60), numbers(1, -1, 24)));
		assertFalse(Ground.allWater(numbers(50, 70, 60), numbers(1, -1, 1)));
		assertFalse(Ground.allWater(numbers(hidden), numbers(1)));
		assertFalse(Ground.allWater(numbers(50), null));
	}

	/** A flat scene whose tiles hold what onTile says, or what special says for one tile. */
	private WorldView scene()
	{
		Tile[][][] tiles = new Tile[1][SCENE_TILES][SCENE_TILES];
		for (int x = 0; x < SCENE_TILES; x++)
		{
			for (int y = 0; y < SCENE_TILES; y++)
			{
				tiles[0][x][y] = Fakes.fake(Tile.class, special.getOrDefault(x * SCENE_TILES + y, onTile));
			}
		}
		Map<String, Object> scene = new HashMap<>();
		scene.put("getTiles", tiles);
		Map<String, Object> view = new HashMap<>();
		view.put("getScene", Fakes.fake(Scene.class, scene));
		view.put("getBaseX", BASE_X);
		view.put("getBaseY", BASE_Y);
		view.put("getSizeX", SCENE_TILES);
		view.put("getSizeY", SCENE_TILES);
		return Fakes.fake(WorldView.class, view);
	}

	/** A client whose models load, or don't yet. */
	private static Client client(boolean loaded)
	{
		Map<String, Object> data = new HashMap<>();
		data.put("light", Fakes.fake(Model.class, new HashMap<>()));
		ModelData[] self = new ModelData[1];
		for (String step : List.of("shallowCopy", "cloneVertices", "scale"))
		{
			data.put(step, (Supplier<Object>) () -> self[0]);
		}
		self[0] = Fakes.fake(ModelData.class, data);
		Map<String, Object> answers = new HashMap<>();
		answers.put("getTopLevelWorldView", Fakes.flatWorld(0));
		answers.put("getWorldView", Fakes.flatWorld(0));
		if (loaded)
		{
			answers.put("loadModelData", self[0]);
		}
		return Fakes.fake(Client.class, answers);
	}

	/** Where the piles stand, as a set of spots. */
	private static Set<String> spots(SnowPiles piles)
	{
		Set<String> found = new HashSet<>();
		piles.getStanding().forEach(p -> found.add(p.getX() + "," + p.getY()));
		return found;
	}

	/** Piles stand on bare snow, in the same places each time, and go when asked. */
	@Test
	public void pilesStandOnBareSnow()
	{
		SnowPiles piles = new SnowPiles(client(true));
		Weather weather = new Weather();
		piles.refresh(scene(), ground(), weather, YOUR_TILE, YOUR_TILE);
		Set<String> first = spots(piles);
		assertTrue(first.size() > 5 && first.size() <= SnowPiles.MOST_PILES);
		piles.refresh(scene(), ground(), weather, YOUR_TILE, YOUR_TILE);
		assertEquals(first, spots(piles));
		SnowPiles again = new SnowPiles(client(true));
		again.refresh(scene(), ground(), weather, YOUR_TILE, YOUR_TILE);
		assertEquals("the world tile picks them", first, spots(again));
		floor = Surface.Kind.DIRT;
		piles.refresh(scene(), ground(), weather, YOUR_TILE, YOUR_TILE);
		assertTrue(piles.getStanding().isEmpty());
		again.clear();
		assertTrue(again.getStanding().isEmpty());
	}

	/** No pile covers an item, a wall or an object, stands under a roof, or appears before its model has loaded. */
	@Test
	public void pilesKeepClear()
	{
		Weather weather = new Weather();
		SnowPiles early = new SnowPiles(client(false));
		early.refresh(scene(), ground(), weather, YOUR_TILE, YOUR_TILE);
		assertTrue(early.getStanding().isEmpty());
		SnowPiles piles = new SnowPiles(client(true));
		boolean[][] roofs = new boolean[SCENE_TILES][SCENE_TILES];
		for (boolean[] row : roofs)
		{
			Arrays.fill(row, true);
		}
		weather.setShelter(0, 0, roofs);
		piles.refresh(scene(), ground(), weather, YOUR_TILE, YOUR_TILE);
		assertTrue(piles.getStanding().isEmpty());
		onTile.put("getItemLayer", Fakes.fake(ItemLayer.class, new HashMap<>()));
		piles.refresh(scene(), ground(), new Weather(), YOUR_TILE, YOUR_TILE);
		assertTrue(piles.getStanding().isEmpty());
	}

	/** Snow gathers beside things, but someone standing there doesn't count. */
	@Test
	public void pilesLeanOnThings()
	{
		assertTrue(SnowPiles.holdsPile(0.1, true));
		assertFalse(SnowPiles.holdsPile(0.1, false));
		Map<String, Object> rock = new HashMap<>();
		rock.put("getRenderable", Fakes.fake(Renderable.class, new HashMap<>()));
		Map<String, Object> person = new HashMap<>();
		person.put("getRenderable", Fakes.fake(Player.class, new HashMap<>()));
		special.put(YOUR_TILE * SCENE_TILES + YOUR_TILE + 1, objects(rock));
		special.put((YOUR_TILE + 1) * SCENE_TILES + YOUR_TILE, objects(person));
		Tile[][] level = scene().getScene().getTiles()[0];
		assertEquals(Math.PI / 2, SnowPiles.leanAt(level, YOUR_TILE, YOUR_TILE), 1e-9);
		assertFalse(SnowPiles.isBare(level, YOUR_TILE, YOUR_TILE + 1));
		assertTrue(SnowPiles.isBare(level, YOUR_TILE + 1, YOUR_TILE));
		assertTrue(Double.isNaN(SnowPiles.leanAt(level, 5, 5)));
		assertFalse("outside the scene", SnowPiles.isBare(level, -1, 5));
	}

	/** A tile holding one object. */
	private static Map<String, Object> objects(Map<String, Object> object)
	{
		Map<String, Object> tile = new HashMap<>();
		GameObject[] found = new GameObject[2];
		found[1] = Fakes.fake(GameObject.class, object);
		tile.put("getGameObjects", found);
		return tile;
	}

	/** A pile you walk over goes, stays gone while you're near, and is back once you've been away. */
	@Test
	public void pilesAreFlattened()
	{
		SnowPiles piles = new SnowPiles(client(true));
		Weather weather = new Weather();
		piles.refresh(scene(), ground(), weather, YOUR_TILE, YOUR_TILE);
		Set<String> all = spots(piles);
		LocalPoint at = piles.getStanding().get(0).getLocation();
		String gone = at.getX() + "," + at.getY();
		piles.tread(at.getX(), at.getY());
		assertFalse(spots(piles).contains(gone));
		int x = at.getX() / Ground.TILE_SIZE;
		int y = at.getY() / Ground.TILE_SIZE;
		piles.refresh(scene(), ground(), weather, x, y);
		assertFalse(spots(piles).contains(gone));
		piles.refresh(scene(), ground(), weather, x + SnowPiles.REGROW_TILES + 1, y);
		piles.refresh(scene(), ground(), weather, YOUR_TILE, YOUR_TILE);
		assertEquals(all, spots(piles));
	}

	/** Piles grow a step at a time, and are never the same size as each other for long. */
	@Test
	public void pilesGrowWithTheSnow()
	{
		int last = 0;
		for (double depth = 0; depth <= 1; depth += 0.05)
		{
			int size = SnowPiles.sizeOf(0.9, depth);
			assertTrue(size >= last && size < SnowPiles.SIZE_STEPS);
			last = size;
		}
		assertTrue(last > SnowPiles.sizeOf(0.9, 0));
		assertNotEquals(SnowPiles.sizeOf(0, 1), SnowPiles.sizeOf(0.99, 1));
	}
}
