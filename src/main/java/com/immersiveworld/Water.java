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

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import net.runelite.api.Model;
import net.runelite.api.Perspective;

/**
 * WHAT: Where the water is in one fountain, read from its model.
 * FUNCTION: of() cuts the model into slices and keeps each one with enough water in it as a Level. The constructor
 * pairs each level with the bigger one it runs into. spot() and drop() pick places on the water.
 * WHY: Guessing the water from a fountain's height put spray in the air and drops on the paving. Read from the model,
 * everything starts on water and drops only land in water.
 * PRE: Client thread. Local units from the object's middle, with x and y across the ground and height upwards.
 * POST: Not applicable; it never changes.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class Water
{
	/** How thick a slice of the model counts as one level, and how far water must fall. */
	static final double SLICE_HEIGHT = 20;
	/** How much wider the water below must be when none there is bigger. */
	static final double WIDER_BY = 8;
	/** A slice with less water than this seen from above is an upright curtain or a splash, not a level. */
	static final double LEAST_AREA = 50;
	/** How far out from the upper water's middle a drop must land, and how many spots are tried for each end. */
	static final double CLEAR_SHARE = 0.8;
	static final int SPOT_TRIES = 6;
	/** The least far a drop may fly out; from higher up it may fly as far as it falls. */
	static final double SHORT_HOP = 24;
	/** How many numbers each corner of a triangle takes: x, y and height. */
	private static final int CORNER_SIZE = 3;

	/** The levels, highest first, and how big they all are from above. */
	final List<Level> levels;
	final double area;
	/** Every fall, highest first, as {from, to}. */
	final List<Level[]> falls = new ArrayList<>();

	/**
	 * WHAT: Makes the water of one fountain.
	 * FUNCTION: Pairs each level with the first one at least SLICE_HEIGHT below it that is bigger, or else wider.
	 * WHY: Water runs from a bowl over its rim into the next one, and on fountains without bowls into the basin.
	 * PRE: levels has at least one, highest first.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	Water(List<Level> levels)
	{
		this.levels = levels;
		area = levels.stream().mapToDouble(level -> level.area).sum();
		for (Level from : levels)
		{
			Level bigger = null;
			Level wider = null;
			for (Level to : levels)
			{
				boolean below = from.height - to.height >= SLICE_HEIGHT;
				bigger = bigger == null && below && to.area > from.area ? to : bigger;
				wider = wider == null && below && to.reach >= from.reach + WIDER_BY ? to : wider;
			}
			if (bigger != null || wider != null)
			{
				falls.add(new Level[]
				{
					from, bigger != null ? bigger : wider
				});
			}
		}
	}

	/** One level of water: how high its top is, its middle, how far it reaches from there, and its triangles. */
	static final class Level
	{
		final double height;
		final double middleX;
		final double middleY;
		final double reach;
		/** Its size seen from above. */
		final double area;
		/** Each triangle as three corners, and the size of all of them up to and including each one. */
		private final List<double[]> pieces;
		private final double[] sizes;

		/** Measures the triangles, of which there's at least one. */
		Level(List<double[]> pieces)
		{
			this.pieces = pieces;
			double lowX = Double.MAX_VALUE;
			double lowY = Double.MAX_VALUE;
			double highX = -Double.MAX_VALUE;
			double highY = -Double.MAX_VALUE;
			double top = 0;
			double total = 0;
			sizes = new double[pieces.size()];
			for (int at = 0; at < sizes.length; at++)
			{
				double[] piece = pieces.get(at);
				total += Math.abs((piece[3] - piece[0]) * (piece[7] - piece[1])
					- (piece[6] - piece[0]) * (piece[4] - piece[1])) / 2;
				sizes[at] = total;
				for (int i = 0; i < piece.length; i += CORNER_SIZE)
				{
					lowX = Math.min(lowX, piece[i]);
					highX = Math.max(highX, piece[i]);
					lowY = Math.min(lowY, piece[i + 1]);
					highY = Math.max(highY, piece[i + 1]);
					top = Math.max(top, piece[i + 2]);
				}
			}
			height = top;
			area = total;
			middleX = (lowX + highX) / 2;
			middleY = (lowY + highY) / 2;
			double far = 0;
			for (double[] piece : pieces)
			{
				for (int i = 0; i < piece.length; i += CORNER_SIZE)
				{
					far = Math.max(far, Math.hypot(piece[i] - middleX, piece[i + 1] - middleY));
				}
			}
			reach = far;
		}

		/** A random spot on this water, as {x, y, height}; every part of it is as likely as any other. */
		double[] spot(DoubleSupplier dice)
		{
			double pick = dice.getAsDouble() * area;
			int at = 0;
			while (at < sizes.length - 1 && sizes[at] <= pick)
			{
				at++;
			}
			double[] piece = pieces.get(at);
			double first = dice.getAsDouble();
			double second = dice.getAsDouble();
			if (first + second > 1)
			{
				first = 1 - first;
				second = 1 - second;
			}
			double[] spot = new double[CORNER_SIZE];
			for (int i = 0; i < CORNER_SIZE; i++)
			{
				spot[i] = piece[i] * first + piece[i + CORNER_SIZE] * second
					+ piece[i + 2 * CORNER_SIZE] * (1 - first - second);
			}
			return spot;
		}
	}

	/**
	 * WHAT: The water in a model.
	 * FUNCTION: Reads the strong blue water, or, when there's none, water as pale as PALE_SATURATION.
	 * WHY: The ornamental fountain of a player's house has only pale water, but on others that is stone.
	 * PRE: mesh has face colours; turn is the object's model orientation, 0 to 2047.
	 * POST: Nothing changes.
	 * RETURN: the water, or null when there's none, or no corners to read
	 * THROWS: Nothing.
	 */
	static Water of(Model mesh, int turn)
	{
		Water strong = read(mesh, turn, Scenery.WATER_SATURATION);
		return strong != null ? strong : read(mesh, turn, Scenery.PALE_SATURATION);
	}

	/**
	 * WHAT: The water in a model that is at least this strong a blue.
	 * FUNCTION: Sorts each face that Scenery.isWater() by the height of its top corner into slices of SLICE_HEIGHT,
	 * turning its corners as the object is turned. A slice with at least LEAST_AREA of water is a level.
	 * WHY: See the class: everything else here works on these.
	 * PRE: As of().
	 * POST: Nothing changes.
	 * RETURN: As of().
	 * THROWS: Nothing.
	 */
	private static Water read(Model mesh, int turn, int saturation)
	{
		float[] xs = mesh.getVerticesX();
		float[] ys = mesh.getVerticesZ();
		float[] zs = mesh.getVerticesY();
		int[][] corners =
		{
			mesh.getFaceIndices1(), mesh.getFaceIndices2(), mesh.getFaceIndices3()
		};
		if (xs == null || ys == null || zs == null || corners[0] == null || corners[1] == null || corners[2] == null)
		{
			return null;
		}
		boolean blood = Scenery.runsRed(mesh);
		double sin = Perspective.SINEF[turn];
		double cos = Perspective.COSINEF[turn];
		List<List<double[]>> slices = new ArrayList<>();
		for (double height = Scenery.MAX_TOP; height >= 0; height -= SLICE_HEIGHT)
		{
			slices.add(new ArrayList<>());
		}
		for (int face = 0; face < mesh.getFaceCount(); face++)
		{
			if (Scenery.isWater(mesh, face, blood, saturation))
			{
				double[] piece = new double[corners.length * CORNER_SIZE];
				double top = 0;
				for (int i = 0; i < corners.length; i++)
				{
					int corner = corners[i][face];
					piece[i * CORNER_SIZE] = xs[corner] * cos + ys[corner] * sin;
					piece[i * CORNER_SIZE + 1] = ys[corner] * cos - xs[corner] * sin;
					piece[i * CORNER_SIZE + 2] = -zs[corner];
					top = Math.max(top, -zs[corner]);
				}
				slices.get(Math.max(0, slices.size() - 1 - (int) (top / SLICE_HEIGHT))).add(piece);
			}
		}
		List<Level> levels = new ArrayList<>();
		for (List<double[]> slice : slices)
		{
			Level level = slice.isEmpty() ? null : new Level(slice);
			if (level != null && level.area >= LEAST_AREA)
			{
				levels.add(level);
			}
		}
		return levels.isEmpty() ? null : new Water(levels);
	}

	/** A random spot on any of it, as {x, y, height}, on wide levels more often. */
	double[] spot(DoubleSupplier dice)
	{
		double pick = dice.getAsDouble() * area;
		int at = 0;
		while (at < levels.size() - 1 && levels.get(at).area <= pick)
		{
			pick -= levels.get(at).area;
			at++;
		}
		return levels.get(at).spot(dice);
	}

	/**
	 * WHAT: One drop of the highest or the lowest fall.
	 * FUNCTION: Of SPOT_TRIES spots on the water below, takes the nearest that is clear of the water above and no
	 * further out than it falls (or SHORT_HOP). Then of as many on the water above, takes the one nearest to that and
	 * highest over it.
	 * WHY: Both ends are real water, so a drop neither starts in the air nor lands on the ground.
	 * PRE: dice gives 0 to 1.
	 * POST: Nothing changes.
	 * RETURN: {start x, y, height, landing x, y, height}, or null when nothing falls or no spots will do this time
	 * THROWS: Nothing.
	 */
	double[] drop(boolean high, DoubleSupplier dice)
	{
		if (falls.isEmpty())
		{
			return null;
		}
		Level[] fall = falls.get(high ? 0 : falls.size() - 1);
		Level from = fall[0];
		double clear = from.reach * CLEAR_SHARE;
		double most = clear + Math.max(SHORT_HOP, from.height - fall[1].height);
		double[] land = null;
		double near = Double.MAX_VALUE;
		for (int i = 0; i < SPOT_TRIES; i++)
		{
			double[] spot = fall[1].spot(dice);
			double away = Math.hypot(spot[0] - from.middleX, spot[1] - from.middleY);
			if (away > clear && away <= most && away < near)
			{
				near = away;
				land = spot;
			}
		}
		double[] start = null;
		double best = Double.MAX_VALUE;
		for (int i = 0; land != null && i < SPOT_TRIES; i++)
		{
			double[] spot = from.spot(dice);
			double away = Math.hypot(spot[0] - land[0], spot[1] - land[1]) - spot[2];
			if (spot[2] > land[2] && away < best)
			{
				best = away;
				start = spot;
			}
		}
		return start == null ? null : new double[]
		{
			start[0], start[1], start[2], land[0], land[1], land[2]
		};
	}
}
