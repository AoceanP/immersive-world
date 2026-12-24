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

import com.immersiveworld.hd.TreeLook;
import java.util.List;
import java.util.Locale;
import net.runelite.api.Model;

/**
 * WHAT: What the HD look needs to know about one piece of scenery: which kind of tree it is, how wide it is, and how
 * far up its flame burns.
 * FUNCTION: of() reads the kind from the name and measures the widths from the model.
 * WHY: The original look goes by a tree's colours and the height of an object. The HD look drops needles, fronds and
 * each tree's own leaf from inside its branches, and starts smoke and water where the flame and the tiers are.
 * PRE: Client thread while measuring, as the model belongs to the game.
 * POST: Not applicable; it never changes once made.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class Detail
{
	/** The narrowest and widest a tree's leaves or a fountain can be, in local units. */
	static final double SMALLEST_WIDTH = 50;
	static final double LARGEST_WIDTH = 190;
	/** Used when there's no model to measure. */
	static final double USUAL_WIDTH = 110;
	/** Branches start this far up a tree, so what's below, such as a farming patch, doesn't make it look wider. */
	static final double LEAVES_FROM = 0.4;
	/** A fountain's lip is the part above this much of its height; its waist is between these two. */
	static final double LIP_FROM = 0.8;
	static final double WAIST_FROM = 0.35;
	static final double WAIST_TO = 0.5;
	/** How wide the lip and the waist can be, as shares of the basin. Anything wider is a statue or the basin. */
	static final double THIN_LIP = 0.05;
	static final double WIDE_LIP = 0.35;
	static final double WIDE_WAIST = 0.85;
	static final double USUAL_WAIST = 0.6;
	/** The height of a fire of the usual size, and how small or big one can count as. */
	static final double USUAL_FIRE = 195;
	static final double SMALLEST_FIRE = 0.5;
	static final double BIGGEST_FIRE = 1.1;
	static final double TORCH_SIZE = 0.5;
	/** How far up each kind of fire burns, as a share of its height. */
	static final double CAMPFIRE_FLAME = 0.62;
	static final double TORCH_FLAME = 0.92;
	static final double BRAZIER_FLAME = 0.85;
	static final double HEARTH_FLAME = 0.35;
	/** Words in the names of trees with needles, and of tropical trees whose leaves are fronds. */
	private static final List<String> NEEDLE_WORDS =
		List.of("pine", "evergreen", "cypress", "juniper", "wintumber");
	private static final List<String> TROPICAL_WORDS = List.of("banana", "tropical");

	/** What it drops, for a tree. */
	final TreeLook look;
	/** How far its leaves or its basin reach from its middle, in local units. */
	final double wide;
	/** How far the top and the middle of a fountain reach. */
	final double lip;
	final double waist;
	/** How far up the fire burns, as a share of its height, and how big a fire it is, 1 being a campfire. */
	final double flame;
	final double size;
	/** Whether it's a waterfall, which has no tiers for water to spill from. */
	final boolean falls;

	/**
	 * WHAT: Makes a detail.
	 * FUNCTION: Stores every value given.
	 * WHY: of() and tests build these.
	 * PRE: look isn't null.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: NullPointerException if look is null.
	 */
	Detail(TreeLook look, double wide, double lip, double waist, double flame, double size, boolean falls)
	{
		this.look = Checks.notNull(look, "look");
		this.wide = wide;
		this.lip = lip;
		this.waist = waist;
		this.flame = flame;
		this.size = size;
		this.falls = falls;
	}

	/**
	 * WHAT: The detail of one object.
	 * FUNCTION: Reads the kind of tree and fire from the name. A tree's width is how far its model reaches above
	 * LEAVES_FROM; a fountain's is how far it reaches anywhere, with its lip and waist measured too.
	 * WHY: One place that turns a name and a model into everything the HD look asks for.
	 * PRE: Client thread; name isn't null; top is above 0; mesh may be null.
	 * POST: Nothing changes.
	 * RETURN: the detail
	 * THROWS: NullPointerException if source or name is null.
	 */
	static Detail of(Scenery.Source source, String name, Model mesh, double top)
	{
		String lower = Checks.notNull(name, "name").toLowerCase(Locale.ROOT);
		boolean tree = Checks.notNull(source, "source") == Scenery.Source.TREE;
		TreeLook look = tree ? lookOf(lower, Scenery.snowOn(mesh)) : TreeLook.DRY;
		double reach = reach(mesh, tree || source == Scenery.Source.DEAD_TREE ? top * LEAVES_FROM : 0, top);
		double wide = reach > 0 ? Math.max(SMALLEST_WIDTH, Math.min(LARGEST_WIDTH, reach)) : USUAL_WIDTH;
		boolean torch = lower.contains("torch");
		double size = torch ? TORCH_SIZE : Math.max(SMALLEST_FIRE, Math.min(BIGGEST_FIRE, top / USUAL_FIRE));
		double lip = Math.max(THIN_LIP * wide, Math.min(WIDE_LIP * wide, reach(mesh, top * LIP_FROM, top)));
		double waist = reach(mesh, top * WAIST_FROM, top * WAIST_TO);
		boolean shaped = waist > lip && waist <= WIDE_WAIST * wide;
		return new Detail(look, wide, lip, shaped ? waist : USUAL_WAIST * wide, flameOf(lower), size,
			lower.contains("waterfall"));
	}

	/**
	 * WHAT: What a living tree drops, by its name.
	 * FUNCTION: Looks for each kind's word. Trees with needles drop snowy ones when their model has snow on it. Any
	 * other tree drops plain leaves.
	 * WHY: Players know an oak leaf from a pine needle.
	 * PRE: lower is lower case.
	 * POST: Nothing changes.
	 * RETURN: the look
	 * THROWS: Nothing.
	 */
	static TreeLook lookOf(String lower, boolean snowy)
	{
		if (hasNeedles(lower))
		{
			return snowy || lower.contains("arctic") ? TreeLook.SNOWY_PINE : TreeLook.PINE;
		}
		for (String word : TROPICAL_WORDS)
		{
			if (lower.contains(word) && !lower.contains("palm"))
			{
				return TreeLook.TROPICAL;
			}
		}
		if (lower.contains("palm"))
		{
			return TreeLook.PALM;
		}
		if (lower.contains("willow"))
		{
			return TreeLook.WILLOW;
		}
		if (lower.contains("maple"))
		{
			return TreeLook.MAPLE;
		}
		if (lower.contains("yew"))
		{
			return TreeLook.YEW;
		}
		if (lower.contains("magic") || lower.contains("crystal"))
		{
			return TreeLook.MAGIC;
		}
		return lower.contains("oak") ? TreeLook.OAK : TreeLook.TREE;
	}

	/**
	 * WHAT: Whether a tree with this name has needles.
	 * FUNCTION: Looks for each of NEEDLE_WORDS in it.
	 * WHY: Those trees drop needles, and the bare ones among them drop nothing.
	 * PRE: lower is lower case.
	 * POST: Nothing changes.
	 * RETURN: true when it does
	 * THROWS: Nothing.
	 */
	static boolean hasNeedles(String lower)
	{
		return NEEDLE_WORDS.stream().anyMatch(lower::contains);
	}

	/**
	 * WHAT: How far up a fire burns.
	 * FUNCTION: By the word in its name: a torch and a brazier burn at the top, a fireplace low in its hearth, and
	 * anything else like a campfire.
	 * WHY: Smoke and sparks should leave the flame, not the air above it.
	 * PRE: lower is lower case.
	 * POST: Nothing changes.
	 * RETURN: a share of the fire's height
	 * THROWS: Nothing.
	 */
	private static double flameOf(String lower)
	{
		if (lower.contains("torch"))
		{
			return TORCH_FLAME;
		}
		if (lower.contains("brazier"))
		{
			return BRAZIER_FLAME;
		}
		return lower.contains("fireplace") ? HEARTH_FLAME : CAMPFIRE_FLAME;
	}

	/**
	 * WHAT: How far a model reaches sideways between two heights.
	 * FUNCTION: The furthest any of its corners there is from its middle, along either axis. The game counts heights
	 * downwards, so a corner's height is its negative y.
	 * WHY: Leaves should start inside the leaves, and water should fall from the rim it runs over.
	 * PRE: None; mesh may be null.
	 * POST: Nothing changes.
	 * RETURN: the reach in local units, or 0 when there's nothing there
	 * THROWS: Nothing.
	 */
	static double reach(Model mesh, double low, double high)
	{
		float[] xs = mesh == null ? null : mesh.getVerticesX();
		float[] ys = mesh == null ? null : mesh.getVerticesY();
		float[] zs = mesh == null ? null : mesh.getVerticesZ();
		if (xs == null || ys == null || zs == null)
		{
			return 0;
		}
		double reach = 0;
		int count = Math.min(mesh.getVerticesCount(), Math.min(xs.length, Math.min(ys.length, zs.length)));
		for (int i = 0; i < count; i++)
		{
			double height = -ys[i];
			if (height >= low && height <= high)
			{
				reach = Math.max(reach, Math.max(Math.abs(xs[i]), Math.abs(zs[i])));
			}
		}
		return reach;
	}
}
