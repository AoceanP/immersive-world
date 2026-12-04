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

/**
 * WHAT: Turns someone's smooth movement into footsteps, and notices when they appear somewhere new.
 * FUNCTION: update() is fed their position every frame:
 * 1. a jump of TELEPORT_UNITS or more in one frame (or the first position after expectArrival()) is an ARRIVAL;
 * 2. otherwise the distance walked adds up, and every STEP_UNITS is a STEP, alternating left and right feet;
 * 3. a smoothed speed says whether they're running.
 * WHY: The game moves people smoothly between tiles, with no footstep events. Spacing steps by distance makes walking
 * and running both look right, and works the same for you, other players and NPCs.
 * PRE: Positions are local units (a tile is 128); dt is seconds. No client is needed, so it's unit tested.
 * POST: Remembers the last position, distance, foot and speed.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class Walker
{
	/** Distance between footsteps, in local units (a little over half a tile). */
	static final double STEP_UNITS = 72;
	/** A jump this far in one frame is a teleport, not a step: three tiles. */
	static final double TELEPORT_UNITS = 384;
	/** Speed from which someone counts as running, in local units per second (walking is about 213, running 427). */
	static final double RUN_SPEED = 320;
	/** How much of the new speed goes into the smoothed speed each frame. */
	static final double SPEED_BLEND = 0.2;

	/**
	 * WHAT: What update() noticed.
	 * FUNCTION: STEP is a footstep; ARRIVAL is appearing somewhere new.
	 * WHY: The effects are different.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	enum Type
	{
		STEP, ARRIVAL
	}

	/**
	 * WHAT: One footstep or arrival.
	 * FUNCTION: Plain final fields.
	 * WHY: The effects need the spot, the heading, which foot and whether they're running.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	static final class Step
	{
		final Type type;
		// Where it happened, in local units.
		final double x;
		final double y;
		// Which way they're facing, in radians (0 is east, turning towards north).
		final double heading;
		// True for the left foot.
		final boolean left;
		// True when moving at running speed.
		final boolean running;

		/**
		 * WHAT: Makes a step.
		 * FUNCTION: Stores the values.
		 * WHY: Built by update().
		 * PRE: type isn't null.
		 * POST: Not applicable.
		 * RETURN: Nothing (a constructor).
		 * THROWS: Nothing.
		 */
		Step(Type type, double x, double y, double heading, boolean left, boolean running)
		{
			this.type = type;
			this.x = x;
			this.y = y;
			this.heading = heading;
			this.left = left;
			this.running = running;
		}
	}

	// The last position seen, and whether there is one yet.
	private double lastX;
	private double lastY;
	private boolean started;
	// Distance walked since the last step, the heading, the next foot and the smoothed speed.
	private double travelled;
	private double heading;
	private boolean left;
	private double speed;
	// True when the next first position should count as an arrival.
	private boolean arriving;

	/**
	 * WHAT: Forgets where they were.
	 * FUNCTION: Clears the position, distance and speed.
	 * WHY: After a new area loads, the old position means nothing.
	 * PRE: None.
	 * POST: The next update() only records the position.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void reset()
	{
		started = false;
		travelled = 0;
		speed = 0;
	}

	/**
	 * WHAT: Makes the next first position count as an arrival.
	 * FUNCTION: Resets, then sets a flag that update() reads once.
	 * WHY: A teleport to a far place loads a new area, which resets everything, so the jump itself is never seen.
	 * PRE: None.
	 * POST: The next update() reports an ARRIVAL.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void expectArrival()
	{
		reset();
		arriving = true;
	}

	/**
	 * WHAT: Whether they're moving at running speed.
	 * FUNCTION: Compares the smoothed speed with RUN_SPEED.
	 * WHY: Running kicks up more.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when running
	 * THROWS: Nothing.
	 */
	boolean isRunning()
	{
		return speed >= RUN_SPEED;
	}

	/**
	 * WHAT: Feeds in this frame's position and reports a step or arrival.
	 * FUNCTION:
	 * 1. The first position is recorded; it's an ARRIVAL if expectArrival() was called.
	 * 2. A jump of TELEPORT_UNITS or more is an ARRIVAL, and walking starts again from there.
	 * 3. Otherwise the speed is blended in, the heading follows the movement, and the distance adds up; each
	 * STEP_UNITS walked is a STEP on the other foot. A long frame never makes more than one step.
	 * WHY: Called every frame for each walker.
	 * PRE: dt is the frame time in seconds, 0 or more.
	 * POST: The position, distance, foot and speed are updated.
	 * RETURN: the step or arrival, or null when there's nothing to show this frame
	 * THROWS: Nothing.
	 */
	Step update(double x, double y, double dt)
	{
		if (!started)
		{
			started = true;
			lastX = x;
			lastY = y;
			if (arriving)
			{
				arriving = false;
				return new Step(Type.ARRIVAL, x, y, heading, left, false);
			}
			return null;
		}
		double dx = x - lastX;
		double dy = y - lastY;
		double distance = Math.hypot(dx, dy);
		lastX = x;
		lastY = y;
		if (distance >= TELEPORT_UNITS)
		{
			travelled = 0;
			speed = 0;
			return new Step(Type.ARRIVAL, x, y, heading, left, false);
		}
		if (dt > 0)
		{
			speed += (distance / dt - speed) * SPEED_BLEND;
		}
		if (distance <= 0)
		{
			return null;
		}
		heading = Math.atan2(dy, dx);
		travelled += distance;
		if (travelled < STEP_UNITS)
		{
			return null;
		}
		travelled = Math.min(travelled - STEP_UNITS, STEP_UNITS);
		left = !left;
		return new Step(Type.STEP, x, y, heading, left, isRunning());
	}
}
