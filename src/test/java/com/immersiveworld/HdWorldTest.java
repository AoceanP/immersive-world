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
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.immersiveworld.hd.Peek;
import com.immersiveworld.hd.Steps;
import com.immersiveworld.hd.TreeLook;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.runelite.api.Client;
import org.junit.Test;

/** Checks that the HD look follows the same switches, density, range and limits as the original look. */
public class HdWorldTest
{
	private static final double FRAME_SECONDS = 0.05;
	/** Where you stand, and how long places are watched for. */
	private static final double SPOT = 6400;
	private static final int WATCH_FRAMES = 200;
	private static final double EXACT_MATCH = 1e-9;
	/** How far a fountain's water is from its middle, and how far a drop can fly past its spot in one frame. */
	private static final double OFF_CENTRE = 200;
	private static final double FRAME_DRIFT = 5;

	/** An empty HD world, ready for a frame of this ambience. */
	private static HdWorld world(ImmersiveWorldConfig.Quality quality, Ambience ambience)
	{
		Client client = Fakes.client(Collections.emptyMap());
		HdWorld world = new HdWorld(new GameEye(client, new Occlusion(client)),
			(pen, species, size, age, phase, alpha) ->
			{
			});
		world.begin(quality, ambience);
		return world;
	}

	/** Every switch for the air on or off. */
	private static Ambience.Switches air(boolean on)
	{
		Ambience.Switches switches = new Ambience.Switches();
		switches.snow = on;
		switches.wisps = on;
		switches.pollen = on;
		switches.embers = on;
		switches.glints = on;
		switches.ash = on;
		switches.butterflies = on;
		switches.swampLife = on;
		switches.dust = on;
		switches.breath = on;
		return switches;
	}

	/** Every switch for scenery on or off. */
	private static Scenery.Switches scenery(boolean on)
	{
		Scenery.Switches switches = new Scenery.Switches();
		switches.leaves = on;
		switches.deadTrees = on;
		switches.smoke = on;
		switches.mist = on;
		switches.spores = on;
		switches.torchDust = on;
		return switches;
	}

	/** Tiles in a square around you. */
	private static List<double[]> tiles(int side)
	{
		List<double[]> tiles = new ArrayList<>();
		for (int x = 0; x < side; x++)
		{
			for (int y = 0; y < side; y++)
			{
				tiles.add(new double[]
				{
					SPOT + (x - side / 2.0) * Ground.TILE_SIZE, SPOT + (y - side / 2.0) * Ground.TILE_SIZE
				});
			}
		}
		return tiles;
	}

	/** A place with this much snow, sand and grass, and these tiles of water, lava, swamp and roof. */
	private static Ambience place(double snow, double sand, double grass, int water, int lava, int swamp, int roof)
	{
		Ambience ambience = new Ambience();
		ambience.set(snow, sand, grass, tiles(water), tiles(lava));
		ambience.setIndoorsAndSwamp(roof > 0 ? 1 : 0, tiles(roof), tiles(swamp));
		return ambience;
	}

	/** How many things there are after watching for a while without anything moving or ending. */
	private static int added(HdWorld world, Consumer<HdWorld> frame)
	{
		for (int i = 0; i < WATCH_FRAMES; i++)
		{
			frame.accept(world);
		}
		return Peek.count(world.getField());
	}

	/** How many things the air of a place adds with every switch on or off, at a density. */
	private static int airAdds(Ambience ambience, boolean on, double amount)
	{
		return added(world(ImmersiveWorldConfig.Quality.HIGH, ambience),
			world -> world.air(ambience, air(on), SPOT, SPOT, FRAME_SECONDS, amount));
	}

	/** Each kind of place fills up when its switches are on and stays empty when they're off. */
	@Test
	public void airFollowsItsSwitches()
	{
		Ambience[] places =
		{
			place(1, 0, 0, 0, 0, 0, 0), place(0, 1, 0, 0, 0, 0, 0), place(0, 0, 1, 0, 0, 0, 0),
			place(0, 0, 0, 8, 0, 0, 0), place(0, 0, 0, 0, 6, 0, 0), place(0, 0, 0, 0, 0, 8, 0),
			place(0, 0, 0, 0, 0, 0, 5)
		};
		for (int i = 0; i < places.length; i++)
		{
			assertTrue("place " + i, airAdds(places[i], true, 1) > 0);
			assertEquals("place " + i, 0, airAdds(places[i], false, 1));
			assertEquals("place " + i + " with a density of 0", 0, airAdds(places[i], true, 0));
		}
		assertEquals("an ordinary street stays empty", 0, airAdds(place(0, 0, 0, 0, 0, 0, 0), true, 1));
		assertEquals("a beach has no blowing sand, as in the original look", 0,
			sandOnly(place(0, 1, 0, 8, 0, 0, 0)));
	}

	/** How many things only the sand switch adds. */
	private static int sandOnly(Ambience ambience)
	{
		Ambience.Switches sand = air(false);
		sand.wisps = true;
		return added(world(ImmersiveWorldConfig.Quality.HIGH, ambience),
			world -> world.air(ambience, sand, SPOT, SPOT, FRAME_SECONDS, 1));
	}

	/** Twice the density adds about twice as much, and a wider range more still. */
	@Test
	public void densityAndRangeCount()
	{
		int usual = airAdds(place(1, 0, 0, 0, 0, 0, 0), true, 0.5);
		int dense = airAdds(place(1, 0, 0, 0, 0, 0, 0), true, 1);
		assertEquals(2, dense / (double) usual, 0.2);
		Ambience wide = place(1, 0, 0, 0, 0, 0, 0);
		wide.setRange(1.5);
		assertTrue(airAdds(wide, true, 0.5) > usual * 1.5);
	}

	/** Leaves room for steps and rain, and never goes over the quality's limit. */
	@Test
	public void staysWithinTheQualitysLimit()
	{
		Ambience snowy = place(1, 0, 0, 0, 0, 0, 0);
		for (ImmersiveWorldConfig.Quality quality : ImmersiveWorldConfig.Quality.values())
		{
			HdWorld world = world(quality, snowy);
			int most = added(world, w -> w.air(snowy, air(true), SPOT, SPOT, FRAME_SECONDS, 20));
			assertTrue(most <= quality.limit * Ambience.AMBIENT_SHARE + snowy.perFrame() * 2);
			assertTrue("there's still room for your steps", world.getField().roomIn(1) > quality.limit / 5);
		}
	}

	/** Low quality leaves out the pools of light, and only those. */
	@Test
	public void lowQualityHasNoLights()
	{
		Scenery place = sceneryOf(Scenery.Source.FIRE, "Fire", 195);
		Scenery.Switches smoke = scenery(false);
		smoke.smoke = true;
		int[] usual = new int[2];
		int[] onlyLight = new int[2];
		ImmersiveWorldConfig.Quality[] qualities =
		{
			ImmersiveWorldConfig.Quality.LOW, ImmersiveWorldConfig.Quality.HIGH
		};
		for (int i = 0; i < qualities.length; i++)
		{
			usual[i] = added(world(qualities[i], new Ambience()),
				world -> world.scenery(place, smoke, FRAME_SECONDS, 1));
			onlyLight[i] = added(world(qualities[i], new Ambience()),
				world -> world.scenery(place, smoke, FRAME_SECONDS, 0));
		}
		assertTrue(usual[0] > 0 && usual[0] < usual[1]);
		assertEquals("no light on Low", 0, onlyLight[0]);
		assertEquals("one light otherwise", 1, onlyLight[1]);
	}

	/** Scenery with one spot, surveyed for the HD look. */
	private static Scenery sceneryOf(Scenery.Source source, String name, double top)
	{
		Scenery scenery = new Scenery(null);
		scenery.setHdLook(true);
		List<Scenery.Spot> spots = new ArrayList<>();
		spots.add(new Scenery.Spot(source, SPOT, SPOT, top, 0, 0, Detail.of(source, name, null, top)));
		scenery.set(spots);
		return scenery;
	}

	/** Every kind of scenery follows its switch, and a survey from the original look adds nothing. */
	@Test
	public void sceneryFollowsItsSwitches()
	{
		for (Scenery.Source source : Scenery.Source.values())
		{
			if (source == Scenery.Source.NONE)
			{
				continue;
			}
			Scenery place = sceneryOf(source, "Tree", 250);
			assertTrue(source.name(), sceneryAdds(place, true) > 0);
			assertEquals(source.name(), 0, sceneryAdds(place, false));
			Scenery old = new Scenery(null);
			old.set(Collections.singletonList(new Scenery.Spot(source, SPOT, SPOT, 250, 0, 0)));
			assertEquals(source.name(), 0, sceneryAdds(old, true));
		}
	}

	/** How many things scenery adds with every switch on or off. */
	private static int sceneryAdds(Scenery place, boolean on)
	{
		return added(world(ImmersiveWorldConfig.Quality.HIGH, new Ambience()),
			world -> world.scenery(place, scenery(on), FRAME_SECONDS, 1));
	}

	/** Trees are picked by how much they drop. */
	@Test
	public void leafyTreesArePickedMore()
	{
		List<Scenery.Spot> trees = new ArrayList<>();
		double plenty = 0;
		for (String name : new String[]
		{
			"Pine tree", "Palm tree", "Oak tree"
		})
		{
			Detail detail = Detail.of(Scenery.Source.TREE, name, null, 300);
			trees.add(new Scenery.Spot(Scenery.Source.TREE, SPOT, SPOT, 300, 0, 0, detail));
			plenty += detail.look.plenty();
		}
		assertTrue(TreeLook.OAK.plenty() > TreeLook.PINE.plenty() && TreeLook.PINE.plenty() > TreeLook.PALM.plenty());
		assertSame(trees.get(0), HdWorld.leafiest(trees, 0));
		assertSame(trees.get(0), HdWorld.leafiest(trees, TreeLook.PINE.plenty() - EXACT_MATCH));
		assertSame(trees.get(1), HdWorld.leafiest(trees, TreeLook.PINE.plenty()));
		assertSame(trees.get(2), HdWorld.leafiest(trees, plenty - EXACT_MATCH));
		assertSame("rounding can't fall off the end", trees.get(2), HdWorld.leafiest(trees, plenty));
	}

	/** Every ground that shows steps has its own look, and lava has none. */
	@Test
	public void groundsMatch()
	{
		for (Surface.Kind kind : Surface.Kind.values())
		{
			Steps.Ground ground = HdWorld.groundOf(kind);
			if (ground == null)
			{
				assertTrue(kind.name(), kind == Surface.Kind.LAVA || kind == Surface.Kind.NONE);
			}
			else
			{
				assertEquals(kind.name(), ground.name());
			}
		}
		assertNull(HdWorld.groundOf(Surface.Kind.LAVA));
	}

	/** Steps puff and print as their settings say; on wood only running shows. */
	@Test
	public void stepsFollowTheirSettings()
	{
		assertTrue(stepAdds(Surface.Kind.GRASS, false, true) > 0);
		assertEquals(0, stepAdds(Surface.Kind.GRASS, false, false));
		assertEquals(0, stepAdds(Surface.Kind.LAVA, true, true));
		assertEquals(0, stepAdds(Surface.Kind.WOOD, false, true));
		assertTrue(stepAdds(Surface.Kind.WOOD, true, true) > 0);
		HdWorld world = world(ImmersiveWorldConfig.Quality.HIGH, new Ambience());
		world.foot(Surface.Kind.SNOW, step(false), 1, 10, false);
		assertEquals("only a print", 0, Peek.count(world.getField()));
		assertFalse(world.isEmpty());
	}

	/** How many things one step adds. */
	private static int stepAdds(Surface.Kind kind, boolean running, boolean puffs)
	{
		HdWorld world = world(ImmersiveWorldConfig.Quality.HIGH, new Ambience());
		world.foot(kind, step(running), 1, 0, puffs);
		return Peek.count(world.getField());
	}

	/** A step on your spot, heading east. */
	private static Walker.Step step(boolean running)
	{
		return new Walker.Step(Walker.Type.STEP, SPOT, SPOT, 0, true, running);
	}

	/** Life underground needs both a cave and its switch, and fish need a pool. */
	@Test
	public void cavesFollowTheirSwitch()
	{
		assertTrue(cavesAdd(true, true) > 0);
		assertEquals(0, cavesAdd(true, false));
		assertEquals(0, cavesAdd(false, true));
	}

	/** How many things a cave, or a field above ground, adds. */
	private static int cavesAdd(boolean below, boolean on)
	{
		Caves caves = new Caves();
		caves.setUnderground(below);
		caves.survey(tiles(3));
		Ambience ambience = new Ambience();
		return added(world(ImmersiveWorldConfig.Quality.HIGH, ambience),
			world -> world.caves(caves, on, ambience, SPOT, SPOT, FRAME_SECONDS, 1));
	}

	/** In the HD look the original engine adds only the fish that swim under the surface. */
	@Test
	public void onlySwimmersStayInTheOriginalEngine()
	{
		Caves caves = new Caves();
		caves.setUnderground(true);
		caves.survey(tiles(3));
		Particles particles = new Particles(7);
		Ambience ambience = new Ambience();
		for (int i = 0; i < WATCH_FRAMES * 10; i++)
		{
			caves.swimmers(particles, true, ambience, SPOT, SPOT, FRAME_SECONDS, 1);
		}
		assertFalse(particles.getLive().isEmpty());
		for (Particles.Particle particle : particles.getLive())
		{
			assertEquals(Particles.Kind.SWIMMER, particle.kind);
		}
		Particles above = new Particles(7);
		caves.setUnderground(false);
		for (int i = 0; i < WATCH_FRAMES * 10; i++)
		{
			caves.swimmers(above, true, ambience, SPOT, SPOT, FRAME_SECONDS, 1);
		}
		assertTrue("a pond above ground has none", above.getLive().isEmpty());
	}

	/** Rain goes to the HD look when it's asked for and to the original engine when it isn't. */
	@Test
	public void rainGoesToOneLook()
	{
		Ambience open = new Ambience();
		HdWorld world = world(ImmersiveWorldConfig.Quality.HIGH, open);
		Particles particles = new Particles(7);
		Weather weather = new Weather();
		weather.plan(Weather.Sky.RAIN);
		for (int i = 0; i < 20; i++)
		{
			weather.frame(particles, world, open, (x, y) -> true, SPOT, SPOT, FRAME_SECONDS, 1);
			world.rainMist(weather, open, SPOT, SPOT, FRAME_SECONDS, 1);
			world.update(FRAME_SECONDS);
		}
		assertTrue(particles.getLive().isEmpty());
		assertTrue(Peek.count(world.getField()) > 50);
		world.clear();
		weather.frame(particles, null, open, (x, y) -> true, SPOT, SPOT, FRAME_SECONDS, 1);
		assertTrue(world.isEmpty());
		assertFalse(particles.getLive().isEmpty());
	}

	/** Breath shows in the cold only, once every few seconds. */
	@Test
	public void breathNeedsTheCold()
	{
		assertTrue(breathAdds(place(1, 0, 0, 0, 0, 0, 0), true) > 0);
		assertEquals(0, breathAdds(place(1, 0, 0, 0, 0, 0, 0), false));
		assertEquals(0, breathAdds(place(0, 0, 1, 0, 0, 0, 0), true));
	}

	/** The most puffs of breath there are at once. */
	private static int breathAdds(Ambience ambience, boolean on)
	{
		HdWorld world = world(ImmersiveWorldConfig.Quality.HIGH, ambience);
		int most = 0;
		for (int i = 0; i < WATCH_FRAMES; i++)
		{
			world.breath(ambience, air(on), SPOT, SPOT, 200, 0, FRAME_SECONDS, 1);
			world.update(FRAME_SECONDS);
			most = Math.max(most, Peek.count(world.getField()));
		}
		return most;
	}

	/** Clearing leaves nothing. */
	@Test
	public void clearLeavesNothing()
	{
		HdWorld world = world(ImmersiveWorldConfig.Quality.HIGH, new Ambience());
		world.arrive(Surface.Kind.SNOW, SPOT, SPOT, 1);
		world.foot(Surface.Kind.SNOW, step(true), 1, 10, true);
		world.shore(SPOT, SPOT);
		assertFalse(world.isEmpty());
		world.clear();
		assertTrue(world.isEmpty());
		world.update(FRAME_SECONDS);
		assertTrue(world.isEmpty());
	}

	/** Level water in a square this far to each side of a spot east of the fountain's middle. */
	private static Water.Level square(double reach, double height)
	{
		double low = OFF_CENTRE - reach;
		double high = OFF_CENTRE + reach;
		List<double[]> pieces = new ArrayList<>();
		pieces.add(new double[]
		{
			low, -reach, height, high, -reach, height, high, reach, height
		});
		pieces.add(new double[]
		{
			low, -reach, height, high, reach, height, low, reach, height
		});
		return new Water.Level(pieces);
	}

	/** Mist, glints and drops all start on a fountain's own water, and drops end there, with rings where they land. */
	@Test
	public void fountainsKeepToTheirWater()
	{
		Scenery.Spot fountain = new Scenery.Spot(Scenery.Source.FOUNTAIN, SPOT, SPOT, 900, 0, 0,
			Detail.of(Scenery.Source.FOUNTAIN, "Fountain", null, 900));
		fountain.water = new Water(Arrays.asList(square(10, 140), square(40, 76), square(90, 10)));
		Scenery place = new Scenery(null);
		place.set(Collections.singletonList(fountain));
		HdWorld world = world(ImmersiveWorldConfig.Quality.HIGH, new Ambience());
		added(world, now -> now.scenery(place, scenery(true), FRAME_SECONDS, 1));
		Set<Long> starts = new HashSet<>();
		for (String kind : Arrays.asList("Smoke", "Glint", "Spill"))
		{
			List<double[]> places = Peek.places(world.getField(), kind);
			assertFalse(kind, places.isEmpty());
			for (double[] at : places)
			{
				long height = Math.round("Spill".equals(kind) ? at[2] - 2 : at[2]);
				assertTrue(kind + " at " + height, height == 140 || height == 76 || height == 10);
				assertOnWater(kind, at, height == 140 ? 10 : height == 76 ? 40 : 90);
				starts.add("Spill".equals(kind) ? height : 0);
			}
		}
		assertTrue("both falls run", starts.contains(140L) && starts.contains(76L));
		int landed = 0;
		for (double time = 0; time < 1.5; time += FRAME_SECONDS)
		{
			world.getField().update(FRAME_SECONDS);
			for (double[] ring : Peek.places(world.getField(), "Ring"))
			{
				landed++;
				assertOnWater("ring", ring, Math.round(ring[2]) == 76 ? 40 : 90);
				assertTrue("clear of the bowl it fell from", Math.round(ring[2]) == 76
					|| Math.hypot(ring[0] - SPOT - OFF_CENTRE, ring[1] - SPOT) > 40);
			}
		}
		assertTrue(landed > 0);
	}

	/** Fails unless a place is within this reach of the water's middle, give or take what a drop moves in a frame. */
	private static void assertOnWater(String kind, double[] at, double reach)
	{
		assertEquals(kind, SPOT + OFF_CENTRE, at[0], reach + FRAME_DRIFT);
		assertEquals(kind, SPOT, at[1], reach + FRAME_DRIFT);
	}
}
