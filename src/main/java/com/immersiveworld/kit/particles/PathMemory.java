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
package com.immersiveworld.kit.particles;

import com.immersiveworld.kit.core.Checks;

/**
 * WHAT: A short memory of where a particle has been: its last few spots in the world, oldest first.
 * FUNCTION: A ring of fixed size. record() keeps a spot at most once every STEP_SECONDS of the particle's age; once
 * the ring is full, each new spot pushes out the oldest. size(), x(), y() and z() read the spots back, oldest first.
 * WHY: A trail drawn back along a particle's speed is always straight. Remembering the real path lets the painter
 * draw a ribbon that curves as the particle curves (a mote spiralling in, an ember wandering up). Spots are kept in
 * the world, not on the screen, so the ribbon stays true when the camera turns.
 * PRE: Client thread. Spots are local units, as the particle's own x, y and z.
 * POST: Not applicable.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see the constructor.
 */
public final class PathMemory
{
	/** The shortest gap between two remembered spots, in seconds of the particle's age (about one frame at 60 fps). */
	public static final double STEP_SECONDS = 0.016;
	/** The fewest spots a memory can hold: fewer can't make a curve. */
	public static final int MIN_SPOTS = 2;
	/** The most spots a memory can hold, so a mistake can't eat memory. */
	public static final int MAX_SPOTS = 64;
	/** An age that no real particle has, so the first record() always keeps its spot. */
	private static final double NEVER_RECORDED = Double.NEGATIVE_INFINITY;

	/** Each spot's x, in the ring. */
	private final double[] xs;
	/** Each spot's y, in the ring. */
	private final double[] ys;
	/** Each spot's z, in the ring. */
	private final double[] zs;
	/** Where the oldest spot sits in the ring. */
	private int first;
	/** How many spots are kept. */
	private int count;
	/** The particle's age when the newest spot was kept. */
	private double lastAge = NEVER_RECORDED;

	/**
	 * WHAT: An empty memory that can hold a number of spots.
	 * FUNCTION: Checks the number and makes the three rings.
	 * WHY: Each effect picks its own trail length: a dozen spots is about a fifth of a second.
	 * PRE: spots is MIN_SPOTS to MAX_SPOTS.
	 * POST: The memory is empty.
	 * RETURN: Not applicable.
	 * THROWS: IllegalArgumentException if spots is outside MIN_SPOTS to MAX_SPOTS.
	 */
	public PathMemory(int spots)
	{
		Checks.inRange(spots, MIN_SPOTS, MAX_SPOTS, "spots");
		xs = new double[spots];
		ys = new double[spots];
		zs = new double[spots];
	}

	/**
	 * WHAT: Remembers a spot, unless the last one was kept less than STEP_SECONDS ago.
	 * FUNCTION: Skips spots that aren't real numbers. Otherwise, if age is at least STEP_SECONDS past the last kept
	 * spot (or nothing is kept yet), writes the spot after the newest, pushing out the oldest when full.
	 * WHY: Particles.update() calls it after each move. Keeping spots by age rather than every frame means a fast
	 * client and a slow one remember trails of the same length.
	 * PRE: age is the particle's age in seconds.
	 * POST: The spot may be kept.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	public void record(double x, double y, double z, double age)
	{
		if (!Double.isFinite(x + y + z) || age - lastAge < STEP_SECONDS)
		{
			return;
		}
		lastAge = age;
		int capacity = xs.length;
		int slot = (first + count) % capacity;
		xs[slot] = x;
		ys[slot] = y;
		zs[slot] = z;
		if (count < capacity)
		{
			count++;
		}
		else
		{
			first = (first + 1) % capacity;
		}
	}

	/**
	 * WHAT: How many spots are kept now.
	 * FUNCTION: Returns the count, 0 up to the size given when it was made.
	 * WHY: The painter loops over them.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the count
	 * THROWS: Nothing.
	 */
	public int size()
	{
		return count;
	}

	/**
	 * WHAT: The x of a kept spot.
	 * FUNCTION: Reads the i-th spot, counting from the oldest.
	 * WHY: The painter projects each spot to draw the ribbon.
	 * PRE: i is 0 to size() - 1.
	 * POST: Nothing changes.
	 * RETURN: the x, in local units
	 * THROWS: IllegalArgumentException if i is outside 0 to size() - 1.
	 */
	public double x(int i)
	{
		return xs[slot(i)];
	}

	/**
	 * WHAT: The y of a kept spot.
	 * FUNCTION: As x().
	 * WHY: As x().
	 * PRE: As x().
	 * POST: Nothing changes.
	 * RETURN: the y, in local units
	 * THROWS: As x().
	 */
	public double y(int i)
	{
		return ys[slot(i)];
	}

	/**
	 * WHAT: The height of a kept spot.
	 * FUNCTION: As x().
	 * WHY: As x().
	 * PRE: As x().
	 * POST: Nothing changes.
	 * RETURN: the z, in local units
	 * THROWS: As x().
	 */
	public double z(int i)
	{
		return zs[slot(i)];
	}

	/**
	 * WHAT: Where the i-th spot, counting from the oldest, sits in the rings.
	 * FUNCTION: Checks i against the count, then offsets it from the oldest and wraps it round.
	 * WHY: Keeps x(), y() and z() one line each.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the index in the rings
	 * THROWS: IllegalArgumentException if i is outside 0 to size() - 1.
	 */
	private int slot(int i)
	{
		Checks.inRange(i, 0, count - 1, "i");
		return (first + i) % xs.length;
	}
}
