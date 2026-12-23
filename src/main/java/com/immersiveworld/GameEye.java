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

import com.immersiveworld.hd.Eye;
import com.immersiveworld.hd.Seen;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

/**
 * WHAT: The game's camera, for the HD look.
 * FUNCTION: aim() reads the camera once a frame. see() then works out where a spot shows with the same maths as
 * RuneLite's Perspective, but keeps the fractions of a pixel. hides() asks Occlusion.
 * WHY: Perspective rounds to whole pixels, which makes slow things such as falling leaves and mist judder. Reading the
 * camera once also makes hundreds of spots a frame cheap. If a RuneLite update ever changes the maths, aim() notices
 * that the two disagree and see() uses Perspective itself, so effects never end up in the wrong place.
 * PRE: Client thread, while drawing. Positions are local units in the top level world.
 * POST: Remembers the camera of the last aim().
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
final class GameEye implements Eye
{
	/** Perspective doesn't show anything nearer the camera than this, or further out of the scene than these. */
	static final double NEAREST_DEPTH = 50;
	static final double LOWEST_SPOT = -5120;
	static final double HIGHEST_SPOT = 18432;
	/**
	 * How far apart the two can be before Perspective is used instead: this many pixels, and as many local units.
	 * The CPU renderer works in whole units, so rounding alone gives nearly that much.
	 */
	static final double MOST_APART = 2;

	private final Client client;
	private final Occlusion occlusion;
	/** The world and level being drawn. */
	private WorldView view;
	private int plane;
	/** Where the camera is, and which way it looks. */
	private double cameraX;
	private double cameraY;
	private double cameraZ;
	private double yawCos;
	private double yawSin;
	private double pitchCos;
	private double pitchSin;
	/** The zoom, and the middle of the game's view on the canvas. */
	private double zoom;
	private double middleX;
	private double middleY;
	/** Whether see() trusts its own maths this frame. */
	private boolean exact;
	/** Used by aim() to compare the two. */
	private final Seen trial = new Seen();

	/**
	 * WHAT: Makes an eye.
	 * FUNCTION: Stores the client and what knows about walls.
	 * WHY: One per overlay.
	 * PRE: Neither is null.
	 * POST: aim() must run before see().
	 * RETURN: Not applicable.
	 * THROWS: NullPointerException if either is null.
	 */
	GameEye(Client client, Occlusion occlusion)
	{
		this.client = Checks.notNull(client, "client");
		this.occlusion = Checks.notNull(occlusion, "occlusion");
	}

	/**
	 * WHAT: Reads the camera for this frame.
	 * FUNCTION: The GPU renderer uses a finer camera position than the CPU one, so it reads whichever is in use. It
	 * then sees one spot both ways, and trusts its own maths only when they agree within MOST_APART.
	 * WHY: The camera moves between frames, never during one.
	 * PRE: Client thread; world isn't null; (x, y) is a spot likely to be on screen, such as where you stand.
	 * POST: see() uses this camera.
	 * RETURN: Nothing.
	 * THROWS: NullPointerException if world is null.
	 */
	void aim(WorldView world, int level, double x, double y)
	{
		view = Checks.notNull(world, "world");
		plane = level;
		double yaw;
		double pitch;
		if (client.isGpu())
		{
			cameraX = client.getCameraFpX();
			cameraY = client.getCameraFpY();
			cameraZ = client.getCameraFpZ();
			yaw = client.getCameraFpYaw();
			pitch = client.getCameraFpPitch();
		}
		else
		{
			cameraX = client.getCameraX();
			cameraY = client.getCameraY();
			cameraZ = client.getCameraZ();
			yaw = client.getCameraYaw() * Perspective.UNIT14;
			pitch = client.getCameraPitch() * Perspective.UNIT14;
		}
		yawCos = Math.cos(yaw);
		yawSin = Math.sin(yaw);
		pitchCos = Math.cos(pitch);
		pitchSin = Math.sin(pitch);
		zoom = client.getScale();
		middleX = client.getViewportWidth() / 2.0 + client.getViewportXOffset();
		middleY = client.getViewportHeight() / 2.0 + client.getViewportYOffset();
		exact = true;
		exact = agrees(x, y);
	}

	/**
	 * WHAT: Whether its own maths and Perspective put a spot in the same place.
	 * FUNCTION: Sees the spot with both and compares them. When neither sees it, they agree.
	 * WHY: The check that keeps effects in the right place after a RuneLite update.
	 * PRE: The camera has just been read.
	 * POST: trial is written over.
	 * RETURN: true when they agree
	 * THROWS: Nothing.
	 */
	private boolean agrees(double x, double y)
	{
		LocalPoint spot = new LocalPoint((int) x, (int) y, view);
		Point rounded = Perspective.localToCanvas(client, spot, plane, 0);
		boolean seen = see(spot.getX(), spot.getY(), 0, trial);
		if (rounded == null || !seen)
		{
			return rounded == null && !seen;
		}
		double slack = MOST_APART * (1 + zoom / trial.getDepth());
		return Math.abs(rounded.getX() - trial.getX()) <= slack && Math.abs(rounded.getY() - trial.getY()) <= slack;
	}

	/**
	 * WHAT: Where a spot shows on screen.
	 * FUNCTION: Takes the spot's offset from the camera and turns it by the camera's yaw, then its pitch. What's left
	 * is how far right, down and away it is, and dividing by how far away gives the pixels.
	 * WHY: Every HD effect is placed with this.
	 * PRE: Client thread, after aim() this frame; seen isn't null.
	 * POST: seen is filled in when it returns true.
	 * RETURN: false when the spot is behind the camera or off the map
	 * THROWS: Nothing.
	 */
	@Override
	public boolean see(double x, double y, double z, Seen seen)
	{
		if (view == null || x < LOWEST_SPOT || y < LOWEST_SPOT || x > HIGHEST_SPOT || y > HIGHEST_SPOT)
		{
			return false;
		}
		LocalPoint spot = new LocalPoint((int) Math.floor(x), (int) Math.floor(y), view);
		double dx = x - cameraX;
		double dy = y - cameraY;
		double dz = Perspective.getTileHeight(client, spot, plane) - z - cameraZ;
		double right = dx * yawCos + dy * yawSin;
		double forward = dy * yawCos - dx * yawSin;
		double down = dz * pitchCos - forward * pitchSin;
		double away = forward * pitchCos + dz * pitchSin;
		if (away < NEAREST_DEPTH)
		{
			return false;
		}
		double perUnit = zoom / away;
		if (exact)
		{
			seen.set(middleX + right * perUnit, middleY + down * perUnit, away, perUnit);
			return true;
		}
		Point rounded = Perspective.localToCanvas(client, spot, plane, (int) z);
		if (rounded == null)
		{
			return false;
		}
		seen.set(rounded.getX(), rounded.getY(), away, perUnit);
		return true;
	}

	/**
	 * WHAT: Whether something stands between the camera and a spot.
	 * FUNCTION: Asks Occlusion with the spot and where it shows.
	 * WHY: Nothing in the HD look shows through walls, trees or roofs, the same as in the original look.
	 * PRE: Client thread, after Occlusion.collect() this frame; seen was filled in by see() for this spot.
	 * POST: Nothing changes.
	 * RETURN: true when it's hidden
	 * THROWS: Nothing.
	 */
	@Override
	public boolean hides(double x, double y, double z, Seen seen)
	{
		return occlusion.hides(x, y, z, seen.getX(), seen.getY());
	}
}
