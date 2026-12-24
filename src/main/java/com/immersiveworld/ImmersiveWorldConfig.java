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

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

/**
 * WHAT: Settings for Immersive World.
 * FUNCTION: The HD look switch comes first, above the sections (each a @ConfigSection), which group the rest:
 * 1. Footsteps: puffs, footprints, shore ripples, arrival dust, and whose steps count;
 * 2. Ambience: snowfall, sand wisps, pollen, embers, water glints, falling ash, cold breath, indoor dust,
 *    weather, sky tint, weather density and snow piles;
 * 3. Living world: falling leaves, fire smoke, fountain mist, butterflies, swamp and cave life, haunted dead trees;
 * 4. Look: particle density, range and quality, and how long footprints last;
 * 5. Debug: the surface grid, closed by default.
 * WHY: Every effect can be turned off on its own, so players keep only what they like.
 * PRE: None.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: Not applicable.
 */
@ConfigGroup(ImmersiveWorldConfig.CONFIG_GROUP)
public interface ImmersiveWorldConfig extends Config
{
	/** The config group name. */
	String CONFIG_GROUP = "immersiveworld";
	/** Particle density range and default, as a percentage. */
	int MIN_SIZE = 25;
	int MAX_SIZE = 200;
	int DEFAULT_SIZE = 100;
	/** Particle range limits and default, as a percentage of the normal reach. */
	int MIN_RANGE = 50;
	int MAX_RANGE = 400;
	int DEFAULT_RANGE = 100;
	/** Weather density limits and default, as a percentage of the normal rain and snow. */
	int MIN_WEATHER = 10;
	int MAX_WEATHER = 200;
	int DEFAULT_WEATHER = 100;
	/** The most particles alive at once at each Quality. */
	int LOW_LIMIT = 300;
	int MEDIUM_LIMIT = 600;
	int HIGH_LIMIT = 900;
	/** Footprint time range and default, in seconds. */
	int MIN_PRINT_SECONDS = 3;
	int MAX_PRINT_SECONDS = 30;
	int DEFAULT_PRINT_SECONDS = 10;
	/** The furthest the debug grid reaches, and its default, in tiles. */
	int MAX_RADIUS = 15;
	int DEFAULT_RADIUS = 6;

	/**
	 * WHAT: Whose footsteps make effects besides yours.
	 * FUNCTION: OFF is only you; PLAYERS adds other players; EVERYONE adds NPCs too.
	 * WHY: Busy places can get noisy, so it starts with only you.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	enum Others
	{
		OFF("Only me"),
		PLAYERS("Players"),
		EVERYONE("Players and NPCs");

		/** The name shown in the dropdown. */
		private final String label;

		/**
		 * WHAT: Makes a choice.
		 * FUNCTION: Stores its label.
		 * WHY: Enum constructor.
		 * PRE: label isn't null.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Others(String label)
		{
			this.label = label;
		}

		/**
		 * WHAT: The name shown in the dropdown.
		 * FUNCTION: Returns the label.
		 * WHY: RuneLite shows toString() in config dropdowns.
		 * PRE: None.
		 * POST: Nothing changes.
		 * RETURN: the label
		 * THROWS: Nothing.
		 */
		@Override
		public String toString()
		{
			return label;
		}
	}

	/**
	 * WHAT: How fancy particles are drawn, and how many may be alive at once.
	 * FUNCTION: LOW draws plain soft puffs and allows LOW_LIMIT; MEDIUM adds white-hot lights, glint halos and
	 * colours that change with age and allows MEDIUM_LIMIT; HIGH adds shadows under leaves and butterflies,
	 * fireflies' glow on the ground, spark trails and eight-point glints, and allows HIGH_LIMIT.
	 * WHY: Slower computers can keep the effects without the cost.
	 * PRE: Not applicable.
	 * POST: Not applicable.
	 * RETURN: Not applicable.
	 * THROWS: Nothing.
	 */
	enum Quality
	{
		LOW("Low", LOW_LIMIT, false, false),
		MEDIUM("Medium", MEDIUM_LIMIT, true, false),
		HIGH("High", HIGH_LIMIT, true, true);

		/** The name shown in the dropdown. */
		private final String label;
		/** The most particles alive at once. */
		final int limit;
		/** Whether lights glow white-hot, glints have halos, raindrops splash in crowns and colours change with age. */
		final boolean glow;
		/**
		 * Whether leaves and butterflies cast shadows, fireflies light the ground, sparks leave trails and glints
		 * become eight-point stars.
		 */
		final boolean details;

		/**
		 * WHAT: Makes a choice.
		 * FUNCTION: Stores its label, particle limit and what it draws.
		 * WHY: Enum constructor.
		 * PRE: label isn't null; limit is more than 0. details is only set where glow is too.
		 * POST: Not applicable.
		 * RETURN: Not applicable.
		 * THROWS: Nothing.
		 */
		Quality(String label, int limit, boolean glow, boolean details)
		{
			this.label = label;
			this.limit = limit;
			this.glow = glow;
			this.details = details;
		}

		/**
		 * WHAT: The name shown in the dropdown.
		 * FUNCTION: Returns the label.
		 * WHY: RuneLite shows toString() in config dropdowns.
		 * PRE: None.
		 * POST: Nothing changes.
		 * RETURN: the label
		 * THROWS: Nothing.
		 */
		@Override
		public String toString()
		{
			return label;
		}
	}

	/** Footstep effects. */
	@ConfigSection(name = "Footsteps", description = "What the ground does when you walk", position = 0)
	String FOOTSTEPS_SECTION = "footsteps";

	/** Ambience effects. */
	@ConfigSection(name = "Ambience", description = "The weather around you, chosen by the ground", position = 1)
	String AMBIENCE_SECTION = "ambience";

	/** Living scenery effects. */
	@ConfigSection(name = "Living world",
		description = "Trees, fires, fountains, caves and wildlife that move on their own", position = 2)
	String LIVING_SECTION = "living";

	/** How it looks. */
	@ConfigSection(name = "Look", description = "Density, range, quality and timing", position = 3)
	String LOOK_SECTION = "look";

	/** Debug tools. */
	@ConfigSection(name = "Debug", description = "Shows what the plugin thinks each tile is", position = 4,
		closedByDefault = true)
	String DEBUG_SECTION = "debug";

	/**
	 * WHAT: Whether everything shows in the HD look.
	 * FUNCTION: A switch, on by default, at the very top of the settings.
	 * WHY: Off brings back the original look exactly as it was. Every other setting works in both.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true when on
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "hdLook", name = "HD look",
		description = "Smoother and more detailed effects, all moved by one wind. Off brings back the original look",
		position = -1)
	default boolean hdLook()
	{
		return true;
	}

	/**
	 * WHAT: Whether footsteps kick up the ground.
	 * FUNCTION: A switch, on by default.
	 * WHY: The main effect: grass flecks, dust, snow powder, grit and splashes.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show them
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "footsteps", name = "Footsteps",
		description = "Grass flecks, dust, snow powder, grit and splashes as you walk", section = FOOTSTEPS_SECTION,
		position = 1)
	default boolean footsteps()
	{
		return true;
	}

	/**
	 * WHAT: Whether you leave footprints in snow and sand.
	 * FUNCTION: A switch, on by default.
	 * WHY: A trail that fades behind you.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to leave them
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "footprints", name = "Footprints",
		description = "Prints in snow and sand that fade. The HD look adds faint ones on dirt",
		section = FOOTSTEPS_SECTION, position = 2)
	default boolean footprints()
	{
		return true;
	}

	/**
	 * WHAT: Whether water beside you ripples as you pass.
	 * FUNCTION: A switch, on by default.
	 * WHY: Walking along a shore, the water stirs.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show them
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "shoreRipples", name = "Shore ripples", description = "Water beside you ripples as you pass",
		section = FOOTSTEPS_SECTION, position = 3)
	default boolean shoreRipples()
	{
		return true;
	}

	/**
	 * WHAT: Whether arriving somewhere new throws up the ground.
	 * FUNCTION: A switch, on by default.
	 * WHY: Teleports land with a puff of the ground they land on.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "arrivalDust", name = "Arrival dust", description = "A ring of the ground when you teleport",
		section = FOOTSTEPS_SECTION, position = 4)
	default boolean arrivalDust()
	{
		return true;
	}

	/**
	 * WHAT: Whose footsteps make effects besides yours.
	 * FUNCTION: A dropdown, Only me by default.
	 * WHY: Others' steps make busy places feel alive, but can get noisy. Other players' steps are always off in PvP
	 * areas, so they can't help anyone in a fight.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the choice
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "others", name = "Whose steps", description = "Also show other players' or NPCs' steps."
		+ " Other players' steps are off in PvP areas",
		section = FOOTSTEPS_SECTION, position = 5)
	default Others others()
	{
		return Others.OFF;
	}

	/**
	 * WHAT: Whether it snows in snowy places.
	 * FUNCTION: A switch, on by default.
	 * WHY: Snowfields feel cold when flakes drift down.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "snowfall", name = "Snowfall", description = "Flakes drift down where the ground is snowy",
		section = AMBIENCE_SECTION, position = 1)
	default boolean snowfall()
	{
		return true;
	}

	/**
	 * WHAT: Whether sand blows in deserts.
	 * FUNCTION: A switch, on by default.
	 * WHY: Low wisps of sand make deserts feel windy and dry.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show them
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "sandWisps", name = "Sand wisps", description = "Sand blows across deserts (not beaches)",
		section = AMBIENCE_SECTION, position = 2)
	default boolean sandWisps()
	{
		return true;
	}

	/**
	 * WHAT: Whether pollen floats over grassland.
	 * FUNCTION: A switch, on by default.
	 * WHY: A few pale motes make fields feel warm and calm.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "pollen", name = "Pollen", description = "Pale motes float over grassland",
		section = AMBIENCE_SECTION, position = 3)
	default boolean pollen()
	{
		return true;
	}

	/**
	 * WHAT: Whether embers rise from lava.
	 * FUNCTION: A switch, on by default.
	 * WHY: Lava should feel hot.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show them
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "embers", name = "Embers", description = "Sparks rise from lava nearby",
		section = AMBIENCE_SECTION, position = 4)
	default boolean embers()
	{
		return true;
	}

	/**
	 * WHAT: Whether water twinkles.
	 * FUNCTION: A switch, on by default.
	 * WHY: Light catching the water makes it feel alive.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show them
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "waterGlints", name = "Water glints", description = "Light twinkles on water nearby",
		section = AMBIENCE_SECTION, position = 5)
	default boolean waterGlints()
	{
		return true;
	}

	/**
	 * WHAT: Whether ash falls near lava.
	 * FUNCTION: A switch, on by default.
	 * WHY: Volcanic places should feel hot and smoky.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "fallingAsh", name = "Falling ash", description = "Grey ash drifts down near lots of lava",
		section = AMBIENCE_SECTION, position = 6)
	default boolean fallingAsh()
	{
		return true;
	}

	/**
	 * WHAT: Whether your breath shows in the cold.
	 * FUNCTION: A switch, on by default.
	 * WHY: Nothing says cold like seeing your breath.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "coldBreath", name = "Cold breath", description = "Your breath puffs white on snowy ground",
		section = AMBIENCE_SECTION, position = 7)
	default boolean coldBreath()
	{
		return true;
	}

	/**
	 * WHAT: Whether dust floats indoors.
	 * FUNCTION: A switch, on by default.
	 * WHY: Quiet rooms feel lived in with a little dust in the air.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "indoorDust", name = "Indoor dust", description = "Dust motes hang in the air indoors",
		section = AMBIENCE_SECTION, position = 8)
	default boolean indoorDust()
	{
		return true;
	}

	/**
	 * WHAT: Whether weather fronts roll through.
	 * FUNCTION: Off by default until it is built out. Each region has its own climate (Morytania gloomy, the
	 * desert dry, Karamja tropical, the north cold); an hourly front brings drizzle or rain that builds and eases, the
	 * same for everyone there. On snowy ground it snows instead.
	 * WHY: Weather that changes with the place makes walking somewhere feel like going somewhere.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "weather", name = "Weather",
		description = "Drizzle, rain and snow that change with the region", section = AMBIENCE_SECTION, position = 9)
	default boolean weather()
	{
		return false;
	}

	/**
	 * WHAT: Whether the sky darkens while it rains.
	 * FUNCTION: A switch, on by default; it only shows while Weather is on and rain falls. Lighter under a roof and
	 * kept faint in PvP areas.
	 * WHY: Rain under a bright sky looks pasted on, but some players want the view kept bright.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "skyTint", name = "Sky tint",
		description = "The sky darkens while it rains (needs Weather)", section = AMBIENCE_SECTION, position = 10)
	default boolean skyTint()
	{
		return true;
	}

	/**
	 * WHAT: How thick the weather is.
	 * FUNCTION: A percentage of the normal rain and snow, MIN_WEATHER to MAX_WEATHER, 100 by default. It also sets how
	 * much of the particle limit the weather may use.
	 * WHY: Rain is the heaviest effect to draw, so turning it down helps a slow computer and leaves everything else
	 * as it was.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the percentage
	 * THROWS: Nothing.
	 */
	@Range(min = MIN_WEATHER, max = MAX_WEATHER)
	@Units(Units.PERCENT)
	@ConfigItem(keyName = "weatherDensity", name = "Weather density",
		description = "How much rain and snow falls. Lower it if rain slows your game (needs Weather)",
		section = AMBIENCE_SECTION, position = 11)
	default int weatherDensity()
	{
		return DEFAULT_WEATHER;
	}

	/**
	 * WHAT: Whether piles of snow lie on snowy ground.
	 * FUNCTION: A switch, on by default; it only shows while Weather is on. Never in PvP areas.
	 * WHY: Rain leaves puddles, and this is what snow leaves.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show them
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "snowPiles", name = "Snow piles",
		description = "Snow piles up in snowy places and grows while it snows (needs Weather)",
		section = AMBIENCE_SECTION, position = 12)
	default boolean snowPiles()
	{
		return true;
	}

	/**
	 * WHAT: Whether trees drop leaves.
	 * FUNCTION: A switch, on by default.
	 * WHY: Trees that shed a leaf now and then feel alive.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "fallingLeaves", name = "Falling leaves",
		description = "Leaves drift down from trees near you", section = LIVING_SECTION, position = 1)
	default boolean fallingLeaves()
	{
		return true;
	}

	/**
	 * WHAT: Whether fires smoke and spark.
	 * FUNCTION: A switch, on by default.
	 * WHY: A fire should give off more than light.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "fireSmoke", name = "Fire smoke", description = "Fires, torches and braziers smoke and spark",
		section = LIVING_SECTION, position = 2)
	default boolean fireSmoke()
	{
		return true;
	}

	/**
	 * WHAT: Whether fountains mist.
	 * FUNCTION: A switch, on by default.
	 * WHY: Falling water fills the air around it.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "fountainMist", name = "Fountain mist",
		description = "Fountains and waterfalls throw up mist and spray", section = LIVING_SECTION, position = 3)
	default boolean fountainMist()
	{
		return true;
	}

	/**
	 * WHAT: Whether butterflies fly over grass.
	 * FUNCTION: A switch, on by default.
	 * WHY: Meadows feel alive with a few butterflies about.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "butterflies", name = "Butterflies", description = "Butterflies flutter over grassland",
		section = LIVING_SECTION, position = 4)
	default boolean butterflies()
	{
		return true;
	}

	/**
	 * WHAT: Whether swamps get fireflies and mist.
	 * FUNCTION: A switch, on by default.
	 * WHY: Swamps should feel murky and strange.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "swampLife", name = "Swamp life", description = "Fireflies blink and mist hangs over swamps",
		section = LIVING_SECTION, position = 5)
	default boolean swampLife()
	{
		return true;
	}

	/**
	 * WHAT: Whether caves and dungeons come alive.
	 * FUNCTION: On by default. Underground, water drips from the ceiling and splashes, bats flit past, fish swim, rise
	 * and leap in cave pools, mist hugs the floor, fungus gives off glowing spores and dust hangs in torch light.
	 * WHY: Caves had nothing of their own, so going underground felt still.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "caveLife", name = "Cave life",
		description = "Underground: dripping water, bats, fish in cave pools, floor mist, glowing spores and"
			+ " dust in torch light",
		section = LIVING_SECTION, position = 6)
	default boolean caveLife()
	{
		return true;
	}

	/**
	 * WHAT: Whether dead trees are haunted.
	 * FUNCTION: On by default. Pale will-o'-wisps wander round dead and bare trees, a few dry grey leaves fall and
	 * cold mist hugs the ground at their roots. Bare trees the game names just "Tree", such as the Wilderness's, are
	 * found by their shape and no longer drop green leaves.
	 * WHY: Dead trees did nothing, or shed green leaves, which looked wrong in the Wilderness.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "deadTrees", name = "Haunted dead trees",
		description = "Will-o'-wisps, dry leaves and cold mist at dead trees", section = LIVING_SECTION, position = 7)
	default boolean deadTrees()
	{
		return true;
	}

	/**
	 * WHAT: How many particles every effect makes.
	 * FUNCTION: A percentage, MIN_SIZE to MAX_SIZE, 100 by default. Its key stays "effectSize", so saved settings
	 * carry over from when it was called Effect size.
	 * WHY: Some like it subtle, some like it lively.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the percentage
	 * THROWS: Nothing.
	 */
	@Range(min = MIN_SIZE, max = MAX_SIZE)
	@Units(Units.PERCENT)
	@ConfigItem(keyName = "effectSize", name = "Particle density",
		description = "How many particles each effect makes", section = LOOK_SECTION, position = 1)
	default int effectSize()
	{
		return DEFAULT_SIZE;
	}

	/**
	 * WHAT: How far from you the weather, wildlife and scenery reach.
	 * FUNCTION: A percentage of the normal reach, MIN_RANGE to MAX_RANGE, 100 by default. Wider ranges also make
	 * more particles over the bigger area, up to the Particle quality's limit; they fade out towards the edge.
	 * WHY: Snow, pollen and butterflies only filled a small square around you; some want them to reach further.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the percentage
	 * THROWS: Nothing.
	 */
	@Range(min = MIN_RANGE, max = MAX_RANGE)
	@Units(Units.PERCENT)
	@ConfigItem(keyName = "particleRange", name = "Particle range",
		description = "How far from you weather, wildlife and scenery effects appear", section = LOOK_SECTION,
		position = 2)
	default int particleRange()
	{
		return DEFAULT_RANGE;
	}

	/**
	 * WHAT: How long footprints last.
	 * FUNCTION: Seconds, MIN_PRINT_SECONDS to MAX_PRINT_SECONDS, 10 by default.
	 * WHY: Longer trails look good in snow but can clutter busy places.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the seconds
	 * THROWS: Nothing.
	 */
	@Range(min = MIN_PRINT_SECONDS, max = MAX_PRINT_SECONDS)
	@Units(Units.SECONDS)
	@ConfigItem(keyName = "footprintSeconds", name = "Footprint time", description = "How long footprints last",
		section = LOOK_SECTION, position = 4)
	default int footprintSeconds()
	{
		return DEFAULT_PRINT_SECONDS;
	}

	/**
	 * WHAT: How fancy particles are drawn.
	 * FUNCTION: A Quality, HIGH by default.
	 * WHY: Lets slower computers draw plainer particles.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the quality
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "particleQuality", name = "Particle quality",
		description = "Low: plain and fewer particles. Medium: glowing lights. High: adds shadows, ground glow, "
			+ "spark trails, star glints and more particles",
		section = LOOK_SECTION, position = 3)
	default Quality particleQuality()
	{
		return Quality.HIGH;
	}

	/**
	 * WHAT: Whether the surface grid shows.
	 * FUNCTION: A switch, off by default.
	 * WHY: Shows what each nearby tile is read as, with an info box for the tile under you, to report wrong tiles.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show it
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "surfaceGrid", name = "Surface grid",
		description = "Colours nearby tiles by the ground they're read as, with the data under you",
		section = DEBUG_SECTION, position = 1)
	default boolean surfaceGrid()
	{
		return false;
	}

	/**
	 * WHAT: How far the surface grid reaches.
	 * FUNCTION: Tiles from you in each direction, 1 to MAX_RADIUS, 6 by default.
	 * WHY: A bigger grid shows more at once but is busier.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the radius in tiles
	 * THROWS: Nothing.
	 */
	@Range(min = 1, max = MAX_RADIUS)
	@ConfigItem(keyName = "gridRadius", name = "Grid size", description = "Tiles from you in each direction",
		section = DEBUG_SECTION, position = 2)
	default int gridRadius()
	{
		return DEFAULT_RADIUS;
	}

	/**
	 * WHAT: Whether the things that can hide effects are outlined.
	 * FUNCTION: A switch, off by default.
	 * WHY: Shows which walls, objects, roofs and ground can hide effects nearby (blue when tested by their real
	 * shape, orange by one distance), to report effects that show through something.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: true to show them
	 * THROWS: Nothing.
	 */
	@ConfigItem(keyName = "showOccluders", name = "Show occluders",
		description = "Outlines the walls, objects, roofs and ground that can hide effects near you",
		section = DEBUG_SECTION, position = 3)
	default boolean showOccluders()
	{
		return false;
	}
}
