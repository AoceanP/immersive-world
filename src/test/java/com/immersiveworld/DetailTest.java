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
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.immersiveworld.hd.TreeLook;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.Renderable;
import org.junit.Test;

/** Checks what the HD look reads from a piece of scenery's name and shape, and the pine fix. */
public class DetailTest
{
	private static final double EXACT_MATCH = 1e-6;
	/** A pine's height, and one of a broken stump. */
	private static final double PINE_HEIGHT = 400;
	private static final double STUMP_HEIGHT = 60;

	/** Each kind of tree drops its own leaf. */
	@Test
	public void treesDropTheirOwnLeaf()
	{
		assertEquals(TreeLook.OAK, Detail.lookOf("oak tree", false));
		assertEquals(TreeLook.WILLOW, Detail.lookOf("willow tree", false));
		assertEquals(TreeLook.MAPLE, Detail.lookOf("maple tree", false));
		assertEquals(TreeLook.YEW, Detail.lookOf("yew tree", false));
		assertEquals(TreeLook.MAGIC, Detail.lookOf("magic tree", false));
		assertEquals(TreeLook.MAGIC, Detail.lookOf("crystal tree", false));
		assertEquals(TreeLook.TREE, Detail.lookOf("tree", false));
		assertEquals(TreeLook.TREE, Detail.lookOf("teak tree", false));
		assertEquals(TreeLook.TREE, Detail.lookOf("apple tree", false));
	}

	/** Trees with needles drop needles, with snow only when their model has some or they're from the arctic. */
	@Test
	public void needlesFallFromPines()
	{
		for (String name : new String[]
		{
			"pine tree", "pine", "evergreen tree", "cypress tree", "mature juniper tree", "wintumber tree"
		})
		{
			assertEquals(name, TreeLook.PINE, Detail.lookOf(name, false));
			assertEquals(name, TreeLook.SNOWY_PINE, Detail.lookOf(name, true));
		}
		assertEquals(TreeLook.SNOWY_PINE, Detail.lookOf("arctic pine tree", false));
		assertEquals("snow doesn't make an oak a pine", TreeLook.OAK, Detail.lookOf("oak tree", true));
	}

	/** Palms drop fronds and coconuts; bananas and other tropical trees only fronds. */
	@Test
	public void frondsFallFromPalms()
	{
		assertEquals(TreeLook.PALM, Detail.lookOf("palm tree", false));
		assertEquals(TreeLook.PALM, Detail.lookOf("jungle palm", false));
		assertEquals(TreeLook.PALM, Detail.lookOf("tropical palm", false));
		assertEquals(TreeLook.TROPICAL, Detail.lookOf("banana tree", false));
		assertEquals(TreeLook.TROPICAL, Detail.lookOf("tropical tree", false));
	}

	/** A tree is as wide as its leaves, not as what it grows in, and never outside its limits. */
	@Test
	public void treesAreAsWideAsTheirLeaves()
	{
		Detail patch = Detail.of(Scenery.Source.TREE, "Oak tree", Fakes.shape(180, 0, 0, 90, 300, 0, 0, 350, 70), 350);
		assertEquals(90, patch.wide, EXACT_MATCH);
		Detail thin = Detail.of(Scenery.Source.TREE, "Tree", Fakes.shape(5, 300, 0), 300);
		assertEquals(Detail.SMALLEST_WIDTH, thin.wide, EXACT_MATCH);
		Detail huge = Detail.of(Scenery.Source.TREE, "Tree", Fakes.shape(900, 300, 0), 300);
		assertEquals(Detail.LARGEST_WIDTH, huge.wide, EXACT_MATCH);
		assertEquals(Detail.USUAL_WIDTH, Detail.of(Scenery.Source.TREE, "Tree", null, 300).wide, EXACT_MATCH);
	}

	/** Fires burn where each kind's flame is, and torches are smaller. */
	@Test
	public void firesBurnWhereTheFlameIs()
	{
		Detail torch = Detail.of(Scenery.Source.FIRE, "Standing torch", null, 181);
		Detail camp = Detail.of(Scenery.Source.FIRE, "Fire", null, 195);
		Detail hearth = Detail.of(Scenery.Source.FIRE, "Fireplace", null, 224);
		assertTrue(torch.flame > camp.flame && camp.flame > hearth.flame);
		assertEquals(Detail.TORCH_SIZE, torch.size, EXACT_MATCH);
		assertEquals(1, camp.size, EXACT_MATCH);
		assertEquals(Detail.SMALLEST_FIRE, Detail.of(Scenery.Source.FIRE, "Fire", null, 20).size, EXACT_MATCH);
	}

	/** Water spills from a fountain's own tiers, inside its basin, and never from a waterfall. */
	@Test
	public void waterSpillsFromTheTiers()
	{
		Detail tiered = Detail.of(Scenery.Source.FOUNTAIN, "Fountain",
			Fakes.shape(128, 40, 0, 96, 160, 0, 26, 340, 0), 352);
		assertEquals(128, tiered.wide, EXACT_MATCH);
		assertEquals(96, tiered.waist, EXACT_MATCH);
		assertEquals(26, tiered.lip, EXACT_MATCH);
		assertFalse(tiered.falls);
		Detail statue = Detail.of(Scenery.Source.FOUNTAIN, "Fountain", Fakes.shape(120, 90, 0, 120, 190, 0), 199);
		assertTrue("a broad statue's lip is kept narrow", statue.lip < statue.wide / 2);
		assertTrue("a wall as wide as the basin isn't a tier", statue.waist < statue.wide * Detail.WIDE_WAIST);
		assertTrue(Detail.of(Scenery.Source.FOUNTAIN, "Waterfall", null, 264).falls);
	}

	/** A broken pine whose height the game hasn't measured yet says 1000, but isn't taken for a standing one. */
	@Test
	public void unmeasuredPinesAreMeasured()
	{
		double broken = Scenery.topOf(Scenery.Source.TREE,
			Fakes.standing(Fakes.shape(20, 0, 0, 10, STUMP_HEIGHT, 0), Scenery.UNMEASURED_HEIGHT));
		assertEquals(STUMP_HEIGHT, broken, EXACT_MATCH);
		assertEquals(Scenery.Source.NONE, Scenery.pineOf(Scenery.Source.TREE, broken));
		double living = Scenery.topOf(Scenery.Source.TREE,
			Fakes.standing(Fakes.shape(20, 0, 0, 10, PINE_HEIGHT, 0), Scenery.UNMEASURED_HEIGHT));
		assertEquals(PINE_HEIGHT, living, EXACT_MATCH);
		assertEquals(Scenery.Source.TREE, Scenery.pineOf(Scenery.Source.TREE, living));
		assertEquals("with nothing to measure, the usual height is used", Scenery.TREE_TOP,
			Scenery.topOf(Scenery.Source.TREE, Fakes.standing(Fakes.shape(), Scenery.UNMEASURED_HEIGHT)), EXACT_MATCH);
		assertEquals("a height the game did measure still counts", PINE_HEIGHT,
			Scenery.topOf(Scenery.Source.TREE, Fakes.standing(Fakes.shape(20, 0, 0, 10, STUMP_HEIGHT, 0),
				(int) PINE_HEIGHT)), EXACT_MATCH);
		assertEquals("one that reports nothing is measured too", STUMP_HEIGHT,
			Scenery.topOf(Scenery.Source.FUNGUS, Fakes.standing(Fakes.shape(20, 0, 0, 10, STUMP_HEIGHT, 0), 0)),
			EXACT_MATCH);
	}

	/** Each object is measured once, until its name or height changes. One that isn't loaded yet is tried again. */
	@Test
	public void objectsAreMeasuredOnce()
	{
		Scenery scenery = new Scenery(Fakes.fake(Client.class, Map.of()));
		int id = 1;
		String name = "Oak tree";
		Renderable narrow = Fakes.standing(Fakes.shape(60, PINE_HEIGHT, 0, 0, 0, 0), (int) PINE_HEIGHT);
		Renderable broad = Fakes.standing(Fakes.shape(150, PINE_HEIGHT, 0, 0, 0, 0), (int) PINE_HEIGHT);
		Detail unloaded = scenery.detailFor(id, Scenery.Source.TREE, name, null, PINE_HEIGHT);
		assertEquals(Detail.USUAL_WIDTH, unloaded.wide, EXACT_MATCH);
		Detail first = scenery.detailFor(id, Scenery.Source.TREE, name, narrow, PINE_HEIGHT);
		assertEquals(60, first.wide, EXACT_MATCH);
		assertSame(first, scenery.detailFor(id, Scenery.Source.TREE, name, broad, PINE_HEIGHT));
		assertEquals("grown taller", 150,
			scenery.detailFor(id, Scenery.Source.TREE, name, broad, PINE_HEIGHT + 1).wide, EXACT_MATCH);
		assertEquals("now a willow", TreeLook.WILLOW,
			scenery.detailFor(id, Scenery.Source.TREE, "Willow tree", broad, PINE_HEIGHT + 1).look);
	}

	/** The HD look finds groves named just "Pine" or "Palm", but not pots, stumps or anything else. */
	@Test
	public void pinesAndPalmsAreFoundByName()
	{
		assertTrue(Scenery.isPineOrPalm("Pine"));
		assertTrue(Scenery.isPineOrPalm("Palm"));
		assertTrue(Scenery.isPineOrPalm("Jungle palm"));
		for (String name : new String[]
		{
			"Potted palm", "Pineapple", "Palm stump", "Dead palm", "Pine door", "Tree", "Palm of the hand"
		})
		{
			assertFalse(name, Scenery.isPineOrPalm(name));
		}
		assertEquals("the original look still leaves them alone", Scenery.Source.NONE, Scenery.sourceOf("Palm"));
	}
}
