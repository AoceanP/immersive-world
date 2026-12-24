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
import static org.junit.Assert.assertTrue;
import com.immersiveworld.hd.TreeLook;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.runelite.api.Animation;
import net.runelite.api.DynamicObject;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import org.junit.Test;

/** Tests for fountains, fireplaces and pines, which share their names with others that look nothing like them. */
public class ObjectFixesTest
{
	private static final int FACE_COUNT = 100;
	private static final short BLOOD_RED = hsl(0, 6, 40);
	private static final short WATER_BLUE = hsl(35, 4, 60);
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

	/** A fountain's water going up and down doesn't move where its spray starts. */
	@Test
	public void fountainsKeepTheirHeight()
	{
		Scenery scenery = new Scenery(null);
		Renderable fountain = showing(model(0, BLOOD_RED, 50, WATER_BLUE, GREY_STONE));
		height = 238;
		assertEquals(238, scenery.steadyTop(3641, fountain), 0);
		for (int now : Arrays.asList(220, 231, 237, 223))
		{
			height = now;
			assertEquals(238, scenery.steadyTop(3641, fountain), 0);
		}
		height = 372;
		assertEquals("each fountain has its own", 372, scenery.steadyTop(39162, fountain), 0);
		scenery.clear();
		height = 220;
		assertEquals(220, scenery.steadyTop(3641, fountain), 0);
		scenery.steadyTop(5, null);
		height = 0;
		scenery.steadyTop(5, showing(null));
		height = 100;
		assertEquals("a guess isn't remembered", 100, scenery.steadyTop(5, fountain), 0);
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
