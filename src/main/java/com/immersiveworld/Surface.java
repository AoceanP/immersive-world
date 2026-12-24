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

import java.awt.Color;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * WHAT: The kinds of ground you can walk on, and the rule that decides which one a tile is.
 * FUNCTION: Pure helpers with no client:
 * 1. hue(), saturation() and lightness() unpack the game's 16-bit HSL tile colours.
 * 2. classify() picks a Kind from a tile's texture, overlay id, underlay id and colour, in that order.
 * The id and texture tables come from the floor data the 117 HD plugin publishes (BSD 2-Clause), and the colour
 * rule for blended ground matches its overworld rule, which reads the same tile colour.
 * WHY: Every effect depends on the ground being right. Known ids are exact; colour is only the fallback for
 * natural ground that the ids alone can't settle (one underlay can be grass in one place and dirt in another).
 * PRE: None.
 * POST: Nothing changes; everything here is static.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class Surface
{
	/** The colour the game gives a tile corner that isn't drawn. */
	static final int HIDDEN_COLOUR = 12345678;
	/**
	 * An overlay that's blue on the minimap but never drawn. Water is laid on it as objects in the Chambers of Xeric,
	 * and decks are laid on it on Fremennik ships.
	 */
	static final int UNDRAWN_OVERLAY = 136;
	/** The texture id of a tile with no texture. */
	static final int NO_TEXTURE = -1;
	/** The texture id of murky swamp water, which is still WATER underfoot but gets fireflies and mist. */
	static final int SWAMP_TEXTURE = 25;
	/** The first of the sea textures Sailing added (open, shelf, dropoff, deep, stormy, icy and so on). */
	static final int OCEAN_TEXTURE_FIRST = 130;
	/** The last of the sea textures Sailing added. */
	static final int OCEAN_TEXTURE_LAST = 189;
	/** The near-white snow overlay of the Stranglewood (around Vardorvis) and the mountains by Tapoyauik. */
	static final int STRANGLEWOOD_SNOW_OVERLAY = 271;
	/** Amoxliatl's lair floor: dark ice (the first) and a blue-grey ice palette up to the last. */
	static final int ICE_OVERLAY_FIRST = 381;
	static final int ICE_OVERLAY_LAST = 392;
	/** The texture of the sea at the edge of the map. */
	static final int OCEAN_EDGE_TEXTURE = 208;
	/** The floor id meaning "no floor here". */
	static final int NO_FLOOR = 0;

	// How the game packs a tile colour: 6 bits of hue, 3 of saturation, 7 of lightness.
	/** Bit offset of the hue. */
	static final int HUE_SHIFT = 10;
	/** Hue mask, 0 to 63. */
	static final int HUE_MASK = 63;
	/** Bit offset of the saturation. */
	static final int SATURATION_SHIFT = 7;
	/** Saturation mask, 0 to 7. */
	static final int SATURATION_MASK = 7;
	/** Lightness mask, 0 to 127. */
	static final int LIGHTNESS_MASK = 127;

	// The blended-ground colour rule, on the game's scale. Grass sits at hue 9 and up, sand at hue 8 with a middle
	// saturation, and grey ground is snow when it's very light.
	/** Hue of sand, and the edge where grass begins. */
	static final int SAND_HUE = 8;
	/** The first hue that's grass at a low saturation. */
	static final int GRASS_HUE = 9;
	/** From this hue, any saturation of 2 or more is grass. */
	static final int GREEN_HUE = 10;
	/** From this hue, even a saturation of 1 is grass. */
	static final int PALE_GRASS_HUE = 11;
	/** Saturation at or below which ground is grey. */
	static final int GREY_SATURATION = 1;
	/** Sand's saturation range. */
	static final int SAND_SATURATION_LOW = 3;
	static final int SAND_SATURATION_HIGH = 4;
	/** Lightness from which hue-8 ground at saturation 3 or 4 is sand. */
	static final int SAND_LIGHTNESS = 48;
	/** Saturation from which hue-8 ground is grass rather than sand. */
	static final int RICH_SATURATION = 5;
	/** Lightness from which rich hue-8 ground is grass. */
	static final int RICH_LIGHTNESS = 20;
	/** Hue-9 ground at this saturation is grass. */
	static final int SOFT_SATURATION = 2;
	/** Hue-9 ground at this saturation is grass when light enough. */
	static final int MID_SATURATION = 3;
	/** Lightness from which hue-9 ground at MID_SATURATION is grass. */
	static final int MID_GRASS_LIGHTNESS = 49;
	/** Saturation from which any hue from 9 up is grass. */
	static final int FIRM_SATURATION = 4;
	/** Lightness at or below which hue-9 ground is dark grass. */
	static final int DARK_GRASS_LIGHTNESS = 38;
	/** The last hue that can be grass; past it are blues and purples, which aren't natural ground. */
	static final int LAST_GRASS_HUE = 30;
	/** Lightness from which grey ground is snow. */
	static final int SNOW_LIGHTNESS = 85;

	/**
	 * WHAT: A kind of ground, with its debug grid colour.
	 * FUNCTION: Each constant carries a short name and the colour its tiles get on the surface grid.
	 * WHY: Effects pick their look by kind; the grid colours make a wrong guess easy to spot.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	enum Kind
	{
		GRASS("Grass", new Color(0x4CD964)),
		SAND("Sand", new Color(0xF2D16B)),
		DIRT("Dirt", new Color(0xA0703C)),
		SNOW("Snow", new Color(0xFFFFFF)),
		STONE("Stone", new Color(0x9A9AA6)),
		WOOD("Wood", new Color(0xC8955A)),
		WATER("Water", new Color(0x3AA0FF)),
		LAVA("Lava", new Color(0xFF6A1A)),
		NONE("None", new Color(0xFF4D4D));

		/** The name shown on the grid and taken by ::surface. */
		final String label;
		/** The tile outline colour on the surface grid. */
		final Color colour;

		/**
		 * WHAT: Makes a kind.
		 * FUNCTION: Stores the label and colour.
		 * WHY: Enum constructor.
		 * PRE: label and colour aren't null.
		 * POST: The kind is ready.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Kind(String label, Color colour)
		{
			this.label = label;
			this.colour = colour;
		}

		/**
		 * WHAT: Finds the kind a ::surface label names.
		 * FUNCTION: Compares the text with each label, ignoring case.
		 * WHY: Lets you type "::surface sand" to tag a sample.
		 * PRE: None; null or unknown text gives null.
		 * POST: Nothing changes.
		 * RETURN: the kind, or null if none matches
		 * THROWS: Nothing.
		 */
		static Kind named(String text)
		{
			for (Kind kind : values())
			{
				if (kind.label.equalsIgnoreCase(text))
				{
					return kind;
				}
			}
			return null;
		}
	}

	/** Texture id to kind, for the game's floor textures. */
	private static final Map<Integer, Kind> TEXTURE_KINDS = new HashMap<>();
	/** Overlay id to kind. */
	private static final Map<Integer, Kind> OVERLAY_KINDS = new HashMap<>();
	/**
	 * The three underlays the game uses for snow and ice. Their colour blends into the ground beside them, which made
	 * the edges of a snowfield read as dirt.
	 */
	private static final Set<Integer> SNOW_UNDERLAYS = Set.of(58, 59, 151);
	/** Pale paving that's under snow wherever it's laid on one of SNOW_UNDERLAYS. */
	private static final Set<Integer> SNOWY_PAVING = Set.of(1, 247);
	/** Underlay id to kind, for underlays that are always the same ground. */
	private static final Map<Integer, Kind> UNDERLAY_KINDS = new HashMap<>();

	static
	{
		// Textures: still, swamp and sea water, ice, lava, wood, stone floors, snow and moss.
		put(TEXTURE_KINDS, Kind.WATER, 1, 24, SWAMP_TEXTURE, OCEAN_EDGE_TEXTURE);
		putRange(TEXTURE_KINDS, Kind.WATER, OCEAN_TEXTURE_FIRST, OCEAN_TEXTURE_LAST);
		put(TEXTURE_KINDS, Kind.SNOW, 52, 91, 93);
		put(TEXTURE_KINDS, Kind.LAVA, 31, 56);
		put(TEXTURE_KINDS, Kind.WOOD, 3, 16, 51);
		put(TEXTURE_KINDS, Kind.STONE, 2, 11, 15, 23, 35, 38, 42, 43, 46, 95, 120);
		put(TEXTURE_KINDS, Kind.GRASS, 18, 28);

		// Overlays: water, snow (with the Stranglewood's and Amoxliatl's), sand, grass, dirt paths and grunge, gravel,
		// wood, stone and brick, lava, carpet.
		// Water leaves out UNDRAWN_OVERLAY, which only its place can tell; see Ground.isUndrawnWater().
		put(OVERLAY_KINDS, Kind.WATER, 6, 7, 41, 104, 128, 151, 156, 158, 196);
		put(OVERLAY_KINDS, Kind.SNOW, 30, 33, 254, STRANGLEWOOD_SNOW_OVERLAY);
		putRange(OVERLAY_KINDS, Kind.SNOW, ICE_OVERLAY_FIRST, ICE_OVERLAY_LAST);
		put(OVERLAY_KINDS, Kind.SAND, 25, 26, 76);
		put(OVERLAY_KINDS, Kind.GRASS, 29);
		put(OVERLAY_KINDS, Kind.DIRT, 14, 15, 16, 21, 22, 23, 36, 48, 49, 60, 77, 80, 81, 82, 83, 85, 88, 89, 90,
			91, 101, 102, 106, 107, 108, 110, 115, 120, 123, 131, 132, 162, 172, 173, 185, 198, 216, 227);
		put(OVERLAY_KINDS, Kind.STONE, 2, 3, 4, 8, 9, 10, 11, 119, 127, 180);
		put(OVERLAY_KINDS, Kind.WOOD, 5, 35, 52);
		put(OVERLAY_KINDS, Kind.STONE, 12, 20, 27, 28, 32, 44, 46, 84, 117, 134, 137, 171, 174, 179, 199, 207);
		put(OVERLAY_KINDS, Kind.LAVA, 19);
		put(OVERLAY_KINDS, Kind.NONE, 13, 37, 163);

		// Underlays that are always one ground; the blended ones are left to the colour rule.
		put(UNDERLAY_KINDS, Kind.GRASS, 7, 33, 34, 40, 99, 100, 114, 115, 203);
		put(UNDERLAY_KINDS, Kind.SAND, 129, 138);
		put(UNDERLAY_KINDS, Kind.DIRT, 15, 19, 80, 111, 118, 121, 122, 139, 145, 146, 149, 150);
	}

	/**
	 * WHAT: Not used; Surface only has static helpers.
	 * FUNCTION: Private, so it can't be made.
	 * WHY: A helper class shouldn't have instances.
	 * PRE: None.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	private Surface()
	{
	}

	/**
	 * WHAT: Adds ids to one of the tables.
	 * FUNCTION: Maps each id to the kind.
	 * WHY: Keeps the tables above one line per kind.
	 * PRE: table and kind aren't null.
	 * POST: The ids are in the table.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void put(Map<Integer, Kind> table, Kind kind, int... ids)
	{
		for (int id : ids)
		{
			table.put(id, kind);
		}
	}

	/**
	 * WHAT: Files every id from first to last, inclusive, under one kind.
	 * FUNCTION: Calls put() for each id in the range.
	 * WHY: Sailing's sea textures are sixty ids in a row; listing them one by one would be hard to check.
	 * PRE: first is no more than last.
	 * POST: Each id in the range maps to kind.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void putRange(Map<Integer, Kind> table, Kind kind, int first, int last)
	{
		for (int id = first; id <= last; id++)
		{
			table.put(id, kind);
		}
	}

	/**
	 * WHAT: The hue of a packed tile colour.
	 * FUNCTION: Shifts and masks out the top 6 bits.
	 * WHY: Hue tells grass from sand from dirt.
	 * PRE: hsl is a 16-bit game colour.
	 * POST: Nothing changes.
	 * RETURN: the hue, 0 to 63
	 * THROWS: Nothing.
	 */
	static int hue(int hsl)
	{
		return (hsl >> HUE_SHIFT) & HUE_MASK;
	}

	/**
	 * WHAT: The saturation of a packed tile colour.
	 * FUNCTION: Shifts and masks out the middle 3 bits.
	 * WHY: Grey ground (low saturation) is snow or plain dirt.
	 * PRE: hsl is a 16-bit game colour.
	 * POST: Nothing changes.
	 * RETURN: the saturation, 0 to 7
	 * THROWS: Nothing.
	 */
	static int saturation(int hsl)
	{
		return (hsl >> SATURATION_SHIFT) & SATURATION_MASK;
	}

	/**
	 * WHAT: The lightness of a packed tile colour.
	 * FUNCTION: Masks out the low 7 bits.
	 * WHY: Lightness tells snow from grey dirt and sand from darker ground.
	 * PRE: hsl is a 16-bit game colour.
	 * POST: Nothing changes.
	 * RETURN: the lightness, 0 to 127
	 * THROWS: Nothing.
	 */
	static int lightness(int hsl)
	{
		return hsl & LIGHTNESS_MASK;
	}

	/**
	 * WHAT: Whether a texture is water.
	 * FUNCTION: Looks it up in the texture table.
	 * WHY: Ground checks each part of a tile with a bank across it.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when it is
	 * THROWS: Nothing.
	 */
	static boolean isWaterTexture(int texture)
	{
		return TEXTURE_KINDS.get(texture) == Kind.WATER;
	}

	/**
	 * WHAT: Decides what kind of ground a tile is.
	 * FUNCTION: The first thing that's known wins:
	 * 1. a known texture (water, ice, lava, wood, stone and so on);
	 * 2. a known overlay id (paths, floors, water, snow);
	 * 3. a known underlay id (ground that's always the same);
	 * 4. NONE when there's nothing drawn to read;
	 * 5. one of SNOW_UNDERLAYS, bare or under SNOWY_PAVING, is snow;
	 * 6. the colour rule for blended ground, in byColour().
	 * WHY: Ids and textures are exact; colour is the fallback.
	 * PRE: Ids are the scene's raw floor ids (NO_FLOOR for none); hsl is a game colour or HIDDEN_COLOUR; texture is an
	 * id or NO_TEXTURE.
	 * POST: Nothing changes.
	 * RETURN: the kind, never null
	 * THROWS: Nothing.
	 */
	static Kind classify(int underlay, int overlay, int hsl, int texture)
	{
		Kind known = TEXTURE_KINDS.get(texture);
		if (known == null && overlay != NO_FLOOR)
		{
			known = OVERLAY_KINDS.get(overlay);
		}
		if (known == null && underlay != NO_FLOOR)
		{
			known = UNDERLAY_KINDS.get(underlay);
		}
		if (known != null)
		{
			return known;
		}
		if (hsl == HIDDEN_COLOUR || (underlay == NO_FLOOR && overlay == NO_FLOOR))
		{
			return Kind.NONE;
		}
		if (SNOW_UNDERLAYS.contains(underlay) && (overlay == NO_FLOOR || SNOWY_PAVING.contains(overlay)))
		{
			return Kind.SNOW;
		}
		return byColour(hsl);
	}

	/**
	 * WHAT: The colour rule for blended natural ground.
	 * FUNCTION: In order:
	 * 1. grey ground (no saturation, or hue 10 and below with saturation 1 or less) is SNOW when very
	 *    light, otherwise DIRT;
	 * 2. hue 8 at saturation 3 or 4, light enough, is SAND;
	 * 3. hues past LAST_GRASS_HUE aren't natural ground, so they're NONE;
	 * 4. greens are GRASS (see isGrass());
	 * 5. everything else is DIRT.
	 * WHY: One underlay id can be grass, sand or dirt depending on where it is; the colour settles it.
	 * PRE: hsl is a 16-bit game colour.
	 * POST: Nothing changes.
	 * RETURN: the kind, never null
	 * THROWS: Nothing.
	 */
	static Kind byColour(int hsl)
	{
		int h = hue(hsl);
		int s = saturation(hsl);
		int l = lightness(hsl);
		if (s == 0 || (h <= GREEN_HUE && s <= GREY_SATURATION))
		{
			return l >= SNOW_LIGHTNESS ? Kind.SNOW : Kind.DIRT;
		}
		if (h == SAND_HUE && s >= SAND_SATURATION_LOW && s <= SAND_SATURATION_HIGH && l >= SAND_LIGHTNESS)
		{
			return Kind.SAND;
		}
		if (h > LAST_GRASS_HUE)
		{
			return Kind.NONE;
		}
		return isGrass(h, s, l) ? Kind.GRASS : Kind.DIRT;
	}

	/**
	 * WHAT: Whether a blended colour is grass.
	 * FUNCTION: Grass when any of these hold:
	 * 1. hue 11 and up at saturation 1;
	 * 2. hue 10 and up at saturation 2 or more;
	 * 3. hue 9 and up at saturation 4 or more;
	 * 4. hue 9 at saturation 2, at saturation 3 when light enough, or when dark;
	 * 5. hue 8 at saturation 5 or more, unless very dark.
	 * WHY: Matches the overworld grass rule the 117 HD plugin uses on the same colours.
	 * PRE: h, s and l are unpacked from a game colour.
	 * POST: Nothing changes.
	 * RETURN: true for grass
	 * THROWS: Nothing.
	 */
	static boolean isGrass(int h, int s, int l)
	{
		if (h >= PALE_GRASS_HUE && s == GREY_SATURATION)
		{
			return true;
		}
		if ((h >= GREEN_HUE && s >= SOFT_SATURATION) || (h >= GRASS_HUE && s >= FIRM_SATURATION))
		{
			return true;
		}
		if (h == GRASS_HUE)
		{
			return s == SOFT_SATURATION || (s == MID_SATURATION && l >= MID_GRASS_LIGHTNESS)
				|| l <= DARK_GRASS_LIGHTNESS;
		}
		return h == SAND_HUE && s >= RICH_SATURATION && l >= RICH_LIGHTNESS;
	}
}
