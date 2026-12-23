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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;

/**
 * WHAT: Follows you (and, if chosen, other players and NPCs) every frame and turns walking into footstep effects.
 * FUNCTION: frame() feeds each walker's position to its Walker; each STEP plays Effects.step() for the ground under
 * it, your ARRIVAL plays Effects.arrival() (except right after a climb), and your steps beside water start shore
 * ripples.
 * WHY: Keeps the per-frame walking logic out of the drawing code, and lets one recipe serve everyone.
 * PRE: Client thread only.
 * POST: Particles and marks are added; walkers are remembered between frames.
 * RETURN: Not applicable.
 * THROWS: Not applicable; see each method.
 */
@Singleton
class Footsteps
{
	/** How far away others' steps still count, in local units (twelve tiles). */
	static final double OTHERS_RANGE = 12 * Ground.TILE_SIZE;
	/** The most other walkers followed at once. */
	static final int MAX_OTHERS = 24;
	/** Others' effects are this much smaller than yours. */
	static final double OTHERS_SIZE = 0.6;
	/** The chance a step beside water starts a ripple. */
	static final double SHORE_CHANCE = 0.5;
	/** How far in from the water tile's edge a shore ripple starts, in local units. */
	static final double SHORE_INSET = 24;
	/** Keys for others' walkers: NPC indexes are shifted up so they never clash with player ids. */
	static final long NPC_KEY = 1L << 32;
	/** A floor change within this many tiles of where you were is stairs or a ladder, not a teleport. */
	static final int CLIMB_REACH_TILES = 5;
	/** How long after a climbing animation or floor step an arrival still counts as the climb, in game ticks. */
	static final int CLIMB_WAIT_TICKS = 4;
	/** Your animation while climbing up a ladder. */
	static final int LADDER_UP_ANIMATION = 828;
	/** Your animation while climbing down a ladder or trapdoor (it's also kneeling, such as burying bones). */
	static final int LADDER_DOWN_ANIMATION = 827;
	/** The tick of your last climbing animation or floor step when there's been none yet. */
	private static final int NO_CLIMB = Integer.MIN_VALUE / 2;

	private final Client client;
	private final Ground ground;
	private final ImmersiveWorldConfig config;
	/** Keeps other players' steps off in PvP areas. */
	private final PvpGuard pvpGuard;

	/** Your walker. */
	private final Walker me = new Walker();
	/** Others' walkers, by key. */
	private final Map<Long, Walker> others = new HashMap<>();
	/** The tick of your last climbing animation or floor step, or NO_CLIMB. */
	private int climbTick = NO_CLIMB;
	/** Where you were last frame, or null before the first. */
	private WorldPoint lastSpot;

	/**
	 * WHAT: Makes the footstep follower.
	 * FUNCTION: Stores what it needs.
	 * WHY: Injected by RuneLite, one per plugin.
	 * PRE: None of the arguments are null.
	 * POST: No walkers yet.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	@Inject
	Footsteps(Client client, Ground ground, ImmersiveWorldConfig config, PvpGuard pvpGuard)
	{
		this.client = client;
		this.ground = ground;
		this.config = config;
		this.pvpGuard = pvpGuard;
	}

	/**
	 * WHAT: Forgets everyone's position.
	 * FUNCTION: Resets your walker (expecting an arrival when asked) and drops the others.
	 * WHY: After a new area loads, old positions mean nothing; a teleport's landing should still get its puff.
	 * PRE: Client thread.
	 * POST: The next frame only records positions (or plays your arrival).
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void reset(boolean arriving)
	{
		if (arriving)
		{
			me.expectArrival();
		}
		else
		{
			me.reset();
		}
		others.clear();
	}

	/**
	 * WHAT: Whether moving from one spot to another is climbing stairs or a ladder.
	 * FUNCTION: It is when the floor changed and you stayed within CLIMB_REACH_TILES across the ground.
	 * WHY: Stairs and short ladders move you to a new floor in a way that looks just like a teleport, but they keep
	 * you where you were on the map; teleports take you somewhere else.
	 * PRE: None; either spot may be null.
	 * POST: Nothing changes.
	 * RETURN: true for a short move between floors
	 * THROWS: Nothing.
	 */
	static boolean isFloorStep(WorldPoint from, WorldPoint to)
	{
		return from != null && to != null && from.getPlane() != to.getPlane()
			&& Math.abs(from.getX() - to.getX()) <= CLIMB_REACH_TILES
			&& Math.abs(from.getY() - to.getY()) <= CLIMB_REACH_TILES;
	}

	/**
	 * WHAT: Whether an animation is you climbing a ladder.
	 * FUNCTION: Compares it with LADDER_UP_ANIMATION and LADDER_DOWN_ANIMATION.
	 * WHY: Ladders into dungeons move you far across the map, so the floor rule alone misses them.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true for a climbing animation
	 * THROWS: Nothing.
	 */
	static boolean isClimbAnimation(int animation)
	{
		return animation == LADDER_UP_ANIMATION || animation == LADDER_DOWN_ANIMATION;
	}

	/**
	 * WHAT: One frame of walking.
	 * FUNCTION:
	 * 1. Your position goes to your walker, unless you're on a boat or another moving world; your steps
	 *    and arrival play, except an arrival right after a climb (unlessClimbing()).
	 * 2. With others on, each player (and NPC, for EVERYONE) within OTHERS_RANGE, up to MAX_OTHERS, does the same at
	 *    OTHERS_SIZE, without arrivals or shore ripples. Walkers for anyone no longer near are dropped.
	 * 3. In a PvP area (PvpGuard), other players are left out, so their walkers drop; NPCs still count.
	 * WHY: Called by the overlay every frame.
	 * PRE: Client thread. dt is seconds; amount is the Particle density (1 is normal); hd is null in the original look.
	 * POST: Particles and marks may be added, or in the HD look, things in hd.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	void frame(Particles particles, Marks marks, HdWorld hd, double dt, double amount)
	{
		Player player = client.getLocalPlayer();
		WorldView view = client.getTopLevelWorldView();
		if (player == null || view == null || player.getWorldView() != view)
		{
			me.reset();
			others.clear();
			return;
		}
		LocalPoint here = player.getLocalLocation();
		play(particles, marks, hd, view, unlessClimbing(me.update(here.getX(), here.getY(), dt), player), amount, true);

		ImmersiveWorldConfig.Others whose = config.others();
		if (whose == ImmersiveWorldConfig.Others.OFF)
		{
			others.clear();
			return;
		}
		List<Actor> near = new ArrayList<>();
		List<Long> keys = new ArrayList<>();
		// Other players' footprints could show where someone went, so they stay off where PvP is possible.
		boolean playersShown = !pvpGuard.inPvpArea();
		for (Player other : view.players())
		{
			if (playersShown && other != player && near.size() < MAX_OTHERS && isNear(other, here, view))
			{
				near.add(other);
				keys.add((long) other.getId());
			}
		}
		if (whose == ImmersiveWorldConfig.Others.EVERYONE)
		{
			for (NPC npc : view.npcs())
			{
				if (near.size() < MAX_OTHERS && isNear(npc, here, view))
				{
					near.add(npc);
					keys.add(NPC_KEY + npc.getIndex());
				}
			}
		}
		Set<Long> seen = new HashSet<>(keys);
		others.keySet().retainAll(seen);
		for (int i = 0; i < near.size(); i++)
		{
			LocalPoint at = near.get(i).getLocalLocation();
			Walker walker = others.computeIfAbsent(keys.get(i), key -> new Walker());
			play(particles, marks, hd, view, walker.update(at.getX(), at.getY(), dt), amount * OTHERS_SIZE, false);
		}
	}

	/**
	 * WHAT: Drops your arrival when it came from climbing.
	 * FUNCTION: Notes the tick of any climbing animation or floor step (isFloorStep()), then drops an ARRIVAL that
	 * comes within CLIMB_WAIT_TICKS of one. Your spot is remembered for the next frame.
	 * WHY: Stairs and ladders shouldn't puff dust like a teleport.
	 * PRE: Client thread; player isn't null. step may be null.
	 * POST: Your spot and any climbing animation are remembered.
	 * RETURN: step, or null when it was a climb's arrival
	 * THROWS: Nothing.
	 */
	private Walker.Step unlessClimbing(Walker.Step step, Player player)
	{
		int tick = client.getTickCount();
		WorldPoint spot = player.getWorldLocation();
		if (isClimbAnimation(player.getAnimation()) || isFloorStep(lastSpot, spot))
		{
			climbTick = tick;
		}
		lastSpot = spot;
		boolean climbed = tick >= climbTick && tick - climbTick <= CLIMB_WAIT_TICKS;
		return step != null && step.type == Walker.Type.ARRIVAL && climbed ? null : step;
	}

	/**
	 * WHAT: Whether an actor is close enough to follow.
	 * FUNCTION: Checks it's on the same world and within OTHERS_RANGE of you.
	 * WHY: Far-off and boat-bound walkers aren't worth drawing.
	 * PRE: Client thread; none of the arguments are null.
	 * POST: Nothing changes.
	 * RETURN: true when it's near
	 * THROWS: Nothing.
	 */
	private static boolean isNear(Actor actor, LocalPoint here, WorldView view)
	{
		LocalPoint at = actor.getLocalLocation();
		return actor.getWorldView() == view && at != null
			&& Math.hypot(at.getX() - here.getX(), at.getY() - here.getY()) <= OTHERS_RANGE;
	}

	/**
	 * WHAT: Plays one step or arrival.
	 * FUNCTION: Reads the ground under it, then:
	 * 1. an ARRIVAL (yours only) plays Effects.arrival() when Arrival dust is on;
	 * 2. a STEP plays Effects.step() with puffs and footprints as set, and, for you, a shore ripple when water
	 *    is beside you.
	 * In the HD look, HdWorld plays them instead, following the same settings.
	 * WHY: Shared by you and others.
	 * PRE: Client thread. step may be null (nothing to do); hd is null in the original look.
	 * POST: Particles and marks may be added, or things in hd.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void play(Particles particles, Marks marks, HdWorld hd, WorldView view, Walker.Step step, double amount,
		boolean mine)
	{
		if (step == null)
		{
			return;
		}
		Surface.Kind kind = ground.kindAtLocal(step.x, step.y);
		if (step.type == Walker.Type.ARRIVAL)
		{
			if (mine && config.arrivalDust())
			{
				if (hd != null)
				{
					hd.arrive(kind, step.x, step.y, amount);
				}
				else
				{
					Effects.arrival(particles, marks, kind, step.x, step.y, amount);
				}
			}
			return;
		}
		boolean puffs = config.footsteps();
		double printSeconds = config.footprints() ? config.footprintSeconds() : 0;
		if (puffs || printSeconds > 0)
		{
			if (hd != null)
			{
				hd.foot(kind, step, amount, printSeconds, puffs);
			}
			else
			{
				Effects.step(particles, marks, kind, step, amount, printSeconds, puffs);
			}
		}
		if (mine && config.shoreRipples() && kind != Surface.Kind.WATER)
		{
			shore(particles, marks, hd, view, step);
		}
	}

	/**
	 * WHAT: Maybe starts a ripple on water beside you.
	 * FUNCTION: Looks at the eight tiles around yours; if any are water, with SHORE_CHANCE it picks one and starts a
	 * ripple just inside its edge nearest you.
	 * WHY: Walking along a shore, the water stirs as you pass.
	 * PRE: Client thread; hd is null in the original look.
	 * POST: Maybe one ripple is added.
	 * RETURN: Nothing.
	 * THROWS: Nothing.
	 */
	private void shore(Particles particles, Marks marks, HdWorld hd, WorldView view, Walker.Step step)
	{
		int sceneX = (int) step.x / Ground.TILE_SIZE;
		int sceneY = (int) step.y / Ground.TILE_SIZE;
		List<int[]> water = new ArrayList<>();
		for (int dx = -1; dx <= 1; dx++)
		{
			for (int dy = -1; dy <= 1; dy++)
			{
				if ((dx != 0 || dy != 0) && ground.kindAt(view, sceneX + dx, sceneY + dy) == Surface.Kind.WATER)
				{
					int[] offset =
					{
						dx, dy
					};
					water.add(offset);
				}
			}
		}
		if (water.isEmpty() || particles.between(0, 1) >= SHORE_CHANCE)
		{
			return;
		}
		int[] pick = water.get(Math.min(water.size() - 1, (int) particles.between(0, water.size())));
		double cx = (sceneX + pick[0]) * Ground.TILE_SIZE + Ground.TILE_SIZE / 2.0;
		double cy = (sceneY + pick[1]) * Ground.TILE_SIZE + Ground.TILE_SIZE / 2.0;
		double reach = Ground.TILE_SIZE / 2.0 - SHORE_INSET;
		double length = Math.hypot(pick[0], pick[1]);
		double edgeX = cx - pick[0] / length * reach;
		double edgeY = cy - pick[1] / length * reach;
		if (hd != null)
		{
			hd.shore(edgeX, edgeY);
		}
		else
		{
			Effects.shoreRipple(marks, edgeX, edgeY);
		}
	}
}
