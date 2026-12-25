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
import com.immersiveworld.hd.TreeLook;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;
import net.runelite.api.Animation;
import net.runelite.api.DynamicObject;
import net.runelite.api.Model;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Renderable;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;

/** Tests for fountains, fireplaces and pines, which share their names with others that look nothing like them. */
public class ObjectFixesTest
{
	private static final int FACE_COUNT = 100;
	private static final short BLOOD_RED = hsl(0, 6, 40);
	private static final short WATER_BLUE = hsl(35, 4, 60);
	private static final short PALE_BLUE = hsl(36, 1, 90);
	private static final short GREY_STONE = hsl(0, 0, 40);
	private static final short BROWN_BARK = hsl(5, 3, 40);
	private static final short NEEDLE_GREEN = hsl(13, 4, 40);

	/** The height the fake fountain reports now. */
	private int height;

	/** One of the game's colours. */
	private static short hsl(int hue, int saturation, int lightness)
	{
		return (short) (hue << Surface.HUE_SHIFT | saturation << Surface.SATURATION_SHIFT | lightness);
	}

	/** A model with this many faces of one colour, this many of another, and the rest of a third. */
	private static Model model(int first, short firstColour, int second, short secondColour, short rest)
	{
		short[] colours = new short[FACE_COUNT];
		Arrays.fill(colours, rest);
		Arrays.fill(colours, 0, first, firstColour);
		Arrays.fill(colours, first, first + second, secondColour);
		Map<String, Object> answers = new HashMap<>();
		answers.put("getUnlitFaceColors", colours);
		answers.put("getFaceCount", FACE_COUNT);
		// Its water is in two pools, a small one at 257 and a wide one at 85, as on Aldarin.
		float[] across = new float[FACE_COUNT * 3];
		float[] along = new float[FACE_COUNT * 3];
		float[] up = new float[FACE_COUNT * 3];
		int[][] corners = new int[3][FACE_COUNT];
		for (int i = 0; i < across.length; i++)
		{
			boolean high = i / 3 % 2 == 0;
			across[i] = (high ? 19 : 108) * (i % 3 == 0 ? -1 : 1);
			along[i] = i % 3 != 2 ? 0 : i / 3 % 4 < 2 ? 15 : -15;
			up[i] = high ? -257 : -85;
			corners[i % 3][i / 3] = i;
		}
		answers.put("getVerticesX", across);
		answers.put("getVerticesZ", along);
		answers.put("getVerticesY", up);
		answers.put("getVerticesCount", across.length);
		answers.put("getFaceIndices1", corners[0]);
		answers.put("getFaceIndices2", corners[1]);
		answers.put("getFaceIndices3", corners[2]);
		return Fakes.fake(Model.class, answers);
	}

	/** Something in the scene showing this model, as tall as height says when asked. */
	private Renderable showing(Model model)
	{
		Map<String, Object> answers = new HashMap<>();
		answers.put("getModel", model);
		answers.put("getModelHeight", (Supplier<Object>) () -> height);
		return Fakes.fake(Renderable.class, answers);
	}

	/** The fountains, waterfalls and other spots that these objects give, surveyed one after another. */
	private static List<Scenery.Spot> survey(Scenery scenery, int turn, Renderable... objects)
	{
		List<Scenery.Spot> spots = new ArrayList<>();
		for (Renderable object : objects)
		{
			scenery.add(7143, new LocalPoint(1000, 1000), object, turn, spots);
		}
		return spots;
	}

	/** Scenery in a game where every object has this name. */
	private static Scenery named(String name)
	{
		Object object = Fakes.fake(ObjectComposition.class, Map.of("getName", name));
		return new Scenery(Fakes.client(Map.of("getObjectDefinition", object)));
	}

	/** A fountain is read from its model, whatever height it reports, and gives nothing without water or a model. */
	@Test
	public void fountainsAreReadFromTheirModel()
	{
		Model wet = model(0, BLOOD_RED, 50, WATER_BLUE, GREY_STONE);
		for (int says : Arrays.asList(883, 220, 0, 1000, 372))
		{
			height = says;
			Water water = survey(named("Fountain"), 0, showing(wet)).get(0).water;
			assertEquals(1, water.falls.size());
			assertEquals("whatever it says", 257, water.falls.get(0)[0].height, 0);
			assertEquals(85, water.falls.get(0)[1].height, 0);
		}
		assertEquals("a still one is its own model", 1, survey(named("Fountain"), 0, wet).size());
		assertEquals("pale water counts when there's no other", 1,
			survey(named("Fountain"), 0, model(0, BLOOD_RED, 50, PALE_BLUE, GREY_STONE)).size());
		Model curtain = model(0, BLOOD_RED, 50, WATER_BLUE, GREY_STONE);
		Arrays.fill(curtain.getVerticesZ(), 0);
		assertEquals("upright water is no pool", 0, survey(named("Fountain"), 0, curtain).size());
		Model dry = model(0, BLOOD_RED, 0, WATER_BLUE, GREY_STONE);
		assertEquals(0, survey(named("Fountain"), 0, dry, showing(dry), showing(null), null).size());
		Scenery.Spot waterfall = survey(named("Waterfall"), 0, wet).get(0);
		assertNull("the river behind one isn't its water", waterfall.water);
		assertEquals(1000, waterfall.x, 0);
	}

	/** Water that fades out for a moment, before or after a good look at it, doesn't move the spray. */
	@Test
	public void fadedWaterIsNotKept()
	{
		Model whole = model(0, BLOOD_RED, 50, WATER_BLUE, GREY_STONE);
		Model faded = model(0, BLOOD_RED, 8, WATER_BLUE, GREY_STONE);
		List<Scenery.Spot> spots = survey(named("Fountain"), 0, faded, whole, faded);
		assertTrue(spots.get(0).water.area < spots.get(1).water.area);
		assertSame("the best look is kept", spots.get(1).water, spots.get(2).water);
		Scenery scenery = named("Fountain");
		survey(scenery, 0, whole);
		scenery.clear();
		assertTrue("until the next loading screen",
			survey(scenery, 0, faded).get(0).water.area < spots.get(1).water.area);
	}

	/** Water placed diagonally is turned as the game draws it, and each place is read by itself. */
	@Test
	public void waterTurnsWithItsFountain()
	{
		Model model = model(0, BLOOD_RED, 50, WATER_BLUE, GREY_STONE);
		for (int i = 0; i < model.getVerticesX().length; i++)
		{
			model.getVerticesX()[i] += 100;
		}
		Water.Level straight = Water.of(model, 0).levels.get(0);
		assertEquals(100, straight.middleX, 1);
		assertEquals(0, straight.middleY, 1);
		Water.Level quarter = Water.of(model, 512).levels.get(0);
		assertEquals(0, quarter.middleX, 1);
		assertEquals(-100, quarter.middleY, 1);
		Scenery scenery = named("Fountain");
		List<Scenery.Spot> spots = new ArrayList<>();
		for (int again = 0; again < 2; again++)
		{
			scenery.add(7143, new LocalPoint(1000, 1000), model, 0, spots);
			scenery.add(7143, new LocalPoint(2000, 1000), model, 512, spots);
		}
		assertEquals(100, spots.get(2).water.levels.get(0).middleX, 1);
		assertEquals(0, spots.get(3).water.levels.get(0).middleX, 1);
	}

	/** Drops leave sloped water and land in a pool to one side of it, never starting in the air, as in Varrock. */
	@Test
	public void dropsStayOnTheWater()
	{
		List<double[]> spout = new ArrayList<>();
		List<double[]> pool = new ArrayList<>();
		for (int i = 0; i < 4; i++)
		{
			// The spout slopes up from 60 at x 50 to 76 at x 54.
			spout.add(new double[]
			{
				50, -2 + i, 60, 54, -2 + i, 76, 54, 2 + i, 76
			});
			pool.add(new double[]
			{
				40, -60 + i * 30, 10, 120, -60 + i * 30, 10, 80, -30 + i * 30, 10
			});
		}
		Water water = new Water(Arrays.asList(new Water.Level(spout), new Water.Level(pool)));
		Random dice = new Random(7);
		int landed = 0;
		int pooled = 0;
		for (int i = 0; i < 500; i++)
		{
			double[] drop = water.drop(true, dice::nextDouble);
			if (drop != null)
			{
				landed++;
				assertEquals("starts on the slope", 60 + (drop[0] - 50) * 4, drop[2], 0.001);
				assertTrue("lands in the pool", drop[3] >= 40 && drop[3] <= 120 && drop[4] >= -60 && drop[4] <= 60);
				assertEquals(10, drop[5], 0.001);
			}
			pooled += water.spot(dice::nextDouble)[2] < 11 ? 1 : 0;
		}
		assertTrue(landed > 450);
		assertTrue("mist and glints keep to the pool, not the spout", pooled > 450);
		pool.forEach(piece -> piece[2] = piece[5] = piece[8] = 110);
		Water upsideDown = new Water(Arrays.asList(new Water.Level(pool), new Water.Level(spout)));
		assertTrue("never into narrower water", upsideDown.falls.isEmpty());
		assertNull(upsideDown.drop(true, dice::nextDouble));
		Water.Level jets = new Water.Level(Collections.singletonList(new double[]
		{
			-200, 0, 0, 200, 0, 0, 0, 2, 0
		}));
		assertEquals("wider will do when none is bigger", 1,
			new Water(Arrays.asList(new Water.Level(pool), jets)).falls.size());
		List<Water.Level> alike = new ArrayList<>();
		for (int up : Arrays.asList(110, 60, 10))
		{
			List<double[]> copy = new ArrayList<>();
			pool.forEach(piece -> copy.add(piece.clone()));
			copy.forEach(piece -> piece[2] = piece[5] = piece[8] = up);
			alike.add(new Water.Level(copy));
		}
		Water three = new Water(alike);
		int middle = 0;
		for (int i = 0; i < 500; i++)
		{
			middle += Math.abs(three.spot(dice::nextDouble)[2] - 60) < 1 ? 1 : 0;
		}
		assertEquals("levels as big as each other get as much", 167, middle, 50);
	}

	/** The original look's mist and droplets start on the water too, but around the middle of a waterfall. */
	@Test
	public void originalMistStartsOnTheWater()
	{
		Model wet = model(0, BLOOD_RED, 50, WATER_BLUE, GREY_STONE);
		Scenery.Spot fountain = survey(named("Fountain"), 0, wet).get(0);
		Scenery.Spot waterfall = survey(named("Waterfall"), 0, wet).get(0);
		Particles particles = new Particles(5);
		for (int i = 0; i < 200; i++)
		{
			double[] start = fountain.start(particles);
			double reach = Math.abs(start[2] - 257) < 1 ? 19 : 108;
			assertTrue("on one of its pools", reach == 19 || Math.abs(start[2] - 85) < 1);
			assertEquals(1000, start[0], reach);
			assertEquals(1000, start[1], 15);
			assertEquals(257 * Scenery.MIST_HEIGHT, waterfall.start(particles)[2], 0.001);
		}
	}

	/** Trees whose bark is as green as leaves drop nothing, and firs called "Tree" drop needles. */
	@Test
	public void oddTreesAreKnown()
	{
		Scenery scenery = new Scenery(null);
		Model green = SceneryTest.leafyModel();
		assertEquals(Scenery.Source.TREE, scenery.sourceFor("Tree", 1276, green));
		assertEquals("a bare trunk", Scenery.Source.NONE, scenery.sourceFor("Tree", 4053, green));
		assertEquals("a pink plant", Scenery.Source.NONE, scenery.sourceFor("Tropical tree", 57812, green));
		assertEquals(TreeLook.PINE, detail(3879, "Tree"));
		assertEquals(TreeLook.PINE, detail(48353, "Strangled Tree"));
		assertEquals(TreeLook.TREE, detail(57518, "Tropical tree"));
	}

	/** A tree that changes, as in a farm patch, goes by what it shows now, not by the patch. */
	@Test
	public void changingTreesGoByWhatTheyShow()
	{
		Map<String, Object> shown = new HashMap<>(Map.of("getName", "Tree", "getId", 46328));
		Map<String, Object> patch = Map.of("getName", "Patch", "getId", 46434, "getImpostorIds", new int[1],
			"getImpostor", Fakes.fake(ObjectComposition.class, shown));
		Scenery scenery = new Scenery(Fakes.client(Map.of("getObjectDefinition",
			Fakes.fake(ObjectComposition.class, patch))));
		scenery.setHdLook(true);
		List<Scenery.Spot> spots = new ArrayList<>();
		LocalPoint here = new LocalPoint(64, 64, -1);
		scenery.add(46434, here, SceneryTest.leafyModel(), 0, spots);
		assertEquals(TreeLook.PINE, spots.get(0).detail.look);
		shown.put("getId", 4053);
		scenery.add(46434, here, SceneryTest.leafyModel(), 0, spots);
		assertEquals("now it's bare", 1, spots.size());
	}

	/** What a tree drops. */
	private static TreeLook detail(int id, String name)
	{
		return new Scenery(null).detailFor(id, Scenery.Source.TREE, name, null, 300).look;
	}

	/** Blood is told from water by the model, and red flowers beside a waterfall don't count. */
	@Test
	public void bloodIsTold()
	{
		assertTrue(Scenery.runsRed(model(40, BLOOD_RED, 0, WATER_BLUE, GREY_STONE)));
		assertTrue(Scenery.runsRed(model(3, BLOOD_RED, 0, WATER_BLUE, GREY_STONE)));
		assertFalse(Scenery.runsRed(model(0, BLOOD_RED, 60, WATER_BLUE, GREY_STONE)));
		assertFalse(Scenery.runsRed(model(16, BLOOD_RED, 16, WATER_BLUE, GREY_STONE)));
		assertFalse(Scenery.runsRed(model(0, BLOOD_RED, 0, WATER_BLUE, GREY_STONE)));
		Scenery scenery = new Scenery(null);
		assertFalse("not loaded yet", scenery.isBlood(39162, showing(null)));
		assertTrue(scenery.isBlood(39162, showing(model(40, BLOOD_RED, 0, WATER_BLUE, GREY_STONE))));
		assertTrue("remembered", scenery.isBlood(39162, null));
	}

	/** Broken and dry fountains, and rocks beside waterfalls, have no water. */
	@Test
	public void dryFountainsAreDry()
	{
		for (String name : Arrays.asList("Broken Fountain", "Waterfall (dry)", "Waterfall rocks"))
		{
			assertEquals(name, Scenery.Source.NONE, Scenery.sourceOf(name));
		}
		for (String name : Arrays.asList("Fountain", "Waterfall", "Ancient fountainhead", "Fountain of Heroes"))
		{
			assertEquals(name, Scenery.Source.FOUNTAIN, Scenery.sourceOf(name));
		}
	}

	/** Two fountains with a plain name are dry or frozen. */
	@Test
	public void namelessDryFountains()
	{
		Scenery scenery = new Scenery(null);
		assertEquals(Scenery.Source.NONE, scenery.sourceFor("Fountain", 10437, null));
		assertEquals(Scenery.Source.NONE, scenery.sourceFor("Fountain", 11007, null));
		assertEquals(Scenery.Source.FOUNTAIN, scenery.sourceFor("Fountain", 10436, null));
	}

	/** Only a fireplace with moving flames smokes; other fires are left as they were. */
	@Test
	public void coldFireplacesDontSmoke()
	{
		Scenery scenery = new Scenery(null);
		Map<String, Object> flames = new HashMap<>();
		Renderable cold = Fakes.fake(DynamicObject.class, flames);
		flames.put("getAnimation", Fakes.fake(Animation.class, new HashMap<>()));
		assertEquals(Scenery.Source.FIRE, scenery.sourceFor("Fireplace", 1, cold));
		flames.clear();
		assertEquals(Scenery.Source.NONE, scenery.sourceFor("Fireplace", 1, cold));
		assertEquals(Scenery.Source.NONE, scenery.sourceFor("Fireplace", 1, showing(null)));
		assertEquals(Scenery.Source.NONE, scenery.sourceFor("Fireplace", 1, null));
		assertEquals(Scenery.Source.FIRE, scenery.sourceFor("Fire", 2, showing(null)));
		assertEquals(Scenery.Source.FIRE, scenery.sourceFor("Wall torch", 3, null));
	}

	/** Every kind of tree with needles is checked for them, not only the ones named "Pine tree". */
	@Test
	public void bareNeedleTreesDropNothing()
	{
		Scenery scenery = new Scenery(null);
		height = 500;
		int id = 1;
		for (String name : Arrays.asList("Stonepine tree", "Pine tree", "Evergreen tree", "Cypress Tree"))
		{
			Renderable bare = showing(model(0, NEEDLE_GREEN, 0, NEEDLE_GREEN, BROWN_BARK));
			Renderable green = showing(model(20, NEEDLE_GREEN, 0, NEEDLE_GREEN, BROWN_BARK));
			assertEquals(name, Scenery.Source.NONE, scenery.sourceFor(name, id++, bare));
			assertEquals(name, Scenery.Source.TREE, scenery.sourceFor(name, id++, green));
		}
		assertTrue("needles fall in ones and twos", TreeLook.PINE.plenty() < 2);
	}
}
