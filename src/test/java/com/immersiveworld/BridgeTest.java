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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import java.awt.Rectangle;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.Model;
import net.runelite.api.Point;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.SceneTilePaint;
import net.runelite.api.Tile;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import org.junit.Before;
import org.junit.Test;

/**
 * WHAT: Tests the 1.9.2 fixes on a made-up scene: walls and objects under a bridge, docks and ship decks laid over a
 * floor the game doesn't draw, and which of those floors are water.
 * FUNCTION: Builds a small scene from proxies with the camera high above its middle tile looking straight down, puts
 * one thing there, runs collect() and asks hides() about the spot below, or asks Ground.read() about the tile.
 * WHY: Mist and glints showed through the cave walls of the Prison of Raeun and a Fremennik longship (World #1).
 * PRE: None; no client is needed.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class BridgeTest
{
	/** How many tiles across the scene is. */
	private static final int SCENE_TILES = 8;
	/** The tile everything happens on. */
	private static final int MIDDLE_TILE = 4;
	/** That tile's centre, in local units. */
	private static final int MIDDLE_SPOT = MIDDLE_TILE * Ground.TILE_SIZE + Ground.TILE_SIZE / 2;
	/** How high the camera is; up is negative. */
	private static final int CAMERA_HEIGHT = -3000;
	/** Looking straight down: a quarter turn, in the camera's units of 16384 a turn. */
	private static final int STRAIGHT_DOWN = 4096;
	/** The pretend screen's width in pixels. */
	private static final int CANVAS_WIDTH = 800;
	/** The pretend screen's height in pixels. */
	private static final int CANVAS_HEIGHT = 600;
	/** The pretend camera's zoom. */
	private static final int ZOOM_SCALE = 512;
	/** Where the ground is; up is negative. */
	private static final int WATER_HEIGHT = 0;
	/** Where a bridge's deck is, above the ground. */
	private static final int DECK_HEIGHT = -120;
	/** Where the top of a test wall or object is. */
	private static final int WALL_TOP = -500;
	/** The floor you stand on. */
	private static final int GROUND_FLOOR = 0;
	/** How far around you collect() is asked to look, in tiles. */
	private static final int NEAR_REACH = 1;
	/** How far above the water a spot is that's nearer to the deck than LAID_MARGIN, but not than MESH_MARGIN. */
	private static final double JUST_UNDER = -DECK_HEIGHT - (Occlusion.LAID_MARGIN + Occlusion.MESH_MARGIN) / 2;
	/** A spot two tiles from the middle one, so much further from the camera than an object there. */
	private static final int FAR_SPOT = MIDDLE_SPOT + 2 * Ground.TILE_SIZE;
	/** How tall a laid piece is that's kept even on flat ground. */
	private static final int TALL_PIECE = (int) Occlusion.LAID_MARGIN + 1;
	/** Half the width of the flat test model, in local units. */
	private static final int HALF_MODEL = 64;
	/** A floor colour the game draws (any packed colour but Surface.HIDDEN_COLOUR). */
	private static final int DRAWN_COLOUR = 1000;
	/** How far below the deck the water is, as a spot's height: on a bridge, heights are measured from the deck. */
	private static final double UNDER_DECK = DECK_HEIGHT - WATER_HEIGHT;
	/** Where RuneLite's own hull lands for a wall under a bridge in this test: nowhere near the wall. */
	private static final Rectangle WRONG_HULL = new Rectangle(1, 1, 2, 2);
	/** A hull that covers the whole pretend screen. */
	private static final Rectangle WHOLE_SCREEN = new Rectangle(0, 0, CANVAS_WIDTH, CANVAS_HEIGHT);

	// The pretend game.
	private Client client;
	// What's being tested.
	private Occlusion occlusion;
	// The pretend world, whose tiles, settings and overlays each test fills in.
	private WorldView view;
	private Tile[][][] tiles;
	private byte[][][] settings;
	private short[][][] overlays;
	private int[][][] heights;

	/**
	 * WHAT: Sets up an empty scene.
	 * FUNCTION: Makes the settings, heights, tiles, view and client, with the ground at WATER_HEIGHT and the floor
	 * above it at DECK_HEIGHT.
	 * WHY: Every test starts from the same place.
	 * PRE: None.
	 * POST: The scene is ready and empty.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	@Before
	public void setUp()
	{
		tiles = new Tile[Constants.MAX_Z][SCENE_TILES][SCENE_TILES];
		settings = new byte[Constants.MAX_Z][SCENE_TILES][SCENE_TILES];
		heights = new int[Constants.MAX_Z][SCENE_TILES + 1][SCENE_TILES + 1];
		for (int[] column : heights[1])
		{
			Arrays.fill(column, DECK_HEIGHT);
		}
		overlays = new short[Constants.MAX_Z][SCENE_TILES][SCENE_TILES];
		Scene scene = fake(Scene.class, Map.of("getTiles", tiles, "getOverlayIds", overlays, "getUnderlayIds",
			new short[Constants.MAX_Z][SCENE_TILES][SCENE_TILES], "getTileShapes",
			new byte[Constants.MAX_Z][SCENE_TILES][SCENE_TILES], "getExtendedTileSettings",
			new byte[Constants.MAX_Z][Constants.EXTENDED_SCENE_SIZE][Constants.EXTENDED_SCENE_SIZE]));
		IndexedObjectSet<?> none = fake(IndexedObjectSet.class, Map.of("iterator", List.of().iterator()));
		Map<String, Object> answers = new HashMap<>();
		answers.put("getScene", scene);
		answers.put("getTileHeights", heights);
		answers.put("getTileSettings", settings);
		answers.put("getSizeX", SCENE_TILES);
		answers.put("getSizeY", SCENE_TILES);
		answers.put("isTopLevel", true);
		answers.put("worldEntities", none);
		view = fake(WorldView.class, answers);
		Map<String, Object> camera = new HashMap<>();
		camera.put("getTopLevelWorldView", view);
		camera.put("getWorldView", view);
		camera.put("getCameraX", MIDDLE_SPOT);
		camera.put("getCameraY", MIDDLE_SPOT);
		camera.put("getCameraZ", CAMERA_HEIGHT);
		camera.put("getCameraPitch", STRAIGHT_DOWN);
		camera.put("getScale", ZOOM_SCALE);
		camera.put("getCanvasWidth", CANVAS_WIDTH);
		camera.put("getCanvasHeight", CANVAS_HEIGHT);
		camera.put("getViewportWidth", CANVAS_WIDTH);
		camera.put("getViewportHeight", CANVAS_HEIGHT);
		client = fake(Client.class, camera);
		occlusion = new Occlusion(client);
	}

	/**
	 * WHAT: A wall under a bridge hides what's behind it.
	 * FUNCTION: Hangs a tile with a wall under a bridge tile, giving the wall a RuneLite hull in the wrong place, and
	 * checks the spot under the wall's top is hidden, whichever of the wall's two halves is there; then takes the link
	 * away and checks it isn't.
	 * WHY: The game hangs the walls of flooded caves under their walkways, where nothing looked, and RuneLite's hull
	 * for such a wall sits at the walkway's height.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void wallsUnderBridgesHide()
	{
		for (String half : List.of("getRenderable1", "getRenderable2"))
		{
			Map<String, Object> wall = placed(WATER_HEIGHT);
			wall.put(half, flat(WALL_TOP));
			wall.put("getConvexHull", WRONG_HULL);
			wall.put("getConvexHull2", WRONG_HULL);
			Map<String, Object> under = tile();
			under.put("getWallObject", fake(WallObject.class, wall));
			Map<String, Object> deck = hang(under);
			assertTrue(half, hiddenAt(UNDER_DECK));
			deck.remove("getBridge");
			assertFalse(half, hiddenAt(UNDER_DECK));
		}
	}

	/**
	 * WHAT: An object under a bridge hides what's behind it, unless its model is too big for a mesh.
	 * FUNCTION: Hangs a tile with an object under a bridge tile and checks the spot under its top is hidden. Then hangs
	 * one with more than MAX_MESH_FACES faces and checks it doesn't hide FAR_SPOT, though it's nearer the camera.
	 * WHY: Moored ships' hulls hang there. Without its real surface, a huge one could hide what's on the bridge.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void objectsUnderBridgesHide()
	{
		hang(holding(flat(WALL_TOP)));
		assertTrue(hiddenAt(UNDER_DECK));
		Model huge = fake(Model.class, Map.of("getFaceCount", Occlusion.MAX_MESH_FACES + 1));
		hang(holding(fake(Renderable.class, Map.of("getModel", huge))));
		assertFalse(hiddenAt(UNDER_DECK));
		assertFalse(occlusion.hides(FAR_SPOT, MIDDLE_SPOT, 0, CANVAS_WIDTH / 2.0, CANVAS_HEIGHT / 2.0));
	}

	/**
	 * WHAT: A tile with a game object on it.
	 * FUNCTION: Puts an object that fills the screen, with a model, on the middle tile.
	 * WHY: Used twice by objectsUnderBridgesHide().
	 * PRE: renderable isn't null.
	 * POST: Nothing changes.
	 * RETURN: the tile's answers
	 * THROWS: Nothing.
	 */
	private static Map<String, Object> holding(Renderable renderable)
	{
		Map<String, Object> object = placed(WATER_HEIGHT);
		object.put("getRenderable", renderable);
		object.put("getConvexHull", WHOLE_SCREEN);
		object.put("getSceneMinLocation", new Point(MIDDLE_TILE, MIDDLE_TILE));
		GameObject[] objects =
		{
			fake(GameObject.class, object)
		};
		Map<String, Object> answers = tile();
		answers.put("getGameObjects", objects);
		return answers;
	}

	/**
	 * WHAT: Hangs a tile under a bridge.
	 * FUNCTION: Marks the middle tile as a bridge and puts a tile there whose getBridge() is the one hung.
	 * WHY: That's how the game keeps the real ground under a bridge.
	 * PRE: under isn't null.
	 * POST: The middle tile is a bridge.
	 * RETURN: the bridge tile's answers, which can still be changed
	 * THROWS: Nothing.
	 */
	private Map<String, Object> hang(Map<String, Object> under)
	{
		settings[1][MIDDLE_TILE][MIDDLE_TILE] = Constants.TILE_FLAG_BRIDGE;
		Map<String, Object> deck = tile();
		deck.put("getBridge", fake(Tile.class, under));
		tiles[GROUND_FLOOR][MIDDLE_TILE][MIDDLE_TILE] = fake(Tile.class, deck);
		return deck;
	}

	/**
	 * WHAT: A deck laid over an undrawn floor hides the water under it, but not what's on it.
	 * FUNCTION: Lays a flat piece at DECK_HEIGHT on a bridge, over a floor painted with HIDDEN_COLOUR. Checks a spot
	 * on the water is hidden, and that one JUST_UNDER the deck or on it isn't.
	 * WHY: Docks and ship decks are ground objects. LAID_MARGIN keeps footprints on thick planks.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void laidDecksHideTheWater()
	{
		settings[1][MIDDLE_TILE][MIDDLE_TILE] = Constants.TILE_FLAG_BRIDGE;
		layDeck(Surface.HIDDEN_COLOUR, 0);
		assertTrue(hiddenAt(UNDER_DECK));
		assertFalse(hiddenAt(UNDER_DECK + JUST_UNDER));
		assertFalse(hiddenAt(0));
	}

	/**
	 * WHAT: On flat ground, only a tall piece laid over an undrawn floor is kept.
	 * FUNCTION: Lays a flat one, a tall one and a tall one over a drawn floor where nothing is a bridge or raised, and
	 * asks about the ground there.
	 * WHY: A flat piece on flat ground hides nothing, and some places have thousands; a ship's sides stand tall. Over a
	 * drawn floor laid pieces are only flowers and pebbles.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void flatPiecesOnFlatGroundAreSkipped()
	{
		layDeck(Surface.HIDDEN_COLOUR, 0);
		assertFalse(hiddenAt(WATER_HEIGHT));
		layDeck(Surface.HIDDEN_COLOUR, TALL_PIECE);
		assertTrue(hiddenAt(WATER_HEIGHT));
		layDeck(DRAWN_COLOUR, TALL_PIECE);
		assertFalse(hiddenAt(WATER_HEIGHT));
	}

	/**
	 * WHAT: The floor that's never drawn is water only where nobody can walk and there's no bridge.
	 * FUNCTION: Gives the middle tile UNDRAWN_OVERLAY and reads it blocked, then open, then as a blocked bridge.
	 * WHY: The Chambers of Xeric lay water over it, and Fremennik ships lay their decks over it.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void theUndrawnFloorIsWaterOnlyWhenBlocked()
	{
		tiles[GROUND_FLOOR][MIDDLE_TILE][MIDDLE_TILE] = fake(Tile.class, tile());
		overlays[GROUND_FLOOR][MIDDLE_TILE][MIDDLE_TILE] = Surface.UNDRAWN_OVERLAY;
		settings[GROUND_FLOOR][MIDDLE_TILE][MIDDLE_TILE] = Ground.BLOCKED_FLAG;
		assertEquals(Surface.Kind.WATER, kindHere());
		settings[GROUND_FLOOR][MIDDLE_TILE][MIDDLE_TILE] = 0;
		assertEquals(Surface.Kind.NONE, kindHere());
		settings[GROUND_FLOOR][MIDDLE_TILE][MIDDLE_TILE] = Ground.BLOCKED_FLAG;
		settings[1][MIDDLE_TILE][MIDDLE_TILE] = Constants.TILE_FLAG_BRIDGE;
		assertEquals(Surface.Kind.NONE, kindHere());
	}

	/**
	 * WHAT: What kind of ground the middle tile is.
	 * FUNCTION: Reads it with a new Ground, so nothing is remembered.
	 * WHY: Used for each kind of floor in theUndrawnFloorIsWaterOnlyWhenBlocked().
	 * PRE: The middle tile is set up.
	 * POST: Nothing changes.
	 * RETURN: the kind
	 * THROWS: Nothing.
	 */
	private Surface.Kind kindHere()
	{
		return new Ground(client).read(view, MIDDLE_TILE, MIDDLE_TILE).kind;
	}

	/**
	 * WHAT: Lays a deck of a height over a floor of a colour.
	 * FUNCTION: Puts a flat ground object at DECK_HEIGHT, which says it's modelHeight tall, on the middle tile, over
	 * a painted floor.
	 * WHY: Used by the tests of laid pieces.
	 * PRE: None.
	 * POST: The middle tile holds the deck.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void layDeck(int floorColour, int modelHeight)
	{
		Map<String, Object> laid = placed(DECK_HEIGHT);
		laid.put("getRenderable", flat(0, modelHeight));
		laid.put("getConvexHull", WHOLE_SCREEN);
		Map<String, Object> deck = tile();
		deck.put("getGroundObject", fake(GroundObject.class, laid));
		deck.put("getSceneTilePaint", fake(SceneTilePaint.class, Map.of("getNeColor", floorColour)));
		tiles[GROUND_FLOOR][MIDDLE_TILE][MIDDLE_TILE] = fake(Tile.class, deck);
	}

	/**
	 * WHAT: Checks which things still hide rain far from you.
	 * FUNCTION: Puts a tall and then a low object past the near reach but inside the far one, and checks only the tall
	 * one hides what's under it. Then measures to objects of several tiles with isNear().
	 * WHY: Gathering every small thing out to the rain's edge was slow, but houses and trees must still hide it.
	 * PRE: None.
	 * POST: The far tile holds an object.
	 * RETURN: Nothing.
	 * THROWS: AssertionError when a check fails.
	 */
	@Test
	public void onlyTallThingsHideFarAway()
	{
		int you = MIDDLE_TILE + Occlusion.OCCLUDER_RADIUS + 1;
		for (int height : Arrays.asList(Occlusion.TALL_HEIGHT, Occlusion.TALL_HEIGHT - 1))
		{
			tiles[GROUND_FLOOR][MIDDLE_TILE][MIDDLE_TILE] = fake(Tile.class, holding(flat(WALL_TOP, height)));
			for (int frame = 0; frame < Occlusion.FAR_SLICES; frame++)
			{
				occlusion.collect(view, GROUND_FLOOR, you, MIDDLE_TILE, Occlusion.MAX_OCCLUDER_RADIUS, 0);
			}
			assertEquals(height == Occlusion.TALL_HEIGHT,
				occlusion.hides(MIDDLE_SPOT, MIDDLE_SPOT, UNDER_DECK, CANVAS_WIDTH / 2.0, CANVAS_HEIGHT / 2.0));
		}
		occlusion.clear();
		assertTrue("the last near tile counts whatever its height", farHidden(you - 1));
		tiles[GROUND_FLOOR][MIDDLE_TILE][MIDDLE_TILE] = fake(Tile.class,
			holding(flat(WALL_TOP, Occlusion.TALL_HEIGHT)));
		occlusion.clear();
		farHidden(you - 1);
		assertTrue("nothing is missed when you step away", farHidden(you));
		assertTrue(Occlusion.isNear(new Point(0, 5), new Point(4, 5), 10, 5, 6));
		assertFalse(Occlusion.isNear(new Point(0, 5), new Point(3, 5), 10, 5, 6));
		assertFalse(Occlusion.isNear(new Point(0, 5), null, 10, 5, 6));
	}

	/** Far floors above yours and raised ground hide what's under them, and stop at once when a roof is taken away. */
	@Test
	public void farFloorsHideAndRoofsAreFollowed()
	{
		int you = MIDDLE_TILE + Occlusion.OCCLUDER_RADIUS + 1;
		Map<String, Object> floor = tile();
		floor.put("getSceneTilePaint", fake(SceneTilePaint.class, Map.of("getNeColor", DRAWN_COLOUR)));
		tiles[1][MIDDLE_TILE][MIDDLE_TILE] = fake(Tile.class, floor);
		assertTrue(farHidden(you));
		settings[GROUND_FLOOR][MIDDLE_TILE][MIDDLE_TILE] = Constants.TILE_FLAG_UNDER_ROOF;
		assertFalse("the camera is under the roof", farHidden(you));
		tiles[1][MIDDLE_TILE][MIDDLE_TILE] = null;
		tiles[GROUND_FLOOR][MIDDLE_TILE][MIDDLE_TILE] = fake(Tile.class, floor);
		settings[1][MIDDLE_TILE][MIDDLE_TILE] = Constants.TILE_FLAG_BRIDGE;
		occlusion.clear();
		assertTrue("a bridge", farHidden(you));
		occlusion.collect(view, GROUND_FLOOR, you + 5, MIDDLE_TILE, Occlusion.OCCLUDER_RADIUS, 0);
		assertTrue("the reach grew", farHidden(you + 5));
	}

	/** Whether the middle tile hides a spot well below it, one frame later, with you in this column. */
	private boolean farHidden(int you)
	{
		occlusion.collect(view, GROUND_FLOOR, you, MIDDLE_TILE, Occlusion.MAX_OCCLUDER_RADIUS, 0);
		return occlusion.hides(MIDDLE_SPOT, MIDDLE_SPOT, 2 * UNDER_DECK, CANVAS_WIDTH / 2.0, CANVAS_HEIGHT / 2.0);
	}

	/**
	 * WHAT: Whether a spot under the middle of the screen is hidden.
	 * FUNCTION: Runs collect() around the middle tile, then asks hides() about its centre, height above the ground.
	 * WHY: The camera looks straight down at that spot.
	 * PRE: The scene is set up.
	 * POST: The occluders are replaced.
	 * RETURN: true when it's hidden
	 * THROWS: Nothing.
	 */
	private boolean hiddenAt(double height)
	{
		occlusion.collect(view, GROUND_FLOOR, MIDDLE_TILE, MIDDLE_TILE, NEAR_REACH, NEAR_REACH);
		return occlusion.hides(MIDDLE_SPOT, MIDDLE_SPOT, height, CANVAS_WIDTH / 2.0, CANVAS_HEIGHT / 2.0);
	}

	/**
	 * WHAT: What an empty middle tile answers.
	 * FUNCTION: Its place in the scene and its centre.
	 * WHY: Every test tile starts from this.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the answers, which tests add to
	 * THROWS: Nothing.
	 */
	private static Map<String, Object> tile()
	{
		Map<String, Object> answers = new HashMap<>();
		answers.put("getSceneLocation", new Point(MIDDLE_TILE, MIDDLE_TILE));
		answers.put("getLocalLocation", middle());
		return answers;
	}

	/**
	 * WHAT: What an object on the middle tile answers.
	 * FUNCTION: Its centre and the height it stands at.
	 * WHY: Walls and laid pieces are both placed like this.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the answers, which tests add to
	 * THROWS: Nothing.
	 */
	private static Map<String, Object> placed(int height)
	{
		Map<String, Object> answers = new HashMap<>();
		answers.put("getLocalLocation", middle());
		answers.put("getX", MIDDLE_SPOT);
		answers.put("getY", MIDDLE_SPOT);
		answers.put("getZ", height);
		return answers;
	}

	/**
	 * WHAT: The middle tile's centre.
	 * FUNCTION: A LocalPoint in the main world.
	 * WHY: Tiles and objects both report it.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the point
	 * THROWS: Nothing.
	 */
	private static LocalPoint middle()
	{
		return new LocalPoint(MIDDLE_SPOT, MIDDLE_SPOT, WorldView.TOPLEVEL);
	}

	/**
	 * WHAT: A flat square model at a height.
	 * FUNCTION: flat() that says it has no height of its own.
	 * WHY: Only laid pieces are asked how tall they are.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the renderable
	 * THROWS: Nothing.
	 */
	private static Renderable flat(int height)
	{
		return flat(height, 0);
	}

	/**
	 * WHAT: A flat square model at a height, which says it's modelHeight tall.
	 * FUNCTION: Four corners HALF_MODEL either side of the middle at one height, and two faces, given as a Renderable.
	 * WHY: The simplest surface that can hide a spot from above.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the renderable
	 * THROWS: Nothing.
	 */
	private static Renderable flat(int height, int modelHeight)
	{
		float[] across =
		{
			-HALF_MODEL, HALF_MODEL, -HALF_MODEL, HALF_MODEL
		};
		float[] along =
		{
			-HALF_MODEL, -HALF_MODEL, HALF_MODEL, HALF_MODEL
		};
		float[] up =
		{
			height, height, height, height
		};
		int[] first =
		{
			0, 1
		};
		int[] second =
		{
			1, 3
		};
		int[] third =
		{
			2, 2
		};
		int[] colours =
		{
			DRAWN_COLOUR, DRAWN_COLOUR
		};
		Map<String, Object> answers = new HashMap<>();
		answers.put("getVerticesX", across);
		answers.put("getVerticesY", up);
		answers.put("getVerticesZ", along);
		answers.put("getVerticesCount", across.length);
		answers.put("getFaceCount", first.length);
		answers.put("getFaceIndices1", first);
		answers.put("getFaceIndices2", second);
		answers.put("getFaceIndices3", third);
		answers.put("getFaceColors3", colours);
		Model model = fake(Model.class, answers);
		return fake(Renderable.class, Map.of("getModel", model, "getModelHeight", modelHeight));
	}

	/**
	 * WHAT: A stand-in for one of the game's own things.
	 * FUNCTION: A proxy that answers each method by its name from the map, or with nothing() when it isn't there.
	 * WHY: The game's types are interfaces, so a test can answer just what it needs.
	 * PRE: type is an interface; each answer suits its method.
	 * POST: Nothing changes.
	 * RETURN: the stand-in
	 * THROWS: Nothing.
	 */
	private static <T> T fake(Class<T> type, Map<String, Object> answers)
	{
		Class<?>[] types =
		{
			type
		};
		return type.cast(Proxy.newProxyInstance(BridgeTest.class.getClassLoader(), types, (proxy, method, args) ->
			answers.containsKey(method.getName()) ? answers.get(method.getName()) : nothing(method)));
	}

	/**
	 * WHAT: What a method answers when a test didn't say.
	 * FUNCTION: false for a yes or no, 0 for a number and null for anything else.
	 * WHY: A proxy may not answer null for a primitive.
	 * PRE: method isn't null.
	 * POST: Nothing changes.
	 * RETURN: the answer
	 * THROWS: Nothing.
	 */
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
		return type.isPrimitive() && type != void.class ? 0 : null;
	}
}
