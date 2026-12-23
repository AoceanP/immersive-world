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

import com.immersiveworld.kit.core.Checks;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

/**
 * Everything alive in the HD look right now, with the wind that moves it and the dice that vary it. Things are added
 * by Steps and Places, moved once a frame by update() and drawn by draw(): what lies on the ground first, then the
 * rest from far to near. A limit keeps busy places quick.
 */
public final class HdField
{
	/** The longest step update() takes, so a frozen client doesn't fling everything away. */
	static final double MAX_STEP = 0.1;
	/** The most footprints kept; the oldest go first. They have their own list, so they never crowd out the rest. */
	static final int MAX_PRINTS = 120;
	/** Draws far things first, so near ones cover them. */
	private static final Comparator<Bit> FAR_FIRST = (a, b) -> Double.compare(b.seen.depth, a.seen.depth);

	/** What's alive, what's queued for a moment later, and the footprints. */
	private final List<Bit> bits = new ArrayList<>();
	private final List<Later> queue = new ArrayList<>();
	private final List<Later> ready = new ArrayList<>();
	private final Deque<Print> prints = new ArrayDeque<>();
	/** The things showing this frame, kept between frames so drawing makes no garbage. */
	private final List<Bit> showing = new ArrayList<>();
	private final Wind wind = new Wind();
	private final Random dice;
	private int limit = 1;
	/** How far from you new things fade out, and whether that's a circle; see Bit. */
	private double edge;
	private boolean round;

	/** Something to do in a moment, such as the second ring of a splash. */
	private static final class Later
	{
		private double wait;
		private final double edge;
		private final boolean round;
		private final Runnable action;

		/** Remembers what to do, when, and how far away it fades. */
		private Later(double wait, double edge, boolean round, Runnable action)
		{
			this.wait = wait;
			this.edge = edge;
			this.round = round;
			this.action = action;
		}
	}

	/** An empty field whose dice start from seed. */
	public HdField(long seed)
	{
		dice = new Random(seed);
	}

	/** Sets the most things alive at once. */
	public void setLimit(int most)
	{
		limit = Checks.atLeast(most, 1, "most");
	}

	/** Makes everything added from now on fade out this far from you, in a circle or a square; 0 for no fading. */
	public void setEdge(double reach, boolean circle)
	{
		edge = reach;
		round = circle;
	}

	/** How many more things fit in this share of the limit, 0 or less when it's full. */
	public long roomIn(double share)
	{
		return Math.round(limit * share) - bits.size();
	}

	/** Adds a thing if there's room. Returns whether there was. */
	boolean add(Bit bit)
	{
		if (bits.size() >= limit)
		{
			return false;
		}
		bit.edge = edge;
		bit.round = round;
		bits.add(bit);
		return true;
	}

	/** Adds a footprint, dropping the oldest when there are too many. */
	void addPrint(Print print)
	{
		if (prints.size() >= MAX_PRINTS)
		{
			prints.removeFirst();
		}
		prints.addLast(print);
	}

	/** Does something in a moment. */
	void after(double seconds, Runnable action)
	{
		if (queue.size() < limit)
		{
			queue.add(new Later(seconds, edge, round, action));
		}
	}

	/** Moves everything on by dt seconds and drops what's finished. */
	public void update(double dt)
	{
		double step = dt > 0 ? Math.min(dt, MAX_STEP) : 0;
		wind.blow(step);
		runLater(step);
		int alive = bits.size();
		for (int i = 0; i < alive; i++)
		{
			Bit bit = bits.get(i);
			if (!bit.dead)
			{
				setEdge(bit.edge, bit.round);
				move(bit, step);
			}
		}
		bits.removeIf(bit -> bit.dead);
		for (Print print : prints)
		{
			print.step(this, step);
		}
		prints.removeIf(print -> print.dead);
		setEdge(0, false);
	}

	/** Moves a thing on. One that goes wrong is dropped, so it can't stop the rest again next frame. */
	private void move(Bit bit, double step)
	{
		boolean fine = false;
		try
		{
			bit.step(this, step);
			fine = true;
		}
		finally
		{
			bit.dead |= !fine;
		}
	}

	/** Does whatever is due now. Each action leaves the queue first, so one that goes wrong only does so once. */
	private void runLater(double step)
	{
		ready.clear();
		for (Later later : queue)
		{
			later.wait -= step;
			if (later.wait <= 0)
			{
				ready.add(later);
			}
		}
		queue.removeAll(ready);
		for (Later later : ready)
		{
			setEdge(later.edge, later.round);
			later.action.run();
		}
	}

	/** Draws everything, running each piece through guard so one bad piece can't spoil the frame. */
	public void draw(HdCanvas canvas, Consumer<Runnable> guard)
	{
		Checks.notNull(canvas, "canvas");
		Checks.notNull(guard, "guard");
		for (Print print : prints)
		{
			guard.accept(() -> canvas.layDown(print));
		}
		showing.clear();
		for (Bit bit : bits)
		{
			if (bit.marksGround(canvas))
			{
				guard.accept(() -> canvas.layDown(bit));
			}
			if (bit.standsUp() && canvas.sees(bit))
			{
				showing.add(bit);
			}
		}
		showing.sort(FAR_FIRST);
		for (Bit bit : showing)
		{
			guard.accept(() -> canvas.standUp(bit));
		}
	}

	/** Drops everything at once, for a new area or a changed setting. */
	public void clear()
	{
		bits.clear();
		queue.clear();
		prints.clear();
		showing.clear();
		wind.forget();
		setEdge(0, false);
	}

	/** Whether there's nothing to draw. */
	public boolean isEmpty()
	{
		return bits.isEmpty() && prints.isEmpty();
	}

	/** How many things are alive, footprints not counted. */
	int size()
	{
		return bits.size();
	}

	/** The wind that blows through everything here. */
	public Wind getWind()
	{
		return wind;
	}

	/** What's alive now, for tests. */
	List<Bit> getBits()
	{
		return bits;
	}

	/** The footprints now, for tests. */
	Deque<Print> getPrints()
	{
		return prints;
	}

	/** A random number between two others. */
	public double between(double low, double high)
	{
		return low + dice.nextDouble() * (high - low);
	}

	/** A random number up to reach either side of 0. */
	public double near(double reach)
	{
		return between(-reach, reach);
	}

	/** A random direction, in radians. */
	double turn()
	{
		return between(0, 2 * Math.PI);
	}

	/** Either -1 or 1. */
	double side()
	{
		return dice.nextBoolean() ? 1 : -1;
	}

	/** True this share of the time. */
	public boolean chance(double share)
	{
		return dice.nextDouble() < share;
	}

	/** One of the colours, at random. */
	int pick(int... colours)
	{
		return colours[dice.nextInt(colours.length)];
	}
}
