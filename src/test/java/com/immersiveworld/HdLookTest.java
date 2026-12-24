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

import com.immersiveworld.hd.Peek;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.config.ConfigItem;
import org.junit.Test;

/** Checks the "HD look" switch in the overlay itself: which look draws, and that the two never mix. */
public class HdLookTest
{
	private static final int SPOT = 6464;
	private static final int SCREEN_WIDTH = 773;
	private static final int SCREEN_HEIGHT = 511;
	/** How many frames are drawn, and how long apart in milliseconds. */
	private static final int FRAME_COUNT = 14;
	private static final long FRAME_MILLIS = 30;

	/** How far you walk in a frame of the test, in local units. */
	private static final int STRIDE = 24;
	/** How far a teleport takes you in the test, in local units. */
	private static final int TELEPORT = 1280;

	private final Map<String, Object> settings = new HashMap<>();
	private int spot = SPOT;
	private Surface.Kind floor = Surface.Kind.SNOW;
	private final BufferedImage screen = new BufferedImage(SCREEN_WIDTH, SCREEN_HEIGHT, BufferedImage.TYPE_INT_ARGB);
	private final WorldOverlay overlay = overlay();

	/** An overlay standing in the snow, with the plugin's own default settings except those in settings. */
	private WorldOverlay overlay()
	{
		WorldView world = Fakes.flatWorld(0);
		Map<String, Object> answers = Fakes.camera(world, SPOT, SPOT, true);
		Player player = Fakes.fake(Player.class, Map.of("getWorldView", world, "getLocalLocation",
			(Supplier<LocalPoint>) () -> new LocalPoint(spot, SPOT, world), "getLogicalHeight", 200));
		answers.put("getLocalPlayer", player);
		Client client = Fakes.client(answers);
		ImmersiveWorldConfig config = config();
		PvpGuard guard = new PvpGuard(client);
		Ambience ambience = new Ambience();
		ambience.set(1, 0, 0, Collections.emptyList(), Collections.emptyList());
		Ground ground = new Ground(client)
		{
			/** The same ground everywhere. */
			@Override
			Surface.Kind kindAtLocal(double x, double y)
			{
				return floor;
			}
		};
		return new WorldOverlay(client, config, new Footsteps(client, ground, config, guard), ambience,
			new Scenery(client), new Caves(), new Weather(), new SnowPiles(client), guard);
	}

	/** The plugin's settings: each answers from the map, or with its own default. */
	private ImmersiveWorldConfig config()
	{
		Class<?>[] types =
		{
			ImmersiveWorldConfig.class
		};
		return (ImmersiveWorldConfig) Proxy.newProxyInstance(HdLookTest.class.getClassLoader(), types,
			(proxy, method, args) ->
			{
				Object answer = settings.get(method.getName());
				return answer != null ? answer : MethodHandles.privateLookupIn(ImmersiveWorldConfig.class,
					MethodHandles.lookup()).unreflectSpecial(method, ImmersiveWorldConfig.class).bindTo(proxy)
					.invokeWithArguments();
			});
	}

	/** Draws frames for a moment. Returns how many pixels of the last one have anything on them. */
	private int play(int frames) throws InterruptedException
	{
		int count = 0;
		for (int i = 0; i < frames; i++)
		{
			Graphics2D g = screen.createGraphics();
			g.setBackground(new java.awt.Color(0, true));
			g.clearRect(0, 0, SCREEN_WIDTH, SCREEN_HEIGHT);
			overlay.render(g);
			g.dispose();
			Thread.sleep(FRAME_MILLIS);
		}
		for (int argb : screen.getRGB(0, 0, SCREEN_WIDTH, SCREEN_HEIGHT, null, 0, SCREEN_WIDTH))
		{
			count += argb >>> 24 > 0 ? 1 : 0;
		}
		return count;
	}

	/** One of the overlay's own fields. */
	private Object part(String name) throws ReflectiveOperationException
	{
		Field field = WorldOverlay.class.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(overlay);
	}

	/** How many things each look has alive, the HD one first. */
	private int[] alive() throws ReflectiveOperationException
	{
		return new int[]
		{
			Peek.count(((HdWorld) part("hdWorld")).getField()), ((Particles) part("particles")).getLive().size()
		};
	}

	/** By default snow falls in the HD look and the original engine stays empty. */
	@Test
	public void hdIsTheDefault() throws Exception
	{
		assertTrue(play(FRAME_COUNT) > 0);
		assertTrue(alive()[0] > 0);
		assertEquals(0, alive()[1]);
	}

	/** With HD off only the original engine runs. */
	@Test
	public void originalLookIsUntouched() throws Exception
	{
		settings.put("hdLook", false);
		assertTrue(play(FRAME_COUNT) > 0);
		assertEquals(0, alive()[0]);
		assertTrue(alive()[1] > 0);
	}

	/** Dust from a teleport shows in the look that's on, and only there. */
	@Test
	public void arrivalsFollowTheLook() throws Exception
	{
		settings.put("snowfall", false);
		settings.put("coldBreath", false);
		for (boolean hd : new boolean[]
		{
			true, false
		})
		{
			settings.put("hdLook", hd);
			play(2);
			assertEquals(0, alive()[0] + alive()[1]);
			spot = spot == SPOT ? SPOT + TELEPORT : SPOT;
			play(2);
			assertEquals(hd, alive()[0] > 0);
			assertEquals(!hd, alive()[1] > 0);
		}
	}

	/** With Footsteps and Footprints both off, walking leaves nothing in either look, not even rings on water. */
	@Test
	public void stepsNeedASwitch() throws Exception
	{
		settings.put("snowfall", false);
		settings.put("coldBreath", false);
		settings.put("shoreRipples", false);
		floor = Surface.Kind.WATER;
		for (boolean hd : new boolean[]
		{
			true, false
		})
		{
			settings.put("hdLook", hd);
			settings.put("footsteps", false);
			settings.put("footprints", false);
			walk();
			assertEquals("switches off", 0, play(1));
			settings.put("footprints", true);
			walk();
			assertTrue("prints on", play(1) > 0);
		}
	}

	/** Walks a tile or so away and back, so it stays in view. */
	private void walk() throws InterruptedException
	{
		for (int i = 0; i < FRAME_COUNT; i++)
		{
			spot += i < FRAME_COUNT / 2 ? STRIDE : -STRIDE;
			play(1);
		}
	}

	/** Switching clears the old look at once, both ways. */
	@Test
	public void switchingNeverMixesThem() throws Exception
	{
		play(FRAME_COUNT);
		settings.put("hdLook", false);
		play(1);
		assertEquals(0, alive()[0]);
		play(FRAME_COUNT);
		assertTrue(alive()[1] > 0);
		settings.put("hdLook", true);
		play(1);
		assertEquals(0, alive()[1]);
		play(FRAME_COUNT);
		assertTrue(alive()[0] > 0);
	}

	/** The switch is on by default and sits above everything else. */
	@Test
	public void switchComesFirst() throws ReflectiveOperationException
	{
		assertTrue(config().hdLook());
		ConfigItem hd = ImmersiveWorldConfig.class.getMethod("hdLook").getAnnotation(ConfigItem.class);
		assertEquals("hdLook", hd.keyName());
		assertTrue(hd.section().isEmpty());
		for (Method method : ImmersiveWorldConfig.class.getMethods())
		{
			ConfigItem item = method.getAnnotation(ConfigItem.class);
			if (item != null && !item.keyName().equals(hd.keyName()) && item.section().isEmpty())
			{
				assertTrue(item.keyName(), item.position() > hd.position());
			}
		}
		assertFalse("rain still starts off", config().weather());
	}
}
