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

import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * WHAT: The debug box: the floor data under you and the ground it's read as.
 * FUNCTION: Each frame, with the Surface grid switch on, reads the tile you stand on and lists its fields, with the
 * kind in its grid colour.
 * WHY: When the grid looks wrong, this shows the raw numbers to fix the rule with.
 * PRE: Added by the plugin.
 * POST: Draws only.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see render().
 */
class SurfaceInfoOverlay extends OverlayPanel
{
	/** Debug logging for errors caught in render(). */
	private static final Logger LOG = LoggerFactory.getLogger(SurfaceInfoOverlay.class);
	/** The plugin, which reads the tile. */
	private final ImmersiveWorldPlugin plugin;
	/** The settings. */
	private final ImmersiveWorldConfig config;

	/**
	 * WHAT: Makes the info box.
	 * FUNCTION: Stores what it needs and sits at the top left.
	 * WHY: Injected by RuneLite.
	 * PRE: None of the arguments are null.
	 * POST: Ready to draw.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	@Inject
	SurfaceInfoOverlay(ImmersiveWorldPlugin plugin, ImmersiveWorldConfig config)
	{
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.TOP_LEFT);
	}

	/**
	 * WHAT: Draws the info box, guarded.
	 * FUNCTION: Calls drawBox() and, if a bad tile read throws, logs it at debug level, empties the half-built box
	 * and draws nothing this frame.
	 * WHY: RuneLite calls it each frame; like guardedDraw() in WorldOverlay, one bad frame mustn't break the client.
	 * PRE: graphics isn't null; on the client thread.
	 * POST: The info box is drawn, or nothing when it's off, you're not in the game, or a read failed.
	 * RETURN: the box size, or null when nothing is drawn
	 * THROWS: Nothing; errors are logged at debug level.
	 */
	@Override
	public Dimension render(Graphics2D graphics)
	{
		try
		{
			return drawBox(graphics);
		}
		catch (RuntimeException e)
		{
			LOG.debug("Immersive World skipped the info box for one frame after an error", e);
			panelComponent.getChildren().clear();
			return null;
		}
	}

	/**
	 * WHAT: Draws the info box.
	 * FUNCTION: Adds a title with the kind, then one row per field.
	 * WHY: Kept apart from render() so the guard stays short.
	 * PRE: graphics isn't null; on the client thread.
	 * POST: The box is drawn, or nothing when it's off or you're not in the game.
	 * RETURN: the box size, or null when nothing is drawn
	 * THROWS: RuntimeException if the tile can't be read; render() catches it.
	 */
	private Dimension drawBox(Graphics2D graphics)
	{
		if (!config.surfaceGrid())
		{
			return null;
		}
		Ground.Reading here = plugin.underPlayer();
		if (here == null)
		{
			return null;
		}
		panelComponent.getChildren().add(TitleComponent.builder()
			.text(here.kind.label)
			.color(here.kind.colour)
			.build());
		row("Region", String.valueOf(here.region));
		row("Tile", here.world.getX() + ", " + here.world.getY() + ", " + here.world.getPlane());
		row("Underlay", String.valueOf(here.underlay));
		row("Overlay", String.valueOf(here.overlay));
		row("Shape", here.shape + (here.model ? " (model)" : ""));
		row("Texture", here.texture == Surface.NO_TEXTURE ? "None" : String.valueOf(here.texture));
		row("Colour", here.hsl == Surface.HIDDEN_COLOUR ? "Hidden" : "H " + Surface.hue(here.hsl) + "  S "
			+ Surface.saturation(here.hsl) + "  L " + Surface.lightness(here.hsl));
		return super.render(graphics);
	}

	/**
	 * WHAT: Adds one label and value row.
	 * FUNCTION: Builds a LineComponent.
	 * WHY: Keeps render() short.
	 * PRE: left and right aren't null.
	 * POST: One row added to the box.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void row(String left, String right)
	{
		panelComponent.getChildren().add(LineComponent.builder().left(left).right(right).build());
	}
}
