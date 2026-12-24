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

import com.immersiveworld.kit.core.Motion;
import com.immersiveworld.kit.particles.PathMemory;

/**
 * One moving thing in the HD look: a leaf, a spark, a ring on the water. Each kind is a class of its own that says how
 * it moves and how it's drawn, so everything about a leaf is in one place. Positions are in local units (128 to a
 * tile), z is the height above the ground, and time is in seconds.
 */
abstract class Bit
{
	/** How long things on the ground take to fade out at the end, in seconds. */
	private static final double REST_FADE = 0.5;
	/** How much speed is kept on landing, and how quickly the rest is lost after. */
	private static final double REST_GRIP = 0.6;
	private static final double REST_SLOWING = 7;

	/** Where it is, and how fast it moves each second. */
	double x;
	double y;
	double z;
	double vx;
	double vy;
	double vz;
	/** How hard it's pulled down, and how quickly the air slows it. */
	double gravity;
	double drag;
	/** How long it has lived, and how long it will. */
	double age;
	double life = 1;
	/** Its colour, size and how strong it is. */
	int rgb = Paints.PURE_WHITE;
	double size = 1;
	double alpha = 1;
	/** How it's turned on screen and flipped over, and how fast each changes. */
	double spin;
	double spinRate;
	double flip;
	double flipRate;
	/** A random turn that keeps things of one kind out of step. */
	double phase;
	/** How far from you it's gone completely, in local units; 0 for things that don't fade with distance. */
	double edge;
	/** Whether edge is measured as a circle instead of a square. */
	boolean round;
	/** Where it has been, for the kinds that leave a ribbon. */
	PathMemory path;
	/** Whether it has come to rest on the ground. */
	boolean resting;
	/** Whether it's finished and can be dropped. */
	boolean dead;
	/** How long to trust whether it was hidden, in seconds (0 checks every frame), when that was, and the answer. */
	double checkEvery;
	double checkedAt = -1;
	boolean covered;
	/** Where it was last seen on screen. */
	final Seen seen = new Seen();

	/** A thing at a spot, turned at random so no two match. */
	Bit(HdField field, double x, double y, double z)
	{
		this.x = x;
		this.y = y;
		this.z = z;
		spin = field.turn();
		flip = field.turn();
		phase = field.turn();
	}

	/** Gives it a speed. */
	final void going(double speedX, double speedY, double speedZ)
	{
		vx = speedX;
		vy = speedY;
		vz = speedZ;
	}

	/** Gives it a speed outward along a heading, and up. */
	final void thrown(double heading, double speed, double up)
	{
		going(Math.cos(heading) * speed, Math.sin(heading) * speed, up);
	}

	/** Makes it remember its last few spots, for a ribbon. */
	final void remember(int spots)
	{
		path = new PathMemory(spots);
	}

	/** Ages it, moves it and remembers where it went. */
	final void step(HdField field, double dt)
	{
		age += dt;
		if (age >= life)
		{
			dead = true;
			return;
		}
		move(field, dt);
		if (path != null)
		{
			path.record(x, y, z, age);
		}
	}

	/** Moves it by dt seconds. Most kinds just fly; the light ones ride the wind instead. */
	void move(HdField field, double dt)
	{
		if (resting)
		{
			slide(dt);
			return;
		}
		fly(dt);
		if (z < 0)
		{
			land(field);
		}
	}

	/** Slides to a stop along the ground. */
	final void slide(double dt)
	{
		double slow = Math.exp(-REST_SLOWING * dt);
		vx *= slow;
		vy *= slow;
		x += vx * dt;
		y += vy * dt;
	}

	/** Plain flight: gravity, air and speed. */
	final void fly(double dt)
	{
		vz -= gravity * dt;
		if (drag > 0)
		{
			double slow = Math.exp(-drag * dt);
			vx *= slow;
			vy *= slow;
			vz *= slow;
		}
		x += vx * dt;
		y += vy * dt;
		z += vz * dt;
		spin += spinRate * dt;
		flip += flipRate * dt;
	}

	/** What happens when it reaches the ground: it slides to a stop there, unless a kind does something else. */
	void land(HdField field)
	{
		stayLow();
		vx *= REST_GRIP;
		vy *= REST_GRIP;
		spinRate = 0;
		flipRate = 0;
		resting = true;
	}

	/** Keeps it from sinking into the ground, without stopping it. */
	final void stayLow()
	{
		z = 0;
		vz = 0;
	}

	/** Turns the way it's going, by so many radians a second. */
	final void bend(double turnRate, double dt)
	{
		double cos = Math.cos(turnRate * dt);
		double sin = Math.sin(turnRate * dt);
		double turned = vx * cos - vy * sin;
		vy = vx * sin + vy * cos;
		vx = turned;
	}

	/** Its age as a share of its life, 0 to 1. */
	final double done()
	{
		return age / life;
	}

	/** Full strength until its last half second, then fading. */
	final double restFade()
	{
		return Motion.clamp((life - age) / REST_FADE);
	}

	/** Whether it draws anything flat on the ground, such as a shadow, a ring or a pool of light. */
	boolean marksGround(HdCanvas canvas)
	{
		return false;
	}

	/** The height of the spot that must be in sight for what it draws on the ground to show. */
	double groundSight()
	{
		return 0;
	}

	/** Draws what lies flat on the ground, under everything else. */
	void drawGround(HdCanvas canvas)
	{
	}

	/** Whether it draws anything above the ground. */
	boolean standsUp()
	{
		return true;
	}

	/** Draws the thing itself where it was seen. */
	void draw(HdCanvas canvas, Seen at)
	{
	}
}
