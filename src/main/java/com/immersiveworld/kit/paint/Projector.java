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
package com.immersiveworld.kit.paint;

import java.awt.geom.Point2D;

/**
 * WHAT: How a plugin turns a spot in the game world into a spot on the screen.
 * FUNCTION: One method, project(), given the spot in the plugin's own local units (x and y across the ground, z up
 * from it). It returns the screen point, or null when the spot can't be projected: off screen or behind the camera.
 * Hiding behind walls is not its job: the plugin checks that itself before drawing, so trail tails, puff edges
 * and ring points near a wall still project as they do today.
 * WHY: The painter has to measure sizes in the world (a puff's radius, a ring on the ground) and find the ground
 * under a particle, but only the plugin knows its camera, its world view and what hides what. A lambda keeps the
 * painter free of the game client, so it can be tested on a plain picture.
 * PRE: Called on the client thread while rendering.
 * POST: Not applicable.
 * RETURN: Not applicable.
 * THROWS: Not applicable.
 */
@FunctionalInterface
public interface Projector
{
	/**
	 * WHAT: The screen point for a spot in the world.
	 * FUNCTION: Whatever the plugin does: usually Perspective.localToCanvas on its world view. A plugin moving onto
	 * the kit keeps its own rounding (World casts x, y and z to whole units first) so nothing moves by a pixel.
	 * WHY: See the interface.
	 * PRE: x, y and z are in the plugin's local units.
	 * POST: Nothing changes.
	 * RETURN: the point on screen in pixels, or null if the spot isn't drawn
	 * THROWS: Nothing; a plugin's projector must not throw.
	 */
	Point2D project(double x, double y, double z);
}
