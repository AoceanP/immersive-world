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
import static org.junit.Assert.assertNull;
import org.junit.Test;

/**
 * WHAT: Tests for Surface: unpacking tile colours, the id and texture tables, and the colour rule.
 * FUNCTION: Packs colours with pack() and checks they unpack, then checks classify() picks the right kind and in the
 * right order, and byColour() matches the overworld rule at its edges.
 * WHY: Every effect depends on the ground being right; these pin the rule down so tuning can't break it quietly.
 * PRE: None.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class SurfaceTest
{
	/** A middle lightness, neither snow nor very dark. */
	private static final int MID_LIGHTNESS = 60;
	/** A lightness bright enough for snow. */
	private static final int BRIGHT_LIGHTNESS = 100;
	/** A dark lightness. */
	private static final int DARK_LIGHTNESS = 30;
	/** A lightness under the hue-9 grass edge (MID_GRASS_LIGHTNESS). */
	private static final int UNDER_MID_GRASS = 45;
	/** A blended underlay id with no table entry, so the colour decides. */
	private static final int BLENDED_UNDERLAY = 63;
	/** Known ids and textures from the tables. */
	private static final int GRASS_UNDERLAY = 7;
	private static final int SAND_UNDERLAY = 129;
	private static final int WATER_OVERLAY = 6;
	private static final int SNOW_OVERLAY = 30;
	private static final int PATH_OVERLAY = 36;
	private static final int COBBLE_OVERLAY = 117;
	private static final int PLANK_OVERLAY = 5;
	private static final int CARPET_OVERLAY = 13;
	private static final int WATER_TEXTURE = 1;
	private static final int LAVA_TEXTURE = 31;
	/** An overlay id no table knows. */
	private static final int UNKNOWN_OVERLAY = 9999;
	/** A blue hue. */
	private static final int BLUE_HUE = 42;
	/** A strong saturation. */
	private static final int STRONG_SATURATION = 5;

	/**
	 * WHAT: Colours unpack to the hue, saturation and lightness they were packed from.
	 * FUNCTION: Packs a middle mix and the largest of each, then unpacks.
	 * WHY: The masks and shifts must match the game's layout exactly.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void coloursUnpack()
	{
		int hsl = pack(Surface.GRASS_HUE, STRONG_SATURATION, MID_LIGHTNESS);
		assertEquals(Surface.GRASS_HUE, Surface.hue(hsl));
		assertEquals(STRONG_SATURATION, Surface.saturation(hsl));
		assertEquals(MID_LIGHTNESS, Surface.lightness(hsl));
		int top = pack(Surface.HUE_MASK, Surface.SATURATION_MASK, Surface.LIGHTNESS_MASK);
		assertEquals(Surface.HUE_MASK, Surface.hue(top));
		assertEquals(Surface.SATURATION_MASK, Surface.saturation(top));
		assertEquals(Surface.LIGHTNESS_MASK, Surface.lightness(top));
	}

	/**
	 * WHAT: Known textures and ids win, in the order texture, overlay, underlay.
	 * FUNCTION: Checks water and lava textures beat any id, overlays beat underlays, known underlays beat colour,
	 * and carpet, empty tiles and the undrawn deck of a Fremennik ship are NONE.
	 * WHY: Exact data must never be overruled by a colour guess, and glints twinkled on the ships' decks because
	 * their floor was listed as water (World #1).
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void knownDataWinsInOrder()
	{
		int green = pack(Surface.GREEN_HUE, STRONG_SATURATION, MID_LIGHTNESS);
		assertEquals(Surface.Kind.WATER, Surface.classify(GRASS_UNDERLAY, PATH_OVERLAY, green, WATER_TEXTURE));
		assertEquals(Surface.Kind.LAVA, Surface.classify(0, 0, green, LAVA_TEXTURE));
		assertEquals(Surface.Kind.WATER, Surface.classify(GRASS_UNDERLAY, WATER_OVERLAY, green, Surface.NO_TEXTURE));
		assertEquals(Surface.Kind.SNOW, Surface.classify(GRASS_UNDERLAY, SNOW_OVERLAY, green, Surface.NO_TEXTURE));
		assertEquals(Surface.Kind.DIRT, Surface.classify(GRASS_UNDERLAY, PATH_OVERLAY, green, Surface.NO_TEXTURE));
		assertEquals(Surface.Kind.STONE, Surface.classify(0, COBBLE_OVERLAY, green, Surface.NO_TEXTURE));
		assertEquals(Surface.Kind.WOOD, Surface.classify(0, PLANK_OVERLAY, green, Surface.NO_TEXTURE));
		assertEquals(Surface.Kind.NONE, Surface.classify(0, CARPET_OVERLAY, green, Surface.NO_TEXTURE));
		int dirtColour = pack(Surface.SAND_HUE, 1, MID_LIGHTNESS);
		assertEquals(Surface.Kind.SAND, Surface.classify(SAND_UNDERLAY, 0, dirtColour, Surface.NO_TEXTURE));
		assertEquals(Surface.Kind.GRASS, Surface.classify(GRASS_UNDERLAY, UNKNOWN_OVERLAY, dirtColour,
			Surface.NO_TEXTURE));
		assertEquals(Surface.Kind.NONE, Surface.classify(0, 0, green, Surface.NO_TEXTURE));
		assertEquals(Surface.Kind.NONE, Surface.classify(0, Surface.UNDRAWN_OVERLAY, Surface.HIDDEN_COLOUR,
			Surface.NO_TEXTURE));
		assertEquals(Surface.Kind.NONE, Surface.classify(BLENDED_UNDERLAY, 0, Surface.HIDDEN_COLOUR,
			Surface.NO_TEXTURE));
	}

	/**
	 * WHAT: Blended ground is read by colour.
	 * FUNCTION: Checks grass, sand, dirt and snow colours on an underlay with no table entry.
	 * WHY: Most natural ground is blended, so this is where most footsteps land.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void blendedGroundUsesColour()
	{
		assertEquals(Surface.Kind.GRASS, blended(pack(Surface.GREEN_HUE, STRONG_SATURATION, MID_LIGHTNESS)));
		assertEquals(Surface.Kind.SAND, blended(pack(Surface.SAND_HUE, Surface.SAND_SATURATION_LOW,
			Surface.SAND_LIGHTNESS)));
		assertEquals(Surface.Kind.DIRT, blended(pack(Surface.SAND_HUE, Surface.SAND_SATURATION_LOW, DARK_LIGHTNESS)));
		assertEquals(Surface.Kind.SNOW, blended(pack(0, 0, BRIGHT_LIGHTNESS)));
		assertEquals(Surface.Kind.DIRT, blended(pack(0, 0, MID_LIGHTNESS)));
		assertEquals(Surface.Kind.NONE, blended(pack(BLUE_HUE, STRONG_SATURATION, MID_LIGHTNESS)));
	}

	/**
	 * WHAT: The grass rule's edges match the overworld rule.
	 * FUNCTION: Checks hue 9 at saturation 2, at 3 either side of the lightness edge, and dark; hue 11 at
	 * saturation 1; and rich hue 8 either side of its lightness edge.
	 * WHY: These edges decide grass from dirt across most of the map.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void grassEdges()
	{
		assertEquals(true, Surface.isGrass(Surface.GRASS_HUE, Surface.SOFT_SATURATION, MID_LIGHTNESS));
		assertEquals(true, Surface.isGrass(Surface.GRASS_HUE, Surface.MID_SATURATION, Surface.MID_GRASS_LIGHTNESS));
		assertEquals(false, Surface.isGrass(Surface.GRASS_HUE, Surface.MID_SATURATION, UNDER_MID_GRASS));
		assertEquals(true, Surface.isGrass(Surface.GRASS_HUE, Surface.MID_SATURATION, Surface.DARK_GRASS_LIGHTNESS));
		assertEquals(true, Surface.isGrass(Surface.PALE_GRASS_HUE, Surface.GREY_SATURATION, MID_LIGHTNESS));
		assertEquals(true, Surface.isGrass(Surface.SAND_HUE, Surface.RICH_SATURATION, Surface.RICH_LIGHTNESS));
		assertEquals(false, Surface.isGrass(Surface.SAND_HUE, Surface.RICH_SATURATION, Surface.RICH_LIGHTNESS - 1));
	}

	/**
	 * WHAT: ::surface names are found by label, ignoring case.
	 * FUNCTION: Looks up "sand", "SNOW", an unknown word and null.
	 * WHY: A typo should list the names, not log a wrong sample.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void namesAreFound()
	{
		assertEquals(Surface.Kind.SAND, Surface.Kind.named("sand"));
		assertEquals(Surface.Kind.SNOW, Surface.Kind.named("SNOW"));
		assertNull(Surface.Kind.named("marsh"));
		assertNull(Surface.Kind.named(null));
	}

	/**
	 * WHAT: Classifies a colour on a blended underlay.
	 * FUNCTION: classify() with BLENDED_UNDERLAY, no overlay and no texture.
	 * WHY: Keeps the colour tests short.
	 * PRE: hsl is a packed colour.
	 * POST: Nothing changes.
	 * RETURN: the kind
	 * THROWS: Nothing.
	 */
	private static Surface.Kind blended(int hsl)
	{
		return Surface.classify(BLENDED_UNDERLAY, Surface.NO_FLOOR, hsl, Surface.NO_TEXTURE);
	}

	/**
	 * WHAT: Packs a colour the way the game does.
	 * FUNCTION: Hue in the top 6 bits, saturation in the next 3, lightness in the low 7.
	 * WHY: Lets the tests write colours as readable parts.
	 * PRE: hue 0 to 63, saturation 0 to 7, lightness 0 to 127.
	 * POST: Nothing changes.
	 * RETURN: the packed colour
	 * THROWS: Nothing.
	 */
	private static int pack(int hue, int saturation, int lightness)
	{
		return (hue << Surface.HUE_SHIFT) | (saturation << Surface.SATURATION_SHIFT) | lightness;
	}

	/**
	 * WHAT: Every sea texture Sailing added counts as water.
	 * FUNCTION: Classifies the first, a middle and the last of the range and the edge-of-map sea over grass, then the id
	 * just past the range, which stays grass.
	 * WHY: Open, deep, stormy and icy seas all need their glints, not just the old still water.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void sailingSeasAreWater()
	{
		int green = pack(Surface.GREEN_HUE, STRONG_SATURATION, MID_LIGHTNESS);
		int middle = (Surface.OCEAN_TEXTURE_FIRST + Surface.OCEAN_TEXTURE_LAST) / 2;
		assertEquals(Surface.Kind.WATER, Surface.classify(GRASS_UNDERLAY, 0, green, Surface.OCEAN_TEXTURE_FIRST));
		assertEquals(Surface.Kind.WATER, Surface.classify(GRASS_UNDERLAY, 0, green, middle));
		assertEquals(Surface.Kind.WATER, Surface.classify(GRASS_UNDERLAY, 0, green, Surface.OCEAN_TEXTURE_LAST));
		assertEquals(Surface.Kind.WATER, Surface.classify(GRASS_UNDERLAY, 0, green, Surface.OCEAN_EDGE_TEXTURE));
		int pastSeas = Surface.OCEAN_TEXTURE_LAST + 1;
		assertEquals(Surface.Kind.GRASS, Surface.classify(GRASS_UNDERLAY, 0, green, pastSeas));
	}

	/**
	 * WHAT: Snow and ice in newer cold areas count as snow.
	 * FUNCTION: Classifies the Stranglewood's snow overlay and the first, a middle and the last of Amoxliatl's ice
	 * overlays over a grey dirt colour, then the id just past the ice, which stays dirt.
	 * WHY: Footsteps stayed dirt-coloured around Vardorvis and in Amoxliatl's lair (reported on Discord).
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void newerColdAreasAreSnow()
	{
		int grey = pack(0, 0, MID_LIGHTNESS);
		int middle = (Surface.ICE_OVERLAY_FIRST + Surface.ICE_OVERLAY_LAST) / 2;
		assertEquals(Surface.Kind.SNOW, Surface.classify(BLENDED_UNDERLAY, Surface.STRANGLEWOOD_SNOW_OVERLAY, grey,
			Surface.NO_TEXTURE));
		assertEquals(Surface.Kind.SNOW, Surface.classify(BLENDED_UNDERLAY, Surface.ICE_OVERLAY_FIRST, grey,
			Surface.NO_TEXTURE));
		assertEquals(Surface.Kind.SNOW, Surface.classify(BLENDED_UNDERLAY, middle, grey, Surface.NO_TEXTURE));
		assertEquals(Surface.Kind.SNOW, Surface.classify(BLENDED_UNDERLAY, Surface.ICE_OVERLAY_LAST, grey,
			Surface.NO_TEXTURE));
		int pastIce = Surface.ICE_OVERLAY_LAST + 1;
		assertEquals(Surface.Kind.DIRT, Surface.classify(BLENDED_UNDERLAY, pastIce, grey, Surface.NO_TEXTURE));
	}
}
