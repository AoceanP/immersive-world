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
import static org.junit.Assert.assertTrue;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.runelite.api.Renderable;
import org.junit.Test;

/**
 * WHAT: Tests for Scenery: naming objects, leaf colours, heights, the spot cap and what each source gives off.
 * FUNCTION: Checks sourceOf() on real object names, then sets spots by hand and runs spawn() for a few seconds,
 * counting particle kinds.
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
			"Dead tree", "Tree stump", "Tree patch", "Unlit torch", "Fire altar", "Firewood", "Rocks", "", null
		};
		for (String tree : trees)
		{
			assertEquals(tree, Scenery.Source.TREE, Scenery.sourceOf(tree));
		}
		for (String fire : fires)
		{
			assertEquals(fire, Scenery.Source.FIRE, Scenery.sourceOf(fire));
		}
		assertEquals(Scenery.Source.FOUNTAIN, Scenery.sourceOf("Fountain"));
		assertEquals(Scenery.Source.FOUNTAIN, Scenery.sourceOf("Waterfall"));
		for (String still : quiet)
		{
			assertEquals(String.valueOf(still), Scenery.Source.NONE, Scenery.sourceOf(still));
		}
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
	 * FUNCTION: Sets twice MAX_SPOTS trees and one fire, counts, then checks clear() empties the lists.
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
	}

	/**
	 * WHAT: Trees drop leaves, fires smoke and spark, fountains mist and spatter, and switches turn each off.
	 * FUNCTION: Runs one source at a time for FRAME_COUNT frames and checks the kinds seen, then runs each source
	 * again with every switch off.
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
		Scenery.Switches off = new Scenery.Switches();
		assertTrue(run(Scenery.Source.TREE, off).isEmpty());
		assertTrue(run(Scenery.Source.FIRE, off).isEmpty());
		assertTrue(run(Scenery.Source.FOUNTAIN, off).isEmpty());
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
	 * FUNCTION: Sets the spot, then spawns and updates each frame, noting every kind alive along the way.
	 * WHY: Shared by the tests.
	 * PRE: source isn't NONE.
	 * POST: Nothing changes.
	 * RETURN: every particle kind seen during the run
	 * THROWS: Nothing.
	 */
	private static Set<Particles.Kind> run(Scenery.Source source, Scenery.Switches on)
	{
		Scenery scenery = new Scenery(null);
		List<Scenery.Spot> spots = new ArrayList<>();
		spots.add(spot(source));
		scenery.set(spots);
		Particles particles = new Particles(DICE_SEED);
		Set<Particles.Kind> seen = EnumSet.noneOf(Particles.Kind.class);
		for (int i = 0; i < FRAME_COUNT; i++)
		{
			scenery.spawn(particles, on, FRAME_SECONDS, NORMAL_SIZE);
			particles.getLive().forEach(p -> seen.add(p.kind));
			particles.update(FRAME_SECONDS);
		}
		return seen;
	}

	/**
	 * WHAT: One spot of a source at SPOT_PLACE.
	 * FUNCTION: Builds a Spot with the source's default top and the everyday leaf colours.
	 * WHY: Keeps the tests short.
	 * PRE: source isn't NONE.
	 * POST: Nothing changes.
	 * RETURN: the spot
	 * THROWS: Nothing.
	 */
	private static Scenery.Spot spot(Scenery.Source source)
	{
		return new Scenery.Spot(source, SPOT_PLACE, SPOT_PLACE, Scenery.topOf(source, null), Scenery.GREEN_LEAF,
			Scenery.YELLOW_LEAF);
	}

	/**
	 * WHAT: Every scenery switch on.
	 * FUNCTION: Builds Switches with all three true.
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
		on.smoke = true;
		on.mist = true;
		return on;
	}
}
