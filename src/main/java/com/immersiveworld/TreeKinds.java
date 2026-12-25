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

import com.immersiveworld.hd.TreeLook;
import java.util.Set;

/** Trees whose name or colours say the wrong thing, by object id. Each was picked from a picture of its model. */
final class TreeKinds
{
	/** Bare trunks with green bark, sick farm trees with no leaves yet, and two pink jungle plants. */
	private static final Set<Integer> BARE_TRUNKS = Set.of(3514, 3517, 3888, 3889, 3892, 4048, 4049, 4050, 4051, 4053,
		4054, 5045, 8037, 8038, 8039, 8065, 8066, 8067, 12895, 12896, 13847, 13848, 14843, 14884, 15414, 29772, 39676,
		39677, 39678, 42649, 50787, 50788, 50935, 57511, 57512, 57513, 57514, 57516, 57812, 57813);
	/** Firs, pines and potted cypresses the game just calls "Tree" or "Potted Tree". */
	private static final Set<Integer> NEEDLE_TREES = Set.of(3879, 3881, 3882, 3883, 3928, 16264, 16265, 34486, 34487,
		34488, 36674, 36676, 36679, 37975, 40716, 40752, 46328, 46514, 46515, 54990, 58199);
	/** Rainforest trees with a leafy roof, not fronds. */
	private static final Set<Integer> LEAFY_TREES = Set.of(50937, 57515, 57517, 57518, 57519, 57520, 57521, 57522);

	/** Not used: this only holds helpers. */
	private TreeKinds()
	{
	}

	/** Whether an object is a bare trunk, whatever its colours say. */
	static boolean isBare(int id)
	{
		return BARE_TRUNKS.contains(id);
	}

	/** What a tree drops: byName, unless its id says better. */
	static TreeLook lookOf(int id, TreeLook byName)
	{
		return NEEDLE_TREES.contains(id) ? TreeLook.PINE : LEAFY_TREES.contains(id) ? TreeLook.TREE : byName;
	}
}
