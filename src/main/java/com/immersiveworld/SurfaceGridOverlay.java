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

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * WHAT: The debug grid: outlines the tiles around you in the colour of the ground they're read as.
 * FUNCTION: Each frame, with the Surface grid switch on, looks up every tile within the grid size and draws its
 * outline with a faint fill.
 * WHY: A wrong reading stands out at a glance, such as green on a snowfield, so it can be reported and fixed.
 * PRE: Added by the plugin.
 * POST: Draws only.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see render().
 */
class SurfaceGridOverlay extends Overlay
{
	/** Debug logging for errors caught in render(). */
	private static final Logger LOG = LoggerFactory.getLogger(SurfaceGridOverlay.class);
	/** Outline width in pixels. */
	private static final float OUTLINE_WIDTH = 1.5f;
	/** Fill alpha, 0 to 255; low so the ground still shows through. */
	private static final int FILL_ALPHA = 40;

	/** The game client. */
	private final Client client;
	/** Reads the tiles. */
	private final Ground ground;
	/** The settings. */
	private final ImmersiveWorldConfig config;

	/**
	 * WHAT: Makes the grid overlay.
	 * FUNCTION: Stores what it needs and draws above the scene.
	 * WHY: Injected by RuneLite.
	 * PRE: None of the arguments are null.
	 * POST: Ready to draw.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	@Inject
	SurfaceGridOverlay(Client client, Ground ground, ImmersiveWorldConfig config)
	{
		this.client = client;
		this.ground = ground;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	/**
	 * WHAT: Draws the grid, guarded.
	 * FUNCTION: Calls drawGrid() and, if a bad tile read throws, logs it at debug level and draws nothing this frame.
	 * WHY: RuneLite calls it each frame; like guardedDraw() in WorldOverlay, one bad frame mustn't break the client.
	 * PRE: graphics isn't null; on the client thread.
	 * POST: The grid is drawn, or nothing when it's off, you're not in the game, or a read failed.
	 * RETURN: null; the overlay has no size of its own
	 * THROWS: Nothing; errors are logged at debug level.
	 */
	@Override
	public Dimension render(Graphics2D graphics)
	{
		try
		{
			return drawGrid(graphics);
		}
		catch (RuntimeException e)
		{
			LOG.debug("Immersive World skipped the grid for one frame after an error", e);
			return null;
		}
	}

	/**
	 * WHAT: Draws the grid.
	 * FUNCTION: For each tile within the grid size, looks up its kind and draws its outline and fill in that colour.
	 * WHY: Kept apart from render() so the guard stays short.
	 * PRE: graphics isn't null; on the client thread.
	 * POST: The grid is drawn, or nothing when it's off or you're not in the game.
	 * RETURN: null; the overlay has no size of its own
	 * THROWS: RuntimeException if a tile can't be read; render() catches it.
	 */
	private Dimension drawGrid(Graphics2D graphics)
	{
		Player player = client.getLocalPlayer();
		WorldView view = client.getTopLevelWorldView();
		if (!config.surfaceGrid() || player == null || view == null)
		{
			return null;
		}
		LocalPoint here = ImmersiveWorldPlugin.spotOnTop(player, view);
		if (here == null)
		{
			return null;
		}
		int radius = config.gridRadius();
		graphics.setStroke(new BasicStroke(OUTLINE_WIDTH));
		for (int dx = -radius; dx <= radius; dx++)
		{
			for (int dy = -radius; dy <= radius; dy++)
			{
				int x = here.getSceneX() + dx;
				int y = here.getSceneY() + dy;
				Surface.Kind kind = ground.kindAt(view, x, y);
				Polygon poly = Perspective.getCanvasTilePoly(client, LocalPoint.fromScene(x, y, view));
				if (poly == null)
				{
					continue;
				}
				Color colour = kind.colour;
				graphics.setColor(new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), FILL_ALPHA));
				graphics.fill(poly);
				graphics.setColor(colour);
				graphics.draw(poly);
			}
		}
		return null;
	}
}
