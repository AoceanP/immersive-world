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

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.runelite.api.Client;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.Model;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.model.Jarvis;

/** Stand-ins for the game's own things, for tests. */
final class Fakes
{
	/** The size of the game's scene in tiles, and its levels. */
	private static final int SCENE_TILES = 104;
	private static final int SCENE_LEVELS = 4;

	/** Not used: this only holds helpers. */
	private Fakes()
	{
	}

	/** A stand-in that answers each method by its name; a Supplier is asked each time. Others give false, 0 or null. */
	static <T> T fake(Class<T> type, Map<String, Object> answers)
	{
		Class<?>[] types =
		{
			type
		};
		return type.cast(Proxy.newProxyInstance(Fakes.class.getClassLoader(), types, (proxy, method, args) ->
		{
			if (method.getName().equals("equals"))
			{
				return proxy == args[0];
			}
			if (method.getName().equals("hashCode"))
			{
				return System.identityHashCode(proxy);
			}
			Object answer = answers.get(method.getName());
			if (answer instanceof Supplier)
			{
				answer = ((Supplier<?>) answer).get();
			}
			return answer != null ? answer : nothing(method);
		}));
	}

	/** What a method answers when a test didn't say. */
	private static Object nothing(Method method)
	{
		Class<?> type = method.getReturnType();
		if (type == boolean.class)
		{
			return false;
		}
		if (type == float.class)
		{
			return 0f;
		}
		if (type == double.class)
		{
			return 0d;
		}
		if (type == long.class)
		{
			return 0L;
		}
		return type.isPrimitive() && type != void.class ? 0 : null;
	}

	/** A flat piece of the world, this high; the game counts heights downwards. */
	static WorldView flatWorld(int height)
	{
		return flatWorld(height, null);
	}

	/** The same, with things standing on it. */
	static WorldView flatWorld(int height, Scene scene)
	{
		int[][][] heights = new int[SCENE_LEVELS][SCENE_TILES + 1][SCENE_TILES + 1];
		for (int[][] level : heights)
		{
			for (int[] row : level)
			{
				java.util.Arrays.fill(row, -height);
			}
		}
		Map<String, Object> answers = new HashMap<>();
		answers.put("getTileHeights", heights);
		answers.put("getTileSettings", new byte[SCENE_LEVELS][SCENE_TILES][SCENE_TILES]);
		answers.put("getSizeX", SCENE_TILES);
		answers.put("getSizeY", SCENE_TILES);
		answers.put("getTileHeight", -height);
		answers.put("contains", true);
		answers.put("isTopLevel", true);
		answers.put("getScene", scene);
		answers.put("worldEntities", fake(IndexedObjectSet.class, Map.of("iterator", List.of().iterator())));
		return fake(WorldView.class, answers);
	}

	/** What a client answers with its camera south of a spot, above it and looking down at it. */
	static Map<String, Object> camera(WorldView world, double x, double y, boolean gpu)
	{
		Map<String, Object> answers = new HashMap<>();
		answers.put("getTopLevelWorldView", world);
		answers.put("getWorldView", world);
		answers.put("isGpu", gpu);
		answers.put("getCameraFpX", (float) x + 0.4f);
		answers.put("getCameraFpY", (float) y - 1200.3f);
		answers.put("getCameraFpZ", -1100.6f);
		answers.put("getCameraFpPitch", (float) (Math.PI / 4));
		answers.put("getCameraFpYaw", 0.03f);
		answers.put("getCameraX", (int) x);
		answers.put("getCameraY", (int) y - 1200);
		answers.put("getCameraZ", -1100);
		answers.put("getCameraPitch", 2048);
		answers.put("getCameraYaw", 78);
		answers.put("getScale", 700);
		answers.put("getViewportWidth", 765);
		answers.put("getViewportHeight", 503);
		answers.put("getViewportXOffset", 4);
		answers.put("getViewportYOffset", 4);
		answers.put("getCanvasWidth", 773);
		answers.put("getCanvasHeight", 511);
		return answers;
	}

	/** A client that answers this. */
	static Client client(Map<String, Object> answers)
	{
		return fake(Client.class, answers);
	}

	/** A model with corners at these points, given as x, height and z in turn. */
	static Model shape(double... points)
	{
		int count = points.length / 3;
		float[] xs = new float[count];
		float[] ys = new float[count];
		float[] zs = new float[count];
		for (int i = 0; i < count; i++)
		{
			xs[i] = (float) points[i * 3];
			ys[i] = (float) -points[i * 3 + 1];
			zs[i] = (float) points[i * 3 + 2];
		}
		return fake(Model.class, Map.of("getVerticesX", xs, "getVerticesY", ys, "getVerticesZ", zs, "getVerticesCount",
			count));
	}

	/** A tile with a wall on it, four tiles wide, facing south. Like the game's, its outline follows the camera. */
	static Tile wall(Client client, WorldView world, int x, int y, int tall)
	{
		int wide = 2 * Ground.TILE_SIZE;
		Model flat = shape(-wide, 0, 0, wide, 0, 0, -wide, tall, 0, wide, tall, 0);
		Model model = fake(Model.class, Map.of("getVerticesX", flat.getVerticesX(), "getVerticesY",
			flat.getVerticesY(), "getVerticesZ", flat.getVerticesZ(), "getVerticesCount", 4, "getFaceCount", 2,
			"getFaceIndices1", IntStream.of(0, 1).toArray(), "getFaceIndices2", IntStream.of(1, 3).toArray(),
			"getFaceIndices3", IntStream.of(2, 2).toArray(), "getModelHeight", tall));
		int ground = world.getTileHeight(x, y, 0);
		Map<String, Object> wall = new HashMap<>(Map.of("getRenderable1", model, "getLocalLocation",
			new LocalPoint(x, y, WorldView.TOPLEVEL), "getX", x, "getY", y, "getZ", ground));
		wall.put("getConvexHull", (Supplier<Object>) () ->
		{
			int[] across = new int[4];
			int[] down = new int[4];
			Perspective.modelToCanvas(client, world, 4, x, y, ground, 0, model.getVerticesX(), model.getVerticesZ(),
				model.getVerticesY(), across, down);
			return Jarvis.convexHull(across, down);
		});
		Point at = new Point(x / Ground.TILE_SIZE, y / Ground.TILE_SIZE);
		return fake(Tile.class, Map.of("getWallObject", fake(WallObject.class, wall), "getSceneLocation", at));
	}

	/** An object with a model, that says it's this tall. */
	static Renderable standing(Model model, int says)
	{
		return fake(Renderable.class, Map.of("getModel", model, "getModelHeight", says));
	}
}
