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

import java.util.ArrayList;
import java.util.List;

/**
 * The light fires throw on the ground: one flickering pool for each fire. Every fire nearby is kept lit each frame, and
 * a light nobody keeps lit fades out, so no fire goes dark and none is lit twice.
 */
public final class Lamps
{
	/** How long a light burns on after it was last kept lit, in seconds, so one slow frame doesn't dim it. */
	private static final double BURN_ON = 0.3;
	/** How fast a light comes up and fades, in full strengths per second. */
	private static final double FADE_PACE = 1.6;
	private static final int FIRE_COLOUR = 0xFF9A3C;
	/** The strength of a light at a normal density. */
	private static final double FULL_STRENGTH = 0.27;

	private final List<Lamp> lamps = new ArrayList<>();

	/** Keeps a fire's light on for this frame, and lights it if it's new. A size of 1 is a usual fire. */
	public void keep(HdField field, double x, double y, double top, double size, double amount)
	{
		lamps.removeIf(lamp -> lamp.dead);
		Lamp light = null;
		for (Lamp lamp : lamps)
		{
			if (lamp.x == x && lamp.y == y)
			{
				light = lamp;
			}
		}
		if (light == null)
		{
			light = new Lamp(field, x, y, (60 + 0.7 * Math.min(top, 220)) * size);
			light.source = top + 10;
			if (field.add(light))
			{
				lamps.add(light);
			}
		}
		light.fullStrength = FULL_STRENGTH * Math.min(1, amount);
		light.burning = BURN_ON;
	}

	/** Forgets every light, for when the field is cleared. */
	public void clear()
	{
		lamps.clear();
	}

	/** One fire's light. It lasts as long as it's kept burning, and wavers in size and strength like a flame. */
	static final class Lamp extends Rings.Pool
	{
		private final double fullSize;
		private double fullStrength;
		private double burning;
		private double glow;

		/** A light this wide, dark at first. */
		private Lamp(HdField field, double x, double y, double wide)
		{
			super(field, x, y, wide, FIRE_COLOUR, 0, Double.POSITIVE_INFINITY);
			fullSize = wide;
		}

		/** Comes up or fades with whether it is kept lit, and flickers. */
		@Override
		void move(HdField field, double dt)
		{
			super.move(field, dt);
			burning -= dt;
			glow = Math.min(1, glow + (burning > 0 ? FADE_PACE : -FADE_PACE) * dt);
			dead = glow <= 0;
			double flicker = 0.5 * Math.sin(age * 7.3 + phase) + 0.3 * Math.sin(age * 12.9 + phase * 2)
				+ 0.2 * Math.sin(age * 21.7 + phase * 3);
			alpha = fullStrength * glow * (1 + 0.22 * flicker);
			size = fullSize * (1 + 0.06 * flicker);
		}

		/** As strong as the flame is now, with no swelling and fading of its own. */
		@Override
		double shown()
		{
			return alpha;
		}
	}
}
