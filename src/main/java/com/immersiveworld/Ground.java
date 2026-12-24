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

import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.Scene;
import net.runelite.api.SceneTileModel;
import net.runelite.api.SceneTilePaint;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/**
 * WHAT: Reads the scene to find what kind of ground each tile is, and remembers the answers.
 * FUNCTION:
 * 1. read() gathers one tile's floor ids, shape, colour and texture into a Reading, and classifies it.
 * 2. kindAt() returns just the kind, from a cache that's rebuilt when the scene or plane changes.
 * 3. swampAt() says whether a water tile is swamp, from the same survey.
 * Floor ids are read at the tile's render level, so a bridge deck reads as the bridge, not the river under it.
 * WHY: Footsteps, ripples and ambience all ask about the ground many times a second; the tiles don't change, so each
 * is read once.
 * PRE: Client thread only.
 * POST: Only the cache changes.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
@Singleton
class Ground
{
	/** Local units per tile. */
	static final int TILE_SIZE = 128;
	/** The mark in a tile's settings for a tile nobody can walk on. RuneLite has no name for it. */
	static final int BLOCKED_FLAG = 1;

	private final Client client;

	// The cache: one kind per scene tile, for one plane of one scene. Null entries aren't read yet.
	private Surface.Kind[][] cache;
	// Which cached tiles are swamp water, filled in alongside the kinds.
	private boolean[][] swampCache;
	// Which cached tiles are water from edge to edge, with no bank in them.
	private boolean[][] fullCache;
	private int cachedPlane = -1;
	private int cachedBaseX;
	private int cachedBaseY;

	/**
	 * WHAT: One tile's surface data.
	 * FUNCTION: A plain holder filled by read().
	 * WHY: The debug grid and info box show every field; kindAt() keeps only the kind.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	static final class Reading
	{
		/** World tile and region, for finding the spot again. */
		WorldPoint world;
		int region;
		/** Floor underlay and overlay ids (0 means none). */
		int underlay;
		int overlay;
		/** The tile's shape (0 is a plain square). */
		int shape;
		/** True when the tile is drawn as a shaped model rather than a flat paint. */
		boolean model;
		/** The south-west corner colour, as packed HSL, or Surface.HIDDEN_COLOUR. */
		int hsl = Surface.HIDDEN_COLOUR;
		/** The first texture id, or Surface.NO_TEXTURE. */
		int texture = Surface.NO_TEXTURE;
		/** True when the whole tile is one floor, or every part of it that's drawn is water. */
		boolean full = true;
		/** The kind from Surface.classify(). */
		Surface.Kind kind = Surface.Kind.NONE;

		/**
		 * WHAT: The reading as one log line.
		 * FUNCTION: Joins every field as key=value pairs.
		 * WHY: Easy to search and compare in the debug log.
		 * PRE: None.
		 * POST: Nothing changes.
		 * RETURN: the line
		 * THROWS: Nothing.
		 */
		String line()
		{
			return "region=" + region + " world=" + world + " u=" + underlay + " o=" + overlay + " shape=" + shape
				+ " model=" + model + " tex=" + texture + " h=" + Surface.hue(hsl) + " s=" + Surface.saturation(hsl)
				+ " l=" + Surface.lightness(hsl) + " kind=" + kind.label;
		}
	}

	/**
	 * WHAT: Makes the ground reader.
	 * FUNCTION: Stores the client.
	 * WHY: Injected by RuneLite, one per plugin.
	 * PRE: client isn't null.
	 * POST: The cache is empty.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	@Inject
	Ground(Client client)
	{
		this.client = client;
	}

	/**
	 * WHAT: Forgets every cached tile.
	 * FUNCTION: Drops the kind cache and the swamp and full water flags.
	 * WHY: A new scene or a hop means new tiles.
	 * PRE: Client thread.
	 * POST: The next kindAt() reads again.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void reset()
	{
		cache = null;
		swampCache = null;
		fullCache = null;
		cachedPlane = -1;
	}

	/**
	 * WHAT: The kind of ground at a local spot on the top-level scene.
	 * FUNCTION: Turns the spot into a scene tile and calls kindAt().
	 * WHY: Footsteps and arrivals know a spot, not a tile.
	 * PRE: Client thread.
	 * POST: The cache may fill in.
	 * RETURN: the kind, or NONE outside the scene
	 * THROWS: Nothing.
	 */
	Surface.Kind kindAtLocal(double x, double y)
	{
		WorldView view = client.getTopLevelWorldView();
		if (view == null || x < 0 || y < 0)
		{
			return Surface.Kind.NONE;
		}
		return kindAt(view, (int) x / TILE_SIZE, (int) y / TILE_SIZE);
	}

	/**
	 * WHAT: The kind of ground on one scene tile.
	 * FUNCTION: Rebuilds the cache if the plane or scene moved, then returns the cached kind, reading it
	 * the first time.
	 * WHY: Asked many times a second; reading a tile is cheap but not free.
	 * PRE: Client thread; view isn't null.
	 * POST: The cache may fill in.
	 * RETURN: the kind, or NONE outside the scene
	 * THROWS: Nothing.
	 */
	Surface.Kind kindAt(WorldView view, int sceneX, int sceneY)
	{
		Scene scene = view.getScene();
		Tile[][][] tiles = scene.getTiles();
		int plane = view.getPlane();
		if (plane < 0 || plane >= tiles.length || sceneX < 0 || sceneY < 0 || sceneX >= tiles[plane].length
			|| sceneY >= tiles[plane][sceneX].length)
		{
			return Surface.Kind.NONE;
		}
		if (cache == null || plane != cachedPlane || scene.getBaseX() != cachedBaseX
			|| scene.getBaseY() != cachedBaseY || cache.length != tiles[plane].length)
		{
			cache = new Surface.Kind[tiles[plane].length][tiles[plane][0].length];
			swampCache = new boolean[tiles[plane].length][tiles[plane][0].length];
			fullCache = new boolean[tiles[plane].length][tiles[plane][0].length];
			cachedPlane = plane;
			cachedBaseX = scene.getBaseX();
			cachedBaseY = scene.getBaseY();
		}
		Surface.Kind kind = cache[sceneX][sceneY];
		if (kind == null)
		{
			Reading reading = read(view, sceneX, sceneY);
			kind = reading == null ? Surface.Kind.NONE : reading.kind;
			cache[sceneX][sceneY] = kind;
			swampCache[sceneX][sceneY] = reading != null && reading.texture == Surface.SWAMP_TEXTURE;
			fullCache[sceneX][sceneY] = reading != null && reading.full && kind == Surface.Kind.WATER;
		}
		return kind;
	}

	/**
	 * WHAT: Whether one scene tile is swamp water.
	 * FUNCTION: Calls kindAt() so the tile is read and cached, then returns its swamp flag; tiles outside the scene
	 * are never swamp.
	 * WHY: Swamps are water underfoot, but they get fireflies and mist instead of glints.
	 * PRE: Client thread; view isn't null.
	 * POST: The cache may fill in.
	 * RETURN: true when the tile has the swamp water texture
	 * THROWS: Nothing.
	 */
	boolean swampAt(WorldView view, int sceneX, int sceneY)
	{
		if (kindAt(view, sceneX, sceneY) != Surface.Kind.WATER)
		{
			return false;
		}
		return swampCache[sceneX][sceneY];
	}

	/**
	 * WHAT: Whether one scene tile is water from edge to edge.
	 * FUNCTION: Calls kindAt() so the tile is read and cached, then returns its flag, or false for a tile
	 * outside the scene.
	 * WHY: The game cuts banks and shores through the middle of tiles. Those are water underfoot, but light and rings
	 * put anywhere on them landed on the grass (World #9).
	 * PRE: Client thread; view isn't null.
	 * POST: The cache may fill in.
	 * RETURN: true when it's all water
	 * THROWS: Nothing.
	 */
	boolean fullWaterAt(WorldView view, int sceneX, int sceneY)
	{
		return kindAt(view, sceneX, sceneY) == Surface.Kind.WATER && fullCache[sceneX][sceneY];
	}

	/**
	 * WHAT: Whether every part of a shaped tile that's drawn is water.
	 * FUNCTION: Skips triangles with Surface.HIDDEN_COLOUR and looks for a water texture on each of the others.
	 * WHY: A tile with a bank across it has plain triangles beside its water ones.
	 * PRE: None; either may be null.
	 * POST: Nothing changes.
	 * RETURN: true when at least one is drawn and all that are have a water texture
	 * THROWS: Nothing.
	 */
	static boolean allWater(int[] colours, int[] textures)
	{
		if (colours == null || textures == null)
		{
			return false;
		}
		boolean found = false;
		for (int i = 0; i < Math.min(colours.length, textures.length); i++)
		{
			if (colours[i] == Surface.HIDDEN_COLOUR)
			{
				continue;
			}
			if (!Surface.isWaterTexture(textures[i]))
			{
				return false;
			}
			found = true;
		}
		return found;
	}

	/**
	 * WHAT: Whether a scene tile is close to flat.
	 * FUNCTION: Compares the highest and lowest of its four corners.
	 * WHY: Puddles lay tilted on hillsides, and a pile of snow would stick out of one.
	 * PRE: None; heights may be null, and are [floor][x][y] by corner.
	 * POST: Nothing changes.
	 * RETURN: true when its corners are within most local units of each other, or the heights aren't known
	 * THROWS: Nothing.
	 */
	static boolean isFlat(int[][][] heights, int plane, int x, int y, int most)
	{
		if (heights == null || plane < 0 || plane >= heights.length || x < 0 || y < 0
			|| x + 1 >= heights[plane].length || y + 1 >= heights[plane][x].length)
		{
			return true;
		}
		int[] west = heights[plane][x];
		int[] east = heights[plane][x + 1];
		int highest = Math.max(Math.max(west[y], west[y + 1]), Math.max(east[y], east[y + 1]));
		int lowest = Math.min(Math.min(west[y], west[y + 1]), Math.min(east[y], east[y + 1]));
		return highest - lowest <= most;
	}

	/**
	 * WHAT: Reads one scene tile's surface data.
	 * FUNCTION:
	 * 1. Finds the tile on the view's plane; floor ids are read at its render level, from arrays that can be larger
	 * than the scene, so the offset is half the difference.
	 * 2. Colour comes from the south-west corner of the tile's paint, or the first drawn triangle of a shaped tile;
	 * texture from the paint or the first textured triangle.
	 * 3. Surface.classify() turns it into a kind, unless isUndrawnWater() knows better.
	 * WHY: One place that knows how to read a tile, shared by the cache and the debug grid.
	 * PRE: Client thread; view isn't null.
	 * POST: Nothing changes.
	 * RETURN: the reading, or null when the tile is outside the scene or missing
	 * THROWS: Nothing.
	 */
	Reading read(WorldView view, int sceneX, int sceneY)
	{
		Scene scene = view.getScene();
		Tile[][][] tiles = scene.getTiles();
		int plane = view.getPlane();
		if (plane < 0 || plane >= tiles.length || sceneX < 0 || sceneY < 0 || sceneX >= tiles[plane].length
			|| sceneY >= tiles[plane][sceneX].length)
		{
			return null;
		}
		Tile tile = tiles[plane][sceneX][sceneY];
		if (tile == null)
		{
			return null;
		}
		Reading reading = new Reading();
		reading.world = WorldPoint.fromLocalInstance(client, LocalPoint.fromScene(sceneX, sceneY, view));
		reading.region = reading.world.getRegionID();

		short[][][] underlays = scene.getUnderlayIds();
		int level = Math.max(0, Math.min(underlays.length - 1, tile.getRenderLevel()));
		int offset = (underlays[level].length - tiles[plane].length) / 2;
		int fx = sceneX + offset;
		int fy = sceneY + offset;
		if (fx >= 0 && fy >= 0 && fx < underlays[level].length && fy < underlays[level][fx].length)
		{
			reading.underlay = underlays[level][fx][fy];
			reading.overlay = scene.getOverlayIds()[level][fx][fy];
			reading.shape = scene.getTileShapes()[level][fx][fy];
		}

		SceneTilePaint paint = tile.getSceneTilePaint();
		SceneTileModel model = tile.getSceneTileModel();
		if (paint != null)
		{
			reading.hsl = paint.getSwColor();
			reading.texture = paint.getTexture();
		}
		else if (model != null)
		{
			reading.model = true;
			reading.hsl = firstDrawn(model.getTriangleColorA());
			reading.texture = firstTexture(model.getTriangleTextureId());
			reading.full = allWater(model.getTriangleColorA(), model.getTriangleTextureId());
		}
		boolean isWater = reading.overlay == Surface.UNDRAWN_OVERLAY
			&& isUndrawnWater(view.getTileSettings(), level, sceneX, sceneY);
		reading.full |= isWater;
		reading.kind = isWater ? Surface.Kind.WATER
			: Surface.classify(reading.underlay, reading.overlay, reading.hsl, reading.texture);
		return reading;
	}

	/**
	 * WHAT: Whether a tile with UNDRAWN_OVERLAY is water.
	 * FUNCTION: It is when it isn't a bridge and nobody can walk on it (BLOCKED_FLAG in its settings).
	 * WHY: The Chambers of Xeric lay their water on this overlay as objects, and it's always blocked. Ships lay their
	 * decks on it, and those are bridges or can be walked on, so glints twinkled on a ship's planks (World #1).
	 * PRE: None; settings may be null; (x, y) is a scene tile.
	 * POST: Nothing changes.
	 * RETURN: true when it's water; false outside the scene
	 * THROWS: Nothing.
	 */
	static boolean isUndrawnWater(byte[][][] settings, int level, int x, int y)
	{
		return settings != null && level >= 0 && level < settings.length && x >= 0 && x < settings[level].length
			&& y >= 0 && y < settings[level][x].length && (settings[level][x][y] & BLOCKED_FLAG) != 0
			&& !Occlusion.isBridge(settings, x, y);
	}

	/**
	 * WHAT: The first colour that's actually drawn.
	 * FUNCTION: Skips Surface.HIDDEN_COLOUR values.
	 * WHY: Some triangles are hidden; their value says nothing about the ground.
	 * PRE: None; null gives HIDDEN_COLOUR.
	 * POST: Nothing changes.
	 * RETURN: the first drawn colour, or Surface.HIDDEN_COLOUR when none is
	 * THROWS: Nothing.
	 */
	static int firstDrawn(int[] colours)
	{
		if (colours != null)
		{
			for (int colour : colours)
			{
				if (colour != Surface.HIDDEN_COLOUR)
				{
					return colour;
				}
			}
		}
		return Surface.HIDDEN_COLOUR;
	}

	/**
	 * WHAT: The first texture that's actually set.
	 * FUNCTION: Skips Surface.NO_TEXTURE values.
	 * WHY: A shaped tile can have a few textured triangles among plain ones.
	 * PRE: None; null gives NO_TEXTURE.
	 * POST: Nothing changes.
	 * RETURN: the first texture id, or Surface.NO_TEXTURE when none is
	 * THROWS: Nothing.
	 */
	static int firstTexture(int[] textures)
	{
		if (textures != null)
		{
			for (int texture : textures)
			{
				if (texture != Surface.NO_TEXTURE)
				{
					return texture;
				}
			}
		}
		return Surface.NO_TEXTURE;
	}
}
