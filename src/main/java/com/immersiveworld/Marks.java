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
import java.util.Iterator;
import java.util.List;

/**
 * WHAT: Marks drawn flat on the ground: footprints in snow and sand, and ripples spreading on water.
 * FUNCTION: A mark is a spot, a heading, a lifetime and an age. footprint() and ripple() add them, update() ages them
 * and removes old ones, and the overlay lays each one on the ground in perspective.
 * WHY: Particles fly and vanish in a second; footprints and ripples stay on the ground for a while, so the
 * ground shows where you walked.
 * PRE: x and y are local units (a tile is 128); time is in seconds. Only the client thread touches them.
 * POST: Marks age every frame and disappear when their life ends.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class Marks
{
	/** The most marks at once; the oldest goes first when a new one won't fit. */
	static final int MAX_MARKS = 120;
	/** The longest step update() takes at once, in seconds. */
	static final double MAX_STEP = 0.1;
	/** How long a ripple spreads, in seconds. */
	static final double RIPPLE_SECONDS = 1.3;

	/**
	 * WHAT: The kinds of mark.
	 * FUNCTION: FOOTPRINT is a small oval pressed into the ground; RIPPLE is a ring spreading on water.
	 * WHY: The overlay draws each differently.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	enum Kind
	{
		FOOTPRINT, RIPPLE
	}

	/**
	 * WHAT: One mark on the ground.
	 * FUNCTION: Plain fields; only age changes.
	 * WHY: Kept small, since many can be alive at once.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Not applicable; see each method.
	 */
	static final class Mark
	{
		final Kind kind;
		// Where it is, in local units.
		final double x;
		final double y;
		// Which way a footprint points, in radians (0 is east, turning towards north); unused for ripples.
		final double heading;
		// How long it lasts, and how long it's been there, in seconds.
		final double life;
		double age;
		// Its colour as 0xRRGGBB, and how solid it is at its strongest, 0 to 1.
		final int rgb;
		final double strength;

		/**
		 * WHAT: Makes a mark.
		 * FUNCTION: Stores every value given.
		 * WHY: footprint() and ripple() build these.
		 * PRE: life is more than 0; strength is 0 to 1.
		 * POST: A new mark exists at age 0.
		 * RETURN: Nothing (a constructor).
		 * THROWS: NullPointerException if kind is null; IllegalArgumentException if life isn't above 0.
		 */
		Mark(Kind kind, double x, double y, double heading, double life, int rgb, double strength)
		{
			this.kind = Checks.notNull(kind, "kind");
			Checks.above(life, 0, "life");
			this.x = x;
			this.y = y;
			this.heading = heading;
			this.life = life;
			this.rgb = rgb;
			this.strength = Motion.clamp(strength);
		}

		/**
		 * WHAT: How far through its life it is, from 0 to 1.
		 * FUNCTION: age / life, clamped.
		 * WHY: Footprints fade and ripples spread by this.
		 * PRE: None.
		 * POST: Nothing changes.
		 * RETURN: 0 to 1
		 * THROWS: Nothing.
		 */
		double progress()
		{
			return Motion.clamp(age / life);
		}
	}

	private final List<Mark> live = new ArrayList<>();

	/**
	 * WHAT: The marks on the ground right now.
	 * FUNCTION: Returns the list.
	 * WHY: The overlay draws from it, and tests check it.
	 * PRE: Client thread.
	 * POST: Nothing changes.
	 * RETURN: the live list itself (not a copy), so only read it
	 * THROWS: Nothing.
	 */
	List<Mark> getLive()
	{
		return live;
	}

	/**
	 * WHAT: Presses a footprint into the ground.
	 * FUNCTION: Adds a FOOTPRINT mark, first dropping the oldest mark if the list is full.
	 * WHY: Snow and sand keep your trail for a while.
	 * PRE: Client thread. seconds is how long it lasts; strength is how dark it starts, 0 to 1.
	 * POST: One footprint is added.
	 * RETURN: Nothing.
	 * THROWS: IllegalArgumentException if seconds isn't above 0.
	 */
	void footprint(double x, double y, double heading, double seconds, int rgb, double strength)
	{
		add(new Mark(Kind.FOOTPRINT, x, y, heading, seconds, rgb, strength));
	}

	/**
	 * WHAT: Starts a ripple spreading on water.
	 * FUNCTION: Adds a RIPPLE mark lasting RIPPLE_SECONDS, first dropping the oldest mark if the list is full.
	 * WHY: Water answers footsteps, splashes and arrivals.
	 * PRE: Client thread. strength is how bright it starts, 0 to 1.
	 * POST: One ripple is added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void ripple(double x, double y, int rgb, double strength)
	{
		add(new Mark(Kind.RIPPLE, x, y, 0, RIPPLE_SECONDS, rgb, strength));
	}

	/**
	 * WHAT: Adds a mark, making room first.
	 * FUNCTION: When the list is at MAX_MARKS, removes the oldest (the first) before adding.
	 * WHY: A long walk through snow shouldn't pile up marks without end; the oldest footprints are the faintest.
	 * PRE: Client thread; mark isn't null.
	 * POST: The mark is in the list, which holds at most MAX_MARKS.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void add(Mark mark)
	{
		if (live.size() >= MAX_MARKS)
		{
			live.remove(0);
		}
		live.add(mark);
	}

	/**
	 * WHAT: Ages every mark by dt seconds and removes the finished ones.
	 * FUNCTION: The step is capped at MAX_STEP; each mark ages and is removed once its life is over.
	 * WHY: Called once a frame with real time.
	 * PRE: Client thread. dt is 0 or more; anything else is treated as 0.
	 * POST: Marks have aged; finished ones are gone.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void update(double dt)
	{
		double step = dt > 0 ? Math.min(dt, MAX_STEP) : 0;
		Iterator<Mark> it = live.iterator();
		while (it.hasNext())
		{
			Mark mark = it.next();
			mark.age += step;
			if (mark.age >= mark.life)
			{
				it.remove();
			}
		}
	}

	/**
	 * WHAT: Removes every mark at once.
	 * FUNCTION: Empties the list.
	 * WHY: For logging out, hopping or a new area.
	 * PRE: Client thread.
	 * POST: No marks are left.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void clear()
	{
		live.clear();
	}
}
