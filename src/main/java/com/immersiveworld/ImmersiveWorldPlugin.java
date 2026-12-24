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

import com.google.inject.Provides;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.CommandExecuted;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * WHAT: Immersive World: the ground reacts as you move, the weather follows the ground, and the world comes alive.
 * FUNCTION: Grass flecks, dust and snow powder kick up from your steps, snow and sand keep your footprints, water
 * ripples and teleports land with a ring of dust; trees drop leaves, fires smoke, butterflies and fireflies wander, and
 * caves drip, flutter and swim.
 * 1. startUp() adds the world overlay (which plays footsteps, ambience and scenery each frame) and the debug overlays.
 * 2. onGameTick surveys the ground and the scenery around you for the ambience and living world.
 * 3. onGameStateChanged clears everything when a new area loads, so effects never float in the wrong place.
 * 4. With the debug grid on, "::surface kind" logs and shows the tile under you as a labelled sample, and each
 *    new floor mix you walk over is logged once.
 * WHY: Visual only, on your own screen; nothing in the game changes.
 * PRE: Runs inside RuneLite.
 * POST: Draws only.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
@PluginDescriptor(
	name = "Immersive World",
	description = "Visual only: the ground reacts to you, rain changes by region, and the world comes alive",
	tags =
	{
		"immersive", "world", "ground", "footsteps", "footprints", "snow", "sand", "water", "weather", "leaves",
		"rain", "visual"
	}
)
public class ImmersiveWorldPlugin extends Plugin
{
	/** Debug log only, as the Plugin Hub asks; the dev client's --debug flag shows it. */
	private static final Logger log = LoggerFactory.getLogger(ImmersiveWorldPlugin.class);
	/** The chat command that labels a sample. */
	private static final String SURFACE_COMMAND = "surface";

	@Inject
	private Client client;
	@Inject
	private ImmersiveWorldConfig config;
	@Inject
	private OverlayManager overlayManager;
	@Inject
	private WorldOverlay worldOverlay;
	@Inject
	private SurfaceGridOverlay gridOverlay;
	@Inject
	private SurfaceInfoOverlay infoOverlay;
	@Inject
	private Ground ground;
	@Inject
	private Footsteps footsteps;
	@Inject
	private Ambience ambience;
	@Inject
	private Scenery scenery;
	@Inject
	private Caves caves;
	@Inject
	private Weather weather;
	@Inject
	private SnowPiles snowPiles;
	@Inject
	private PvpGuard pvpGuard;
	@Inject
	private ClientThread clientThread;

	/** Each floor mix already logged, so walking back and forth doesn't repeat it. */
	private final Set<String> seen = new HashSet<>();

	/**
	 * WHAT: Gives RuneLite this plugin's settings.
	 * FUNCTION: Asks the ConfigManager for an ImmersiveWorldConfig.
	 * WHY: RuneLite's way of wiring a config.
	 * PRE: configManager isn't null.
	 * POST: Nothing changes.
	 * RETURN: the config
	 * THROWS: Nothing.
	 */
	@Provides
	ImmersiveWorldConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ImmersiveWorldConfig.class);
	}

	/**
	 * WHAT: Turns the plugin on.
	 * FUNCTION: Clears any old state and adds the three overlays.
	 * WHY: RuneLite calls it when the plugin starts.
	 * PRE: Injection is done.
	 * POST: The overlays draw.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	@Override
	protected void startUp()
	{
		resetAll(false);
		overlayManager.add(worldOverlay);
		overlayManager.add(gridOverlay);
		overlayManager.add(infoOverlay);
	}

	/**
	 * WHAT: Turns the plugin off.
	 * FUNCTION: Removes the three overlays and clears every effect and cache. The snow piles go on the client thread,
	 * as they're part of the game's scene.
	 * WHY: RuneLite calls it when the plugin stops; nothing should be left drawing or held.
	 * PRE: None.
	 * POST: Nothing draws.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	@Override
	protected void shutDown()
	{
		overlayManager.remove(worldOverlay);
		overlayManager.remove(gridOverlay);
		overlayManager.remove(infoOverlay);
		resetAll(false);
		clientThread.invokeLater(() -> safely("shutDown", snowPiles::clear));
	}

	/**
	 * WHAT: Clears every effect, cache and survey but the snow piles, which only the client thread may touch.
	 * FUNCTION: Resets the ground cache, the overlay, the walkers, the ambience, the scenery, the caves and the
	 * weather, and forgets logged floors.
	 * WHY: Shared by start, stop and area changes.
	 * PRE: Client thread, or before the plugin draws.
	 * POST: Everything starts fresh; with arriving, your next position plays an arrival.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void resetAll(boolean arriving)
	{
		ground.reset();
		worldOverlay.clear();
		footsteps.reset(arriving);
		ambience.clear();
		scenery.clear();
		caves.clear();
		weather.clear();
		seen.clear();
	}

	/**
	 * WHAT: Runs an event handler so a mistake can't break the client.
	 * FUNCTION: Calls the action and logs anything it throws at debug level.
	 * WHY: A visual plugin should never take the game down.
	 * PRE: what and action aren't null.
	 * POST: The action ran, or its failure was logged.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private static void safely(String what, Runnable action)
	{
		try
		{
			action.run();
		}
		catch (RuntimeException e)
		{
			log.debug("Immersive World: {} failed", what, e);
		}
	}

	/**
	 * WHAT: Clears effects when the area changes.
	 * FUNCTION: LOADING (a new area, often a teleport) clears everything and expects an arrival; the login screen
	 * and hopping clear everything without one.
	 * WHY: Positions from the old area would draw in the wrong place.
	 * PRE: Called by RuneLite on the client thread.
	 * POST: Effects and caches are cleared when needed.
	 * RETURN: Nothing.
	 * THROWS: Nothing; see safely().
	 */
	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		safely("onGameStateChanged", () ->
		{
			GameState state = event.getGameState();
			if (state == GameState.LOADING || state == GameState.LOGIN_SCREEN || state == GameState.HOPPING)
			{
				snowPiles.clear();
			}
			if (state == GameState.LOADING)
			{
				resetAll(true);
			}
			else if (state == GameState.LOGIN_SCREEN || state == GameState.HOPPING)
			{
				resetAll(false);
			}
		});
	}

	/**
	 * WHAT: Surveys the ground and scenery around you, and logs new floors when debugging.
	 * FUNCTION: Finds your scene tile (the boat's, when you're sailing) and passes the Particle range, kept within its
	 * limits in case the saved value was edited by hand, to Ambience and Scenery. Then Ambience.refresh() counts the
	 * ground around it and Scenery.refresh() finds the trees, dead trees, fires, fountains and fungus. Caves learns
	 * whether your world spot is underground and, while you are, keeps the pools for fish. Weather picks the sky for
	 * your region (cleared underground, in instances and when Weather is off, so nothing stays wet there) and, while
	 * Weather is on outside, notes the roofs out to the rain's widest reach, the water and the puddles, and stands
	 * piles of snow in the cold (never in PvP areas).
	 * With the debug grid on, the tile under you is logged once per new floor mix.
	 * WHY: Once a tick is plenty for the ambience, scenery and weather; the ground and objects rarely change.
	 * PRE: Called by RuneLite each game tick.
	 * POST: The ambience, scenery and weather surveys are fresh, and the pool survey while Cave life is on underground.
	 * RETURN: Nothing.
	 * THROWS: Nothing; see safely().
	 */
	@Subscribe
	public void onGameTick(GameTick tick)
	{
		safely("onGameTick", () ->
		{
			Player player = client.getLocalPlayer();
			WorldView view = client.getTopLevelWorldView();
			LocalPoint here = player == null || view == null ? null : spotOnTop(player, view);
			if (here == null)
			{
				ambience.clear();
				scenery.clear();
				caves.clear();
				weather.clear();
				snowPiles.clear();
				return;
			}
			int percent = Math.max(ImmersiveWorldConfig.MIN_RANGE,
				Math.min(ImmersiveWorldConfig.MAX_RANGE, config.particleRange()));
			double range = percent / WorldOverlay.FULL_PERCENT;
			ambience.setRange(range);
			scenery.setRange(range);
			scenery.setHdLook(config.hdLook());
			WorldPoint world = WorldPoint.fromLocalInstance(client, here);
			caves.setUnderground(world != null && Caves.isUnderground(world.getY()));
			ambience.refresh(ground, view, here.getSceneX(), here.getSceneY());
			scenery.refresh(view, here.getSceneX(), here.getSceneY());
			if (config.caveLife() && caves.isUnderground())
			{
				caves.survey(ambience.getWater());
			}
			boolean outside = world != null && !view.isInstance() && !caves.isUnderground();
			if (!config.weather() || !outside)
			{
				// No sky, wet ground or puddles underground or in instances; stepping back out arrives in the weather.
				weather.clear();
			}
			else
			{
				weather.plan(Weather.forecast(world.getX(), world.getY(), Instant.now().getEpochSecond()));
				// The whole of the rain's widest reach, so zooming out never shows rain on a roof before the next tick.
				weather.refresh(view, ground, ambience.getWater(), here.getSceneX(), here.getSceneY(),
					Math.max(ambience.spawnArea() * Weather.RAIN_REACH, Weather.MAX_RAIN_TILES * Ground.TILE_SIZE));
			}
			if (config.weather() && outside && config.snowPiles() && ambience.isCold() && !pvpGuard.inPvpArea())
			{
				snowPiles.refresh(view, ground, weather, here.getSceneX(), here.getSceneY());
			}
			else
			{
				snowPiles.clear();
			}
			if (config.surfaceGrid())
			{
				Ground.Reading reading = ground.read(view, here.getSceneX(), here.getSceneY());
				if (reading != null && seen.add(reading.underlay + "/" + reading.overlay + "/" + reading.texture))
				{
					log.debug("SEEN {}", reading.line());
				}
			}
		});
	}

	/**
	 * WHAT: Where you are on the main map, even when you're on a boat.
	 * FUNCTION: On the main map it's your own location. On a boat, your player lives in the boat's own world view,
	 * so it finds the boat among the main map's world entities and returns the boat's location instead.
	 * WHY: Sailing puts you in the boat's world view; without this the sea around you would get no glints or ambience.
	 * PRE: Client thread; player and view aren't null, and view is the top-level world view.
	 * POST: Nothing changes.
	 * RETURN: your spot in view's local coordinates, or null when it can't be found or reading it fails
	 * THROWS: Nothing; a RuntimeException from the client is logged at debug level and gives null.
	 */
	static LocalPoint spotOnTop(Player player, WorldView view)
	{
		try
		{
			return findSpotOnTop(player, view);
		}
		catch (RuntimeException e)
		{
			log.debug("Immersive World couldn't find your spot this frame", e);
			return null;
		}
	}

	/**
	 * WHAT: The search behind spotOnTop(), without the guard.
	 * FUNCTION: Your own location on the main map; on a boat, the location of the world entity whose view holds you.
	 * WHY: Kept apart so spotOnTop() can catch anything the client throws.
	 * PRE: Client thread; player and view aren't null.
	 * POST: Nothing changes.
	 * RETURN: your spot, or null when the boat isn't found
	 * THROWS: RuntimeException if the client fails while reading.
	 */
	private static LocalPoint findSpotOnTop(Player player, WorldView view)
	{
		WorldView own = player.getWorldView();
		if (own == view)
		{
			return player.getLocalLocation();
		}
		for (WorldEntity boat : view.worldEntities())
		{
			if (boat.getWorldView() == own)
			{
				return boat.getLocalLocation();
			}
		}
		return null;
	}

	/**
	 * WHAT: Handles "::surface kind", which labels the tile under you, when the debug grid is on.
	 * FUNCTION: Checks the kind name, logs a SAMPLE line with the label and reading, and confirms in chat. With no
	 * name or a wrong one, it lists the names.
	 * WHY: If a tile looks wrong, a labelled sample in the log shows exactly what to fix.
	 * PRE: Called by RuneLite on the client thread.
	 * POST: One SAMPLE line logged and one chat line shown, or the list of names, or nothing when the grid is off.
	 * RETURN: Nothing.
	 * THROWS: Nothing; see safely().
	 */
	@Subscribe
	public void onCommandExecuted(CommandExecuted command)
	{
		safely("onCommandExecuted", () ->
		{
			if (!config.surfaceGrid() || !SURFACE_COMMAND.equalsIgnoreCase(command.getCommand()))
			{
				return;
			}
			String[] args = command.getArguments();
			Surface.Kind label = args.length == 0 ? null : Surface.Kind.named(args[0]);
			Ground.Reading here = underPlayer();
			if (label == null || here == null)
			{
				chat("Use ::surface grass, sand, dirt, snow, stone, wood or water while standing on it.");
				return;
			}
			log.debug("SAMPLE label={} {}", label.label, here.line());
			chat("Sample: " + label.label + " (read as " + here.kind.label + ", u=" + here.underlay + " o="
				+ here.overlay + " tex=" + here.texture + " hsl=" + here.hsl + ")");
		});
	}

	/**
	 * WHAT: Shows a line in the game chat.
	 * FUNCTION: Adds a game message with the text.
	 * WHY: Confirms a sample was taken.
	 * PRE: On the client thread.
	 * POST: One chat line shown.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void chat(String text)
	{
		client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", text, null);
	}

	/**
	 * WHAT: The reading for the tile you stand on.
	 * FUNCTION: Finds your scene tile and calls Ground.read().
	 * WHY: Used by the info box and ::surface.
	 * PRE: On the client thread.
	 * POST: Nothing changes.
	 * RETURN: the reading, or null when you're not in the game
	 * THROWS: Nothing.
	 */
	Ground.Reading underPlayer()
	{
		Player player = client.getLocalPlayer();
		WorldView view = client.getTopLevelWorldView();
		if (player == null || view == null)
		{
			return null;
		}
		LocalPoint where = spotOnTop(player, view);
		return where == null ? null : ground.read(view, where.getSceneX(), where.getSceneY());
	}
}
