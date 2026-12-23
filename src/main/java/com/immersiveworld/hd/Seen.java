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

import com.immersiveworld.kit.paint.ParticlePainter;

/** Where a spot in the world shows on screen, and how big the world is there. Reused, so drawing makes no garbage. */
public final class Seen
{
	/** The spot on screen, in pixels. */
	double x;
	double y;
	/** How far the spot is from the camera, in local units. */
	double depth;
	/** How many pixels one local unit is there. */
	double perUnit;
	/** How much bigger or smaller than normal to draw things sized in pixels there. */
	double scale = 1;

	/** Stores what an Eye saw, and works out the scale from the pixels in a unit. */
	public void set(double screenX, double screenY, double far, double pixelsPerUnit)
	{
		x = screenX;
		y = screenY;
		depth = far;
		perUnit = pixelsPerUnit;
		scale = ParticlePainter.lensScale(pixelsPerUnit);
	}

	/** The spot's x on screen, in pixels. */
	public double getX()
	{
		return x;
	}

	/** The spot's y on screen, in pixels. */
	public double getY()
	{
		return y;
	}

	/** How far the spot is from the camera, in local units. */
	public double getDepth()
	{
		return depth;
	}
}
