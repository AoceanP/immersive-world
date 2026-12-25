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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import org.junit.Test;

/**
 * WHAT: Tests for Scenery: naming objects, telling bare trees by shape, leaf colours, heights, the spot cap and what
 * each source gives off.
 * FUNCTION: Checks sourceOf() on real object names and shapeOf() on made-up models, then sets spots by hand and
 * runs spawn() for a few seconds, counting particle kinds.
 * WHY: Every tree, fire and fountain in the game goes through these names; a bad match would put smoke on a rock.
 * PRE: None.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class SceneryTest
{
	/** The dice seed. */
	private static final long DICE_SEED = 5;
	/** How tall a full pine and a broken pine stump stand by the Chasm of Fire, in local units. */
	private static final int TALL_PINE = 890;
	private static final int PINE_STUMP = 80;
	/** One frame, in seconds. */
	private static final double FRAME_SECONDS = 0.02;
	/** Three seconds of frames. */
	private static final int FRAME_COUNT = 150;
	/** A life long enough to outlast every test, in seconds. */
	private static final double LONG_LIFE = 1000;
	/** Where the spots stand, in local units. */
	private static final double SPOT_PLACE = 6400;
	/** The Particle density at 100%. */
	private static final double NORMAL_SIZE = 1;
	/** A model height taller than any object, in local units. */
	private static final int HUGE_MODEL = 5000;
	/** Twenty seconds of frames, long enough for a dead tree's slowest effect. */
	private static final int HAUNT_FRAME_COUNT = 1000;
	/** Unlit colours in the game's HSL: brown bark, grey bark, green leaves, blue-green leaves and snow. */
	private static final short BROWN_BARK = hsl(5, 3, 40);
	private static final short GREY_BARK = hsl(0, 0, 20);
	private static final short LEAF_GREEN = hsl(13, 4, 50);
	private static final short HIGH_HUE_LEAF = hsl(40, 4, 50);
	private static final short SNOW_WHITE = hsl(0, 0, 100);
	/** Colours just either side of the leaf and snow lines: saturation 1 and 2, lightness 79 and 80. */
	private static final short GREEN_TOO_GREY = hsl(Scenery.LEAF_HUE, Scenery.LEAF_SATURATION - 1, 50);
	private static final short GREEN_JUST_LEAF = hsl(Scenery.LEAF_HUE, Scenery.LEAF_SATURATION, 50);
	private static final short GREY_TOO_DARK = hsl(0, 0, Scenery.SNOW_LIGHTNESS - 1);
	private static final short GREY_JUST_SNOW = hsl(0, 0, Scenery.SNOW_LIGHTNESS);
	/** A hue just below the leaf line, with a leaf's saturation. */
	private static final short HUE_TOO_LOW = hsl(Scenery.LEAF_HUE - 1, Scenery.LEAF_SATURATION, 50);
	/** How many faces each made-up tree has, and how many of them are its canopy or snow. */
	private static final int TREE_FACES = 20;
	private static final int CANOPY_FACES = 4;
	/** A hundred faces, so a count of them is a percentage. */
	private static final int HUNDRED_FACES = 100;
	/** Canopies just either side of LEAFY_SHARE and SNOW_SHARE, out of HUNDRED_FACES. */
	private static final int JUST_LEAFY = 10;
	private static final int NOT_LEAFY = 9;
	private static final int JUST_SNOWY = 15;
	private static final int NOT_SNOWY = 14;
	/** A face count larger than the model's colour lists. */
	private static final int TOO_MANY_FACES = 50;
	/** Transparencies: fully see-through, and half. */
	private static final byte SEE_THROUGH = (byte) 255;
	private static final byte HALF_CLEAR = (byte) 128;
	/** The lowest texture id. */
	private static final short FIRST_TEXTURE = 0;
	/** Two object ids for the shape cache. */
	private static final int FIRST_ID = 1;
	private static final int SECOND_ID = 2;
	/** Frames that build a dead tree's mist timer to just under one puff, and a few more after. */
	private static final int ALMOST_A_PUFF = 120;
	private static final int A_FEW_FRAMES = 20;
	/** A leaf texture id, and the id of a face with no texture. */
	private static final short LEAF_TEXTURE = 15;
	private static final short NO_TEXTURE = -1;
	/** Where hue and saturation sit in the game's 16-bit HSL. */
	private static final int HUE_SHIFT = 10;
	private static final int SATURATION_SHIFT = 7;
	/** The third colour of a face the game doesn't draw. */
	private static final int HIDDEN_FACE = -2;

	/**
	 * WHAT: Real object names get the right source.
	 * FUNCTION: Checks trees, fires, fountains, and the look-alikes that must stay NONE.
	 * WHY: Names are the only thing telling a tree from a rock.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void namesFindTheirSource()
	{
		String[] trees =
		{
			"Tree", "Oak tree", "Willow", "Maple tree", "Yew", "Magic tree", "Teak tree"
		};
		String[] fires =
		{
			"Fire", "Campfire", "Brazier", "Wall torch", "Fireplace"
		};
		String[] quiet =
		{
			"Dead Redwood tree", "Tree stump", "Tree patch", "Unlit torch", "Fire altar", "Firewood", "Rocks", "", null
		};
		for (String tree : trees)
		{
			assertEquals(tree, Scenery.Source.TREE, Scenery.sourceOf(tree));
		}
		for (String fire : fires)
		{
			assertEquals(fire, Scenery.Source.FIRE, Scenery.sourceOf(fire));
		}
		assertEquals(Scenery.Source.DEAD_TREE, Scenery.sourceOf("Dead tree"));
		assertEquals(Scenery.Source.DEAD_TREE, Scenery.sourceOf("Dying tree"));
		assertEquals(Scenery.Source.FOUNTAIN, Scenery.sourceOf("Fountain"));
		assertEquals(Scenery.Source.FOUNTAIN, Scenery.sourceOf("Waterfall"));
		for (String still : quiet)
		{
			assertEquals(String.valueOf(still), Scenery.Source.NONE, Scenery.sourceOf(still));
		}
	}

	/**
	 * WHAT: A tree's model tells a living tree from a bare one.
	 * FUNCTION: Builds bark-only models (brown, and grey) and checks they're DEAD_TREE; adds a textured canopy or
	 * green faces and checks they're TREE; hides the green faces and checks it's bare again; adds snow and checks
	 * it's NONE; and checks a missing model counts as a TREE.
	 * WHY: The Wilderness's bare trees are named just "Tree", so only their shape shows they're dead.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void bareTreesAreFoundByShape()
	{
		assertSame(Scenery.Source.DEAD_TREE, Scenery.shapeOf(tree(BROWN_BARK, BROWN_BARK).model()));
		assertSame(Scenery.Source.DEAD_TREE, Scenery.shapeOf(tree(GREY_BARK, GREY_BARK).model()));
		assertSame(Scenery.Source.TREE, Scenery.shapeOf(tree(BROWN_BARK, BROWN_BARK).textured(LEAF_TEXTURE).model()));
		assertSame(Scenery.Source.TREE, Scenery.shapeOf(tree(BROWN_BARK, LEAF_GREEN).model()));
		assertSame(Scenery.Source.TREE, Scenery.shapeOf(tree(BROWN_BARK, HIGH_HUE_LEAF).model()));
		assertSame(Scenery.Source.DEAD_TREE, Scenery.shapeOf(tree(BROWN_BARK, LEAF_GREEN).hidden().model()));
		assertSame(Scenery.Source.NONE, Scenery.shapeOf(tree(GREY_BARK, SNOW_WHITE).model()));
		assertSame(Scenery.Source.TREE, Scenery.shapeOf(null));
	}

	/**
	 * WHAT: Only a standing pine with needles drops leaves.
	 * FUNCTION: Checks leafyOf() for a tall pine with needles, one just tall enough, a low stump with ferns, and bare
	 * and snowy trunks, which give off nothing at all.
	 * WHY: Leaves fell from the bare pine trunks by the Chasm of Fire (World #1).
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void barePinesGiveOffNothing()
	{
		assertSame(Scenery.Source.TREE, Scenery.leafyOf("Pine tree", Scenery.Source.TREE, TALL_PINE));
		assertSame(Scenery.Source.TREE, Scenery.leafyOf("Pine tree", Scenery.Source.TREE, Scenery.STANDING_TREE));
		assertSame(Scenery.Source.NONE, Scenery.leafyOf("Pine tree", Scenery.Source.TREE, PINE_STUMP));
		assertSame(Scenery.Source.NONE, Scenery.leafyOf("Pine tree", Scenery.Source.DEAD_TREE, TALL_PINE));
		assertSame(Scenery.Source.NONE, Scenery.leafyOf("Pine tree", Scenery.Source.NONE, TALL_PINE));
	}

	/**
	 * WHAT: Trees that share a name are told apart by their shape.
	 * FUNCTION: Asks sourceFor() about living, bare and cut trees of several names, one with ferns at its foot and one
	 * that can't be read.
	 * WHY: The game gives bare trunks the names of living trees, and leaves fell from them (World #6).
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void sharedNamesGoByShape()
	{
		FakeTree living = tree(BROWN_BARK, LEAF_GREEN);
		FakeTree bare = tree(BROWN_BARK, BROWN_BARK);
		assertSame(Scenery.Source.TREE, sourceOf("Pine tree", living, TALL_PINE));
		assertSame(Scenery.Source.NONE, sourceOf("Pine tree", bare, TALL_PINE));
		assertSame(Scenery.Source.NONE, sourceOf("Pine tree", living, PINE_STUMP));
		assertSame(Scenery.Source.NONE, sourceOf("Tree", bare, TALL_PINE));
		assertSame(Scenery.Source.NONE, sourceOf("Oak tree", bare, TALL_PINE));
		assertSame("red leaves", Scenery.Source.TREE, sourceOf("Maple tree", bare, TALL_PINE));
		FakeTree ferns = tree(BROWN_BARK, LEAF_GREEN);
		ferns.footFrom = TREE_FACES - CANOPY_FACES;
		assertSame("ferns at the foot aren't leaves", Scenery.Source.NONE, sourceOf("Pine tree", ferns, TALL_PINE));
		assertSame("can't be read, so nothing falls", Scenery.Source.NONE,
			new Scenery(null).sourceFor("Tree", FIRST_ID, null));
	}

	/** A still object is its own model and gives none when asked, so every still tree counted as living (World #6). */
	@Test
	public void stillAndMovingTreesAreReadAlike()
	{
		Model bare = tree(BROWN_BARK, BROWN_BARK).model();
		Model leafy = tree(BROWN_BARK, LEAF_GREEN).model();
		assertSame(null, bare.getModel());
		for (String name : List.of("Tree", "Pine tree", "Oak tree"))
		{
			for (Renderable shown : List.of(bare, Fakes.standing(bare, 883)))
			{
				assertSame(name, Scenery.Source.NONE, new Scenery(null).sourceFor(name, FIRST_ID, shown));
			}
			for (Renderable shown : List.of(leafy, Fakes.standing(leafy, 20)))
			{
				assertSame(name, Scenery.Source.TREE, new Scenery(null).sourceFor(name, FIRST_ID, shown));
			}
		}
	}

	/**
	 * WHAT: What a tree of a name, shape and height gives off.
	 * FUNCTION: Asks a new Scenery's sourceFor(), so nothing is remembered from another tree.
	 * WHY: Used for every tree in sharedNamesGoByShape().
	 * PRE: tree isn't null.
	 * POST: Nothing changes.
	 * RETURN: the source
	 * THROWS: Nothing.
	 */
	private static Scenery.Source sourceOf(String name, FakeTree tree, int height)
	{
		return new Scenery(null).sourceFor(name, FIRST_ID, standing(tree, height));
	}

	/**
	 * WHAT: The leaf and snow lines sit exactly where they're set.
	 * FUNCTION: Checks each side of LEAFY_SHARE, SNOW_SHARE, LEAF_SATURATION, LEAF_HUE and SNOW_LIGHTNESS, that
	 * texture id 0 counts, that see-through faces don't, and that a face count past the colour lists is safe.
	 * WHY: The lines were read off the game's own models; a slip would haunt living trees or leave dead ones green.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void shapeLinesHoldOnBothSides()
	{
		assertSame(Scenery.Source.TREE, shape(HUNDRED_FACES, JUST_LEAFY, BROWN_BARK, LEAF_GREEN));
		assertSame(Scenery.Source.DEAD_TREE, shape(HUNDRED_FACES, NOT_LEAFY, BROWN_BARK, LEAF_GREEN));
		assertSame(Scenery.Source.NONE, shape(HUNDRED_FACES, JUST_SNOWY, GREY_BARK, SNOW_WHITE));
		assertSame(Scenery.Source.DEAD_TREE, shape(HUNDRED_FACES, NOT_SNOWY, GREY_BARK, SNOW_WHITE));
		assertSame(Scenery.Source.DEAD_TREE, shape(TREE_FACES, CANOPY_FACES, BROWN_BARK, GREEN_TOO_GREY));
		assertSame(Scenery.Source.TREE, shape(TREE_FACES, CANOPY_FACES, BROWN_BARK, GREEN_JUST_LEAF));
		assertSame(Scenery.Source.DEAD_TREE, shape(TREE_FACES, CANOPY_FACES, BROWN_BARK, HUE_TOO_LOW));
		assertSame(Scenery.Source.DEAD_TREE, shape(TREE_FACES, CANOPY_FACES, GREY_BARK, GREY_TOO_DARK));
		assertSame(Scenery.Source.NONE, shape(TREE_FACES, CANOPY_FACES, GREY_BARK, GREY_JUST_SNOW));
		assertSame(Scenery.Source.TREE,
			Scenery.shapeOf(tree(BROWN_BARK, BROWN_BARK).textured(FIRST_TEXTURE).model()));
		assertSame(Scenery.Source.DEAD_TREE,
			Scenery.shapeOf(tree(BROWN_BARK, LEAF_GREEN).clear(SEE_THROUGH).model()));
		assertSame(Scenery.Source.TREE, Scenery.shapeOf(tree(BROWN_BARK, LEAF_GREEN).clear(HALF_CLEAR).model()));
		FakeTree oversized = tree(BROWN_BARK, LEAF_GREEN);
		oversized.faceCount = TOO_MANY_FACES;
		assertSame(Scenery.Source.TREE, Scenery.shapeOf(oversized.model()));
	}

	/**
	 * WHAT: Without unlit colours, the lit ones stand in.
	 * FUNCTION: Drops a model's unlit colours and checks its lit ones still tell leaves from bark, that snow isn't
	 * looked for, and that a model with neither counts as a TREE.
	 * WHY: The game keeps unlit colours only for a GPU plugin; CPU players need bare trees found too.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void litColoursStandIn()
	{
		assertSame(Scenery.Source.TREE, Scenery.shapeOf(tree(BROWN_BARK, LEAF_GREEN).litOnly().model()));
		assertSame(Scenery.Source.TREE, Scenery.shapeOf(tree(BROWN_BARK, HIGH_HUE_LEAF).litOnly().model()));
		assertSame(Scenery.Source.DEAD_TREE, Scenery.shapeOf(tree(BROWN_BARK, BROWN_BARK).litOnly().model()));
		assertSame(Scenery.Source.DEAD_TREE, Scenery.shapeOf(tree(GREY_BARK, SNOW_WHITE).litOnly().model()));
		FakeTree blank = tree(BROWN_BARK, BROWN_BARK).litOnly();
		blank.lit = null;
		assertSame(Scenery.Source.TREE, Scenery.shapeOf(blank.model()));
	}

	/**
	 * WHAT: A tree's shape is read once, but only once there's something to read.
	 * FUNCTION: Asks shapeFor() about an object with no model, then one with no colours, and checks each gives nothing
	 * and is read again later; then checks a good read sticks until the id shows a model with other faces.
	 * WHY: Trees load in over a few ticks, and the GPU plugin may be turned on later; an early guess mustn't stick.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void shapesAreReadOnceLoaded()
	{
		Scenery scenery = new Scenery(null);
		assertSame(null, scenery.shapeFor(FIRST_ID, null));
		assertSame(Scenery.Source.DEAD_TREE, scenery.shapeFor(FIRST_ID, holding(tree(BROWN_BARK, BROWN_BARK))));
		assertSame(Scenery.Source.DEAD_TREE, scenery.shapeFor(FIRST_ID, holding(tree(BROWN_BARK, LEAF_GREEN))));
		FakeTree grown = new FakeTree(TREE_FACES * 2, CANOPY_FACES * 2, BROWN_BARK, LEAF_GREEN);
		assertSame(Scenery.Source.TREE, scenery.shapeFor(FIRST_ID, holding(grown)));
		FakeTree blank = tree(BROWN_BARK, BROWN_BARK).litOnly();
		blank.lit = null;
		assertSame(null, scenery.shapeFor(SECOND_ID, holding(blank)));
		assertSame(Scenery.Source.DEAD_TREE, scenery.shapeFor(SECOND_ID, holding(tree(BROWN_BARK, BROWN_BARK))));
	}

	/**
	 * WHAT: Each tree drops its own colour of leaf.
	 * FUNCTION: Checks maples, willows and an everyday tree.
	 * WHY: A maple shedding green leaves would look wrong.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void treesHaveTheirOwnLeaves()
	{
		int[] maple =
		{
			Scenery.MAPLE_LEAF, Scenery.MAPLE_GOLD
		};
		int[] everyday =
		{
			Scenery.GREEN_LEAF, Scenery.YELLOW_LEAF
		};
		assertArrayEquals(maple, Scenery.leafColours("Maple tree"));
		assertEquals(Scenery.WILLOW_LEAF, Scenery.leafColours("Willow")[0]);
		assertArrayEquals(everyday, Scenery.leafColours("Oak tree"));
		assertArrayEquals(everyday, Scenery.leafColours(null));
	}

	/**
	 * WHAT: Tops fall back to each source's default and are clamped.
	 * FUNCTION: With no model, each source gets its default; a huge model is clamped to MAX_TOP.
	 * WHY: Leaves must fall from the canopy, never from the sky.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void topsAreSensible()
	{
		assertEquals(Scenery.TREE_TOP, Scenery.topOf(Scenery.Source.TREE, null), 0);
		assertEquals(Scenery.FIRE_TOP, Scenery.topOf(Scenery.Source.FIRE, null), 0);
		assertEquals(Scenery.FOUNTAIN_TOP, Scenery.topOf(Scenery.Source.FOUNTAIN, null), 0);
		assertEquals(Scenery.TREE_TOP, Scenery.topOf(Scenery.Source.DEAD_TREE, null), 0);
		Class<?>[] types =
		{
			Renderable.class
		};
		Renderable huge = (Renderable) Proxy.newProxyInstance(SceneryTest.class.getClassLoader(), types,
			(proxy, method, args) -> method.getName().equals("getModelHeight") ? HUGE_MODEL : null);
		assertEquals(Scenery.MAX_TOP, Scenery.topOf(Scenery.Source.TREE, huge), 0);
	}

	/**
	 * WHAT: Spots are sorted by source and capped.
	 * FUNCTION: Sets twice MAX_SPOTS trees and one fire, counts, then checks clear() empties the lists and a new
	 * set() replaces the dead trees.
	 * WHY: A forest mustn't make a huge list to pick from every frame.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void spotsAreSortedAndCapped()
	{
		Scenery scenery = new Scenery(null);
		List<Scenery.Spot> spots = new ArrayList<>();
		for (int i = 0; i < Scenery.MAX_SPOTS * 2; i++)
		{
			spots.add(spot(Scenery.Source.TREE));
		}
		spots.add(spot(Scenery.Source.FIRE));
		scenery.set(spots);
		assertEquals(Scenery.MAX_SPOTS, scenery.count(Scenery.Source.TREE));
		assertEquals(1, scenery.count(Scenery.Source.FIRE));
		assertEquals(0, scenery.count(Scenery.Source.FOUNTAIN));
		scenery.clear();
		assertEquals(0, scenery.count(Scenery.Source.TREE));
		List<Scenery.Spot> dead = new ArrayList<>();
		dead.add(spot(Scenery.Source.DEAD_TREE));
		scenery.set(dead);
		assertEquals(1, scenery.count(Scenery.Source.DEAD_TREE));
		scenery.set(new ArrayList<>());
		assertEquals(0, scenery.count(Scenery.Source.DEAD_TREE));
	}

	/**
	 * WHAT: Trees drop leaves, dead trees give off wisps, dry leaves and mist, fires smoke and spark, fountains mist
	 * and spatter, and switches turn each off.
	 * FUNCTION: Runs one source at a time for FRAME_COUNT frames (HAUNT_FRAME_COUNT for a dead tree, whose effects
	 * are slow) and checks the kinds seen, then runs each source again with every switch off.
	 * WHY: Each object must do its own thing, and only when asked.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void eachSourceGivesOffItsOwn()
	{
		assertEquals(EnumSet.of(Particles.Kind.LEAF), run(Scenery.Source.TREE, allOn()));
		assertEquals(EnumSet.of(Particles.Kind.SMOKE, Particles.Kind.EMBER), run(Scenery.Source.FIRE, allOn()));
		assertEquals(EnumSet.of(Particles.Kind.MIST, Particles.Kind.DROPLET), run(Scenery.Source.FOUNTAIN, allOn()));
		assertEquals(EnumSet.of(Particles.Kind.GHOSTLIGHT, Particles.Kind.LEAF, Particles.Kind.MIST),
			run(Scenery.Source.DEAD_TREE, allOn(), HAUNT_FRAME_COUNT));
		assertTrue(Particles.wanders(Particles.Kind.GHOSTLIGHT));
		Scenery.Switches off = new Scenery.Switches();
		assertTrue(run(Scenery.Source.TREE, off).isEmpty());
		assertTrue(run(Scenery.Source.DEAD_TREE, off, HAUNT_FRAME_COUNT).isEmpty());
		assertTrue(run(Scenery.Source.FIRE, off).isEmpty());
		assertTrue(run(Scenery.Source.FOUNTAIN, off).isEmpty());
		Scenery.Switches onlyDead = new Scenery.Switches();
		onlyDead.deadTrees = true;
		assertEquals(EnumSet.of(Particles.Kind.GHOSTLIGHT, Particles.Kind.LEAF, Particles.Kind.MIST),
			run(Scenery.Source.DEAD_TREE, onlyDead, HAUNT_FRAME_COUNT));
		assertTrue(run(Scenery.Source.TREE, onlyDead).isEmpty());
		Scenery.Switches onlyLeaves = new Scenery.Switches();
		onlyLeaves.leaves = true;
		assertEquals(EnumSet.of(Particles.Kind.LEAF), run(Scenery.Source.TREE, onlyLeaves));
		assertTrue(run(Scenery.Source.DEAD_TREE, onlyLeaves, HAUNT_FRAME_COUNT).isEmpty());
	}

	/**
	 * WHAT: A dead tree's leaves are dry, and clear() forgets its timers.
	 * FUNCTION: Runs a dead tree and checks every leaf is DRY_LEAF or ASH_LEAF. Then builds its mist timer to just
	 * under one puff, clears, and checks a few more frames add nothing.
	 * WHY: Green leaves under a will-o'-wisp would undo the point; a timer left over would puff early after a load.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void deadTreesShedDryLeavesAndForget()
	{
		Scenery scenery = new Scenery(null);
		List<Scenery.Spot> spots = new ArrayList<>();
		spots.add(spot(Scenery.Source.DEAD_TREE));
		scenery.set(spots);
		Particles particles = new Particles(DICE_SEED);
		Set<Integer> leafColours = new HashSet<>();
		for (int i = 0; i < HAUNT_FRAME_COUNT; i++)
		{
			scenery.spawn(particles, allOn(), FRAME_SECONDS, NORMAL_SIZE);
			particles.getLive().stream().filter(p -> p.kind == Particles.Kind.LEAF)
				.forEach(p -> leafColours.add(p.rgb));
			particles.update(FRAME_SECONDS);
		}
		assertTrue(Set.of(Scenery.DRY_LEAF, Scenery.ASH_LEAF).containsAll(leafColours));
		assertFalse(leafColours.isEmpty());
		Scenery fresh = new Scenery(null);
		fresh.set(spots);
		Particles quiet = new Particles(DICE_SEED);
		for (int i = 0; i < ALMOST_A_PUFF; i++)
		{
			fresh.spawn(quiet, allOn(), FRAME_SECONDS, NORMAL_SIZE);
		}
		assertEquals(0, quiet.getLive().size());
		fresh.clear();
		fresh.set(spots);
		for (int i = 0; i < A_FEW_FRAMES; i++)
		{
			fresh.spawn(quiet, allOn(), FRAME_SECONDS, NORMAL_SIZE);
		}
		assertEquals(0, quiet.getLive().size());
	}

	/**
	 * WHAT: Scenery stops when the screen is busy.
	 * FUNCTION: Fills the particles to Ambience.AMBIENT_LIMIT, then runs a tree and checks no leaf was added.
	 * WHY: Footsteps must always have room.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void busyScreensWait()
	{
		Particles particles = new Particles(DICE_SEED);
		for (int i = 0; i < Ambience.AMBIENT_LIMIT; i++)
		{
			particles.single(Particles.Kind.GLINT, SPOT_PLACE, SPOT_PLACE, 1, LONG_LIFE, 1, 0);
		}
		Scenery scenery = new Scenery(null);
		List<Scenery.Spot> spots = new ArrayList<>();
		spots.add(spot(Scenery.Source.TREE));
		scenery.set(spots);
		for (int i = 0; i < FRAME_COUNT; i++)
		{
			scenery.spawn(particles, allOn(), FRAME_SECONDS, NORMAL_SIZE);
		}
		assertEquals(Ambience.AMBIENT_LIMIT, particles.getLive().size());
	}

	/**
	 * WHAT: Runs one spot of a source for FRAME_COUNT frames.
	 * FUNCTION: run(source, on, FRAME_COUNT).
	 * WHY: Most sources show everything within a few seconds.
	 * PRE: source isn't NONE.
	 * POST: Nothing changes.
	 * RETURN: every particle kind seen during the run
	 * THROWS: Nothing.
	 */
	private static Set<Particles.Kind> run(Scenery.Source source, Scenery.Switches on)
	{
		return run(source, on, FRAME_COUNT);
	}

	/**
	 * WHAT: Runs one spot of a source for a number of frames.
	 * FUNCTION: Sets the spot, then spawns and updates each frame, noting every kind alive along the way.
	 * WHY: Shared by the tests.
	 * PRE: source isn't NONE; frames is 0 or more.
	 * POST: Nothing changes.
	 * RETURN: every particle kind seen during the run
	 * THROWS: Nothing.
	 */
	private static Set<Particles.Kind> run(Scenery.Source source, Scenery.Switches on, int frames)
	{
		Scenery scenery = new Scenery(null);
		List<Scenery.Spot> spots = new ArrayList<>();
		spots.add(spot(source));
		scenery.set(spots);
		Particles particles = new Particles(DICE_SEED);
		Set<Particles.Kind> seen = EnumSet.noneOf(Particles.Kind.class);
		for (int i = 0; i < frames; i++)
		{
			scenery.spawn(particles, on, FRAME_SECONDS, NORMAL_SIZE);
			particles.getLive().forEach(p -> seen.add(p.kind));
			particles.update(FRAME_SECONDS);
		}
		return seen;
	}

	/**
	 * WHAT: One spot of a source at SPOT_PLACE.
	 * FUNCTION: Builds a Spot with the source's default top and the everyday leaf colours (a dead tree's dry ones).
	 * WHY: Keeps the tests short.
	 * PRE: source isn't NONE.
	 * POST: Nothing changes.
	 * RETURN: the spot
	 * THROWS: Nothing.
	 */
	private static Scenery.Spot spot(Scenery.Source source)
	{
		boolean dead = source == Scenery.Source.DEAD_TREE;
		return new Scenery.Spot(source, SPOT_PLACE, SPOT_PLACE, Scenery.topOf(source, null),
			dead ? Scenery.DRY_LEAF : Scenery.GREEN_LEAF, dead ? Scenery.ASH_LEAF : Scenery.YELLOW_LEAF);
	}

	/**
	 * WHAT: Every scenery switch on.
	 * FUNCTION: Builds Switches with leaves, dead trees, smoke and mist on.
	 * WHY: Keeps the tests short.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the switches
	 * THROWS: Nothing.
	 */
	private static Scenery.Switches allOn()
	{
		Scenery.Switches on = new Scenery.Switches();
		on.leaves = true;
		on.deadTrees = true;
		on.smoke = true;
		on.mist = true;
		return on;
	}

	/**
	 * WHAT: A made-up tree of TREE_FACES faces, the last CANOPY_FACES in the canopy colour.
	 * FUNCTION: tree(TREE_FACES, CANOPY_FACES, bark, canopy).
	 * WHY: Most shape tests need just bark and a canopy.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the tree, ready to change further
	 * THROWS: Nothing.
	 */
	private static FakeTree tree(short bark, short canopy)
	{
		return new FakeTree(TREE_FACES, CANOPY_FACES, bark, canopy);
	}

	/**
	 * WHAT: What shapeOf() makes of a made-up tree.
	 * FUNCTION: Builds a FakeTree of faces faces, the last canopy of them in the canopy colour, and reads its shape.
	 * WHY: Keeps the threshold checks to one line each.
	 * PRE: canopy is 0 to faces.
	 * POST: Nothing changes.
	 * RETURN: the shape
	 * THROWS: Nothing.
	 */
	private static Scenery.Source shape(int faces, int canopy, short bark, short top)
	{
		return Scenery.shapeOf(new FakeTree(faces, canopy, bark, top).model());
	}

	/**
	 * WHAT: An object whose model is a made-up tree.
	 * FUNCTION: standing() as tall as TALL_PINE.
	 * WHY: Most tests don't mind how tall it is.
	 * PRE: tree isn't null.
	 * POST: Nothing changes.
	 * RETURN: the object
	 * THROWS: Nothing.
	 */
	private static Renderable holding(FakeTree tree)
	{
		return standing(tree, TALL_PINE);
	}

	/**
	 * WHAT: An object of a height whose model is a made-up tree.
	 * FUNCTION: Makes the tree that tall and gives its model, which gives null when asked for a model itself.
	 * WHY: That's what an object that stands still is in the game.
	 * PRE: tree isn't null.
	 * POST: Nothing changes.
	 * RETURN: the object
	 * THROWS: Nothing.
	 */
	private static Renderable standing(FakeTree tree, int height)
	{
		tree.height = height;
		return tree.model();
	}

	/**
	 * WHAT: A made-up tree model's face data, which tests change before building the model.
	 * FUNCTION: Holds unlit and lit colours, textures, third colours, transparencies and a face count; model()
	 * builds a Model answering with them and null to everything else, as a model with nothing set would.
	 * WHY: Lets shapeOf() and shapeFor() be tested without the game.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Not applicable.
	 */
	private static final class FakeTree
	{
		short[] unlit;
		int[] lit;
		final short[] textures;
		final int[] shown;
		byte[] transparencies;
		int faceCount;
		int height = TALL_PINE;
		// Faces from this index on lie at the foot of the tree.
		int footFrom = Integer.MAX_VALUE;
		// Which faces are the canopy: the last ones, from this index on.
		private final int canopyFrom;

		/**
		 * WHAT: Makes a tree of bark with a canopy.
		 * FUNCTION: Fills every face with the bark colour, then the last canopy faces with the canopy colour, with
		 * no textures, every face drawn and the lit colours equal to the unlit ones.
		 * WHY: Each test starts from this and changes one thing.
		 * PRE: canopy is 0 to faces.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		FakeTree(int faces, int canopy, short bark, short top)
		{
			unlit = new short[faces];
			lit = new int[faces];
			textures = new short[faces];
			shown = new int[faces];
			faceCount = faces;
			canopyFrom = faces - canopy;
			for (int face = 0; face < faces; face++)
			{
				unlit[face] = face >= canopyFrom ? top : bark;
				lit[face] = unlit[face];
				textures[face] = NO_TEXTURE;
			}
		}

		/**
		 * WHAT: Gives the canopy a texture.
		 * FUNCTION: Sets the texture id on every canopy face.
		 * WHY: The game's leaf canopies are textured.
		 * PRE: None.
		 * POST: The canopy is textured.
		 * RETURN: this tree
		 * THROWS: Nothing.
		 */
		FakeTree textured(short texture)
		{
			for (int face = canopyFrom; face < textures.length; face++)
			{
				textures[face] = texture;
			}
			return this;
		}

		/**
		 * WHAT: Hides the canopy.
		 * FUNCTION: Sets HIDDEN_FACE as the third colour of every canopy face.
		 * WHY: Faces the game doesn't draw mustn't count.
		 * PRE: None.
		 * POST: The canopy is hidden.
		 * RETURN: this tree
		 * THROWS: Nothing.
		 */
		FakeTree hidden()
		{
			for (int face = canopyFrom; face < shown.length; face++)
			{
				shown[face] = HIDDEN_FACE;
			}
			return this;
		}

		/**
		 * WHAT: Makes the canopy see-through.
		 * FUNCTION: Gives every canopy face the transparency, and every other face none.
		 * WHY: Fully see-through faces mustn't count; half see-through ones still do.
		 * PRE: None.
		 * POST: The canopy has the transparency.
		 * RETURN: this tree
		 * THROWS: Nothing.
		 */
		FakeTree clear(byte transparency)
		{
			transparencies = new byte[shown.length];
			for (int face = canopyFrom; face < transparencies.length; face++)
			{
				transparencies[face] = transparency;
			}
			return this;
		}

		/**
		 * WHAT: Drops the unlit colours.
		 * FUNCTION: Sets them to null, leaving the lit ones.
		 * WHY: The game keeps unlit colours only while a GPU plugin asks for them.
		 * PRE: None.
		 * POST: Only the lit colours are left.
		 * RETURN: this tree
		 * THROWS: Nothing.
		 */
		FakeTree litOnly()
		{
			unlit = null;
			return this;
		}

		/**
		 * WHAT: The model.
		 * FUNCTION: A Model proxy answering the face getters from the fields, as they are now, and null otherwise.
		 * WHY: shapeOf() reads only these.
		 * PRE: None.
		 * POST: Nothing changes.
		 * RETURN: the model
		 * THROWS: Nothing.
		 */
		Model model()
		{
			Class<?>[] types =
			{
				Model.class
			};
			return (Model) Proxy.newProxyInstance(SceneryTest.class.getClassLoader(), types, (proxy, method, args) ->
			{
				switch (method.getName())
				{
					case "getVerticesCount":
						return shown.length;
					case "getVerticesY":
						float[] up = new float[shown.length];
						Arrays.fill(up, -height);
						Arrays.fill(up, Math.min(footFrom, up.length), up.length, -height / 10f);
						return up;
					case "getFaceIndices1":
					case "getFaceIndices2":
					case "getFaceIndices3":
						// Each face is a single corner, as only its height matters.
						return IntStream.range(0, shown.length).toArray();
					case "getUnlitFaceColors":
						return unlit;
					case "getFaceColors1":
						return lit;
					case "getFaceTextures":
						return textures;
					case "getFaceColors3":
						return shown;
					case "getFaceTransparencies":
						return transparencies;
					case "getFaceCount":
						return faceCount;
					default:
						return null;
				}
			});
		}
	}

	/**
	 * WHAT: A colour in the game's 16-bit HSL.
	 * FUNCTION: Packs hue (0 to 63), saturation (0 to 7) and lightness (0 to 127) as hue << HUE_SHIFT |
	 * saturation << SATURATION_SHIFT | lightness.
	 * WHY: Keeps the colour constants readable.
	 * PRE: Each part is in its range.
	 * POST: Nothing changes.
	 * RETURN: the packed colour
	 * THROWS: Nothing.
	 */
	private static short hsl(int hue, int saturation, int lightness)
	{
		return (short) (hue << HUE_SHIFT | saturation << SATURATION_SHIFT | lightness);
	}

	/** A living tree's model. */
	static Model leafyModel()
	{
		return tree(BROWN_BARK, LEAF_GREEN).model();
	}
}
