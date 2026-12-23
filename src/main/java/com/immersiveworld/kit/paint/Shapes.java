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

import java.awt.geom.Path2D;

/**
 * WHAT: Outlines for particles that need a real shape: here, a broad leaf.
 * FUNCTION: The outline lies along the x axis with its tip at x = 1, so a painter can translate, rotate and scale it
 * to the particle.
 * WHY: An oval reads as a blob; a leaf shape reads as a leaf. Each call builds a fresh path because a Path2D can be
 * changed: a plugin builds the ones it needs once and keeps them.
 * PRE: None.
 * POST: Not applicable.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
public final class Shapes
{
	/** Where a broad leaf's base sits on the x axis. */
	public static final double LEAF_BASE = -1;
	/** Where a broad leaf's tip sits on the x axis. */
	public static final double LEAF_TIP = 1;
	/** How far toward the base a broad leaf's curve control points sit. */
	public static final double LEAF_BACK_CONTROL = -0.75;
	/** How far toward the tip a broad leaf's curve control points sit. */
	public static final double LEAF_FRONT_CONTROL = 0.3;
	/** How far either side of the middle a broad leaf's curve control points sit (the edge reaches 0.45). */
	public static final double LEAF_BULGE = 0.6;

	/**
	 * WHAT: Not used: the class only holds static helpers.
	 * FUNCTION: Private, so nobody makes one.
	 * WHY: Keeps the class a plain toolbox.
	 * PRE: None.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	private Shapes()
	{
	}

	/**
	 * WHAT: A broad leaf: pointed at both ends and full in the middle.
	 * FUNCTION: Two cubic curves from the base at x = -1 to the tip at x = 1, one bulging up and one down.
	 * WHY: Most trees' leaves; from Immersive World.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: a new outline
	 * THROWS: Nothing.
	 */
	public static Path2D broadLeaf()
	{
		Path2D leaf = new Path2D.Double();
		leaf.moveTo(LEAF_BASE, 0);
		leaf.curveTo(LEAF_BACK_CONTROL, -LEAF_BULGE, LEAF_FRONT_CONTROL, -LEAF_BULGE, LEAF_TIP, 0);
		leaf.curveTo(LEAF_FRONT_CONTROL, LEAF_BULGE, LEAF_BACK_CONTROL, LEAF_BULGE, LEAF_BASE, 0);
		leaf.closePath();
		return leaf;
	}
}
