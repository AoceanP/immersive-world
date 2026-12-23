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
package com.immersiveworld.hd;

/** What a kind of tree drops in the HD look: its leaf's shape, size and colours, and where in the tree it starts. */
public enum TreeLook
{
	TREE(Drop.LEAF, 5.4, 1, 0x6FA53A, 0x86B24A, 0xC9B547),
	OAK(Drop.OAK_LEAF, 6, 0.95, 0x6FA53A, 0x7C9A3A, 0xB88A3A),
	WILLOW(Drop.LEAF, 6, 0.42, 0xA8C35A, 0x8CAE48, 0xC2CE74),
	MAPLE(Drop.MAPLE_LEAF, 6.2, 1, 0xD9622B, 0xE3A03A, 0xC23E22),
	YEW(Drop.SPRIG, 6, 1, 0x4E7030, 0x64823A),
	MAGIC(Drop.GLOWING_LEAF, 5.2, 0.9, 0x9FD8E8, 0xC6ECF4),
	PINE(Drop.NEEDLES, 5.4, 1, 0x5F7F38, 0x708A3E, 0x9A7A3C),
	/** A pine with snow on it. */
	SNOWY_PINE(Drop.NEEDLES, 5.4, 1, 0x55702E, 0x6A7F34, 0x86743A),
	/** A coconut palm. */
	PALM(Drop.FROND, 39, 1, 0x4E9A34, 0x64A83C, 0x8FA046),
	/** A banana or other tropical tree: fronds like a palm's, but no coconuts. */
	TROPICAL(Drop.FROND, 39, 1, 0x4E9A34, 0x64A83C, 0x8FA046),
	/** A dead tree's last dry leaves. */
	DRY(Drop.LEAF, 5, 0.8, 0x8A7B66, 0x6F6B64);

	/** The shapes trees drop. */
	enum Drop
	{
		LEAF, OAK_LEAF, MAPLE_LEAF, GLOWING_LEAF, SPRIG, NEEDLES, FROND
	}

	/** What falls, how big it is, how wide for its length, and its colours. */
	final Drop drop;
	final double size;
	final double wide;
	private final int[] colours;

	/** Stores a tree's look. */
	TreeLook(Drop drop, double size, double wide, int... colours)
	{
		this.drop = drop;
		this.size = size;
		this.wide = wide;
		this.colours = colours;
	}

	/** One of its colours, at random. */
	int colour(HdField field)
	{
		return field.pick(colours);
	}

	/** How many pieces it drops for each leaf a plain tree drops: needles are small and many, fronds few. */
	public double plenty()
	{
		switch (drop)
		{
			case NEEDLES:
				return 3.4;
			case SPRIG:
				return 1.5;
			case FROND:
				return 0.27;
			default:
				return 1;
		}
	}

	/** Where its lowest leaves hang, as a share of its height. */
	double low()
	{
		switch (this)
		{
			case PINE:
				return 0.56;
			case SNOWY_PINE:
				return 0.3;
			case PALM:
			case TROPICAL:
				return 0.8;
			default:
				return 0.55;
		}
	}

	/** How much narrower it is at the top than at its lowest leaves. */
	double pointed()
	{
		switch (this)
		{
			case PINE:
				return 0.6;
			case SNOWY_PINE:
				return 0.7;
			default:
				return 0.35;
		}
	}

	/** The rare thing it drops once in a long while, or null. */
	Leaves.Nut.Kind nut()
	{
		switch (this)
		{
			case OAK:
				return Leaves.Nut.Kind.ACORN;
			case PINE:
			case SNOWY_PINE:
				return Leaves.Nut.Kind.CONE;
			case PALM:
				return Leaves.Nut.Kind.COCONUT;
			default:
				return null;
		}
	}
}
