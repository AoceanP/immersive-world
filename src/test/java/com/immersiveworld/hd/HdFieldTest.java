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
package com.immersiveworld.hd;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.immersiveworld.kit.paint.Ramp;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** Checks the HD look's engine: its limits, its wind, its rates and that one broken thing can't stop the rest. */
public class HdFieldTest
{
	private static final long DICE_SEED = 7;
	private static final double FRAME_SECONDS = 0.05;
	private static final double EXACT_MATCH = 1e-9;
	/** Where the tests happen. */
	private static final double SPOT = 6400;
	private static final int FIELD_LIMIT = 50;
	/** The side of the test picture, in pixels; SPOT is in its middle. */
	private static final int PICTURE_SIDE = 1000;

	/** A thing that does nothing, or breaks each time it moves. */
	private static class Stone extends Bit
	{
		private final boolean broken;
		private int moves;

		/** A stone that lives this long. */
		private Stone(HdField field, double seconds, boolean broken)
		{
			super(field, SPOT, SPOT, 0);
			life = seconds;
			this.broken = broken;
		}

		/** Counts its moves, or breaks on purpose. */
		@Override
		void move(HdField field, double dt)
		{
			moves++;
			if (broken)
			{
				throw new IllegalStateException("broken on purpose");
			}
		}
	}

	/** Sees everything from straight above, one pixel to a unit, except what's told to hide. */
	private static final class Above implements Eye
	{
		private boolean hiding;
		/** Hides everything lower than this. */
		private double wallTop;

		/** Straight down: right is east and up is north. */
		@Override
		public boolean see(double x, double y, double z, Seen seen)
		{
			seen.set(x - SPOT + PICTURE_SIDE / 2.0, SPOT - y + PICTURE_SIDE / 2.0 - z, 1000 - z, 1);
			return true;
		}

		/** Hides everything, or only what is low. */
		@Override
		public boolean hides(double x, double y, double z, Seen seen)
		{
			return hiding || z < wallTop;
		}
	}

	/** An empty field with the usual limit. */
	private static HdField field()
	{
		HdField field = new HdField(DICE_SEED);
		field.setLimit(FIELD_LIMIT);
		return field;
	}

	/** How many pixels have anything on them once the field is drawn. */
	private static int drawn(HdField field, Above eye)
	{
		return drawn(field, eye, true, true);
	}

	/** The same at a quality: lit from Medium up, detailed only on High. */
	private static int drawn(HdField field, Above eye, boolean lit, boolean detailed)
	{
		int count = 0;
		for (int argb : picture(field, eye, lit, detailed))
		{
			count += argb >>> 24 > 0 ? 1 : 0;
		}
		return count;
	}

	/** The pixels of a picture of a field. */
	private static int[] picture(HdField field, Above eye, boolean lit, boolean detailed)
	{
		BufferedImage image = new BufferedImage(PICTURE_SIDE, PICTURE_SIDE, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		HdCanvas canvas = new HdCanvas(eye);
		canvas.begin(g, lit, detailed, SPOT, SPOT, 0);
		field.draw(canvas, Runnable::run);
		g.dispose();
		return image.getRGB(0, 0, PICTURE_SIDE, PICTURE_SIDE, null, 0, PICTURE_SIDE);
	}

	/** Whether what's drawn is more red than blue. */
	private static boolean isRed(HdField field, boolean lit)
	{
		int more = 0;
		for (int argb : picture(field, new Above(), lit, false))
		{
			more += argb >>> 24 == 0 ? 0 : (argb >> 16 & 0xFF) - (argb & 0xFF);
		}
		assertNotEquals("something is drawn", 0, more);
		return more > 0;
	}

	/** Never more alive than the limit, and prints have their own. */
	@Test
	public void staysWithinItsLimits()
	{
		HdField field = field();
		for (int i = 0; i < FIELD_LIMIT * 2; i++)
		{
			assertEquals(i < FIELD_LIMIT, field.add(new Stone(field, 1, false)));
		}
		assertEquals(FIELD_LIMIT, field.size());
		assertEquals(0, field.roomIn(1));
		assertTrue(field.roomIn(0.5) < 0);
		for (int i = 0; i < HdField.MAX_PRINTS * 2; i++)
		{
			Steps.foot(field, Steps.Ground.SNOW, SPOT + i, SPOT, 0, false, 1, 10, false);
		}
		assertEquals(HdField.MAX_PRINTS, field.getPrints().size());
		assertEquals("the oldest prints went first", SPOT + HdField.MAX_PRINTS * 2 - 1, field.getPrints().getLast().x,
			30);
	}

	/** Things go when their time is up, and so do prints. */
	@Test
	public void thingsEnd()
	{
		HdField field = field();
		field.add(new Stone(field, 0.2, false));
		Steps.foot(field, Steps.Ground.SAND, SPOT, SPOT, 0, false, 1, 0.3, false);
		assertFalse(field.isEmpty());
		for (int i = 0; i < 10; i++)
		{
			field.update(FRAME_SECONDS);
		}
		assertTrue(field.isEmpty());
	}

	/** A thing or an action that breaks is dropped, and the rest carry on in the next frame. */
	@Test
	public void brokenThingsAreDropped()
	{
		HdField field = field();
		Stone broken = new Stone(field, 10, true);
		Stone fine = new Stone(field, 10, false);
		field.add(broken);
		field.add(fine);
		assertTrue(breaks(field));
		assertFalse("it broke only once", breaks(field));
		assertEquals(1, broken.moves);
		assertEquals(1, fine.moves);
		assertEquals(1, field.size());
		field.after(0, () ->
		{
			throw new IllegalStateException("broken on purpose");
		});
		assertTrue(breaks(field));
		assertFalse(breaks(field));
	}

	/** Whether an update throws. */
	private static boolean breaks(HdField field)
	{
		try
		{
			field.update(FRAME_SECONDS);
			return false;
		}
		catch (IllegalStateException e)
		{
			return true;
		}
	}

	/** Something queued happens later, once, with the edge it was queued with. */
	@Test
	public void laterMeansLater()
	{
		HdField field = field();
		field.setEdge(300, true);
		field.after(0.12, () -> field.add(new Stone(field, 1, false)));
		field.setEdge(0, false);
		field.update(FRAME_SECONDS);
		field.update(FRAME_SECONDS);
		assertEquals(0, field.size());
		field.update(FRAME_SECONDS);
		assertEquals(1, field.size());
		assertEquals(300, field.getBits().get(0).edge, 0);
		assertTrue(field.getBits().get(0).round);
		field.update(FRAME_SECONDS);
		assertEquals(1, field.size());
	}

	/** Clearing forgets everything, also what was still to come. */
	@Test
	public void clearForgetsEverything()
	{
		HdField field = field();
		field.add(new Stone(field, 10, false));
		Steps.foot(field, Steps.Ground.SNOW, SPOT, SPOT, 0, false, 1, 10, false);
		field.after(FRAME_SECONDS, () -> field.add(new Stone(field, 10, false)));
		field.clear();
		assertTrue(field.isEmpty());
		field.update(FRAME_SECONDS);
		field.update(FRAME_SECONDS);
		assertTrue(field.isEmpty());
	}

	/** A long freeze moves everything by one short step, and a clock going backwards by none. */
	@Test
	public void freezesDontFlingThings()
	{
		HdField field = field();
		Stone stone = new Stone(field, 100, false);
		field.add(stone);
		field.update(30);
		assertEquals(HdField.MAX_STEP, stone.age, EXACT_MATCH);
		field.update(-1);
		field.update(Double.NaN);
		assertEquals(HdField.MAX_STEP, stone.age, EXACT_MATCH);
	}

	/** Gusts stay between the calm and full strength, reach both, and roll across the land. */
	@Test
	public void windComesInRollingGusts()
	{
		Wind wind = new Wind();
		double least = 1;
		double most = 0;
		double apart = 0;
		double before = wind.gust(SPOT, SPOT);
		for (int i = 0; i < 400; i++)
		{
			wind.blow(FRAME_SECONDS);
			double here = wind.gust(SPOT, SPOT);
			assertTrue("no sudden jumps", Math.abs(here - before) < 0.1);
			before = here;
			least = Math.min(least, here);
			most = Math.max(most, here);
			apart = Math.max(apart, Math.abs(here - wind.gust(SPOT + 400, SPOT)));
			assertTrue(wind.blown(SPOT, SPOT) <= Wind.MOST_BLOWN);
		}
		assertEquals(Wind.CALM_SHARE, least, 0.01);
		assertEquals(1, most, 0.01);
		assertTrue("near and far lean at different times", apart > 0.3);
		assertEquals(1, Math.hypot(wind.alongX(), wind.alongY()), EXACT_MATCH);
	}

	/** On average the wind brings about as much as usual, so gusts don't change how busy a place is. */
	@Test
	public void gustsAverageOut()
	{
		Wind wind = new Wind();
		double total = 0;
		int frames = 20_000;
		for (int i = 0; i < frames; i++)
		{
			wind.blow(FRAME_SECONDS);
			total += wind.blown(SPOT, SPOT);
		}
		assertEquals(1, total / frames, 0.1);
	}

	/** A rate adds the right number over time, never a flood, and nothing builds up while it's off. */
	@Test
	public void ratesAddUp()
	{
		Rate rate = new Rate();
		int total = 0;
		for (int i = 0; i < 200; i++)
		{
			total += rate.count(true, 6, FRAME_SECONDS, 3);
		}
		assertEquals(60, total, 1);
		assertEquals("a burst is capped", 3, rate.count(true, 10_000, FRAME_SECONDS, 3));
		rate.count(false, 10_000, FRAME_SECONDS, 3);
		assertEquals("nothing was saved up", 0, rate.count(true, 1, FRAME_SECONDS, 3));
		assertEquals(0, rate.count(true, Double.NaN, FRAME_SECONDS, 3));
		assertEquals(0, rate.count(true, 5, -1, 3));
		rate.count(true, 19, FRAME_SECONDS, 3);
		rate.clear();
		assertEquals(0, rate.count(true, 1, FRAME_SECONDS, 3));
	}

	/** Nothing behind a wall is drawn, on the ground or above it. */
	@Test
	public void wallsHideEverything()
	{
		HdField field = field();
		Above eye = new Above();
		Steps.foot(field, Steps.Ground.SNOW, SPOT, SPOT, 0, true, 1, 10, true);
		Places.pollen(field, SPOT, SPOT);
		Places.ghost(field, SPOT, SPOT, 200);
		new Lamps().keep(field, SPOT, SPOT, 195, 1, 1);
		for (int i = 0; i < 4; i++)
		{
			field.update(FRAME_SECONDS);
		}
		assertTrue(drawn(field, eye) > 0);
		eye.hiding = true;
		assertEquals(0, drawn(field, eye));
	}

	/** Low leaves out light on the ground, and only High draws shadows, as the Particle quality setting says. */
	@Test
	public void qualityDecidesWhatIsDrawn()
	{
		Above eye = new Above();
		HdField field = field();
		field.add(new Rings.Pool(field, SPOT, SPOT, 60, 0xFFFFFF, 1, 1));
		field.update(FRAME_SECONDS);
		assertEquals("light on Low", 0, drawn(field, eye, false, false));
		assertTrue("light on Medium", drawn(field, eye, true, false) > 0);
		field.clear();
		Bit shade = new Stone(field, 1, false)
		{
			/** Always marks the ground. */
			@Override
			boolean marksGround(HdCanvas canvas)
			{
				return true;
			}

			/** Only a shadow. */
			@Override
			void drawGround(HdCanvas canvas)
			{
				canvas.shadow(SPOT, SPOT, 60, 1);
			}
		};
		field.add(shade);
		assertEquals("shadow on Medium", 0, drawn(field, eye, true, false));
		assertTrue("shadow on High", drawn(field, eye, true, true) > 0);
	}

	/** Smoke changes colour as it cools, except on Low, which keeps one plain colour. */
	@Test
	public void smokeKeepsOneColourOnLow()
	{
		HdField field = field();
		Fires.Smoke smoke = new Fires.Smoke(field, SPOT, SPOT, 0, 40, 40, 0x0000FF, 1);
		smoke.ramp = new Ramp(0xFF0000);
		smoke.life = 2;
		field.add(smoke);
		for (int i = 0; i < 20; i++)
		{
			field.update(FRAME_SECONDS);
		}
		assertFalse("the plain colour on Low", isRed(field, false));
		assertTrue("the changing one on Medium", isRed(field, true));
	}

	/** Bubbles pop once, however slow the frames are. */
	@Test
	public void bubblesAlwaysPop()
	{
		for (double frame : new double[]
		{
			0.01, FRAME_SECONDS, HdField.MAX_STEP
		})
		{
			HdField field = field();
			int[] pops = new int[1];
			for (int i = 0; i < 20; i++)
			{
				field.add(new Waters.Bubble(field, SPOT, SPOT, 5, 0.5 + i * 0.013, 0xFFFFFF, () -> pops[0]++));
			}
			for (double time = 0; time < 2; time += frame)
			{
				field.update(frame);
			}
			assertEquals(20, pops[0]);
			assertEquals(0, field.size());
		}
	}

	/** A flame that peeks over a wall doesn't light the wall: its glow goes when the ground before it is hidden. */
	@Test
	public void lightStaysOffWalls()
	{
		Above eye = new Above();
		HdField field = field();
		Rings.Pool light = new Rings.Pool(field, SPOT, SPOT, 60, 0xFFFFFF, 1, 4);
		light.source = 90;
		field.add(light);
		for (int i = 0; i < 20; i++)
		{
			field.update(FRAME_SECONDS);
		}
		assertTrue("in the open", drawn(field, eye) > 0);
		eye.wallTop = 50;
		for (int i = 0; i < 10; i++)
		{
			drawn(field, eye);
			field.update(FRAME_SECONDS);
		}
		assertEquals("behind a wall", 0, drawn(field, eye));
		eye.wallTop = 0;
		for (int i = 0; i < 10; i++)
		{
			drawn(field, eye);
			field.update(FRAME_SECONDS);
		}
		assertTrue("in the open again", drawn(field, eye) > 0);
	}

	/** Things fade out before their edge, whether that's a square or a circle, and are gone past it. */
	@Test
	public void thingsFadeAtTheEdge()
	{
		HdField field = field();
		Above eye = new Above();
		field.setEdge(100, true);
		Places.rain(field, SPOT + 80, SPOT + 80, 60, 100, 0, 0xFFFFFF, false);
		field.setEdge(0, false);
		assertEquals("past the circle", 0, drawn(field, eye));
		field.clear();
		field.setEdge(100, false);
		Places.rain(field, SPOT + 80, SPOT + 80, 60, 100, 0, 0xFFFFFF, false);
		field.setEdge(0, false);
		assertNotEquals("but within the square", 0, drawn(field, eye));
	}

	/** Every fire has one light, which stays on while it's kept lit, flickers, and fades when it isn't. */
	@Test
	public void eachFireHasOneLight()
	{
		HdField field = field();
		Lamps lamps = new Lamps();
		double least = 1;
		double most = 0;
		for (int i = 0; i < 200; i++)
		{
			for (int fire = 0; fire < 5; fire++)
			{
				lamps.keep(field, SPOT + fire * 128, SPOT, 195, 1, 1);
			}
			field.update(FRAME_SECONDS);
			assertEquals(5, field.size());
			if (i > 40)
			{
				double shown = ((Lamps.Lamp) field.getBits().get(0)).shown();
				least = Math.min(least, shown);
				most = Math.max(most, shown);
			}
		}
		assertTrue("it flickers but never goes dark", least > 0.15 && most < 0.36 && most > least * 1.2);
		for (int i = 0; i < 20; i++)
		{
			lamps.keep(field, SPOT, SPOT, 195, 1, 1);
			field.update(FRAME_SECONDS);
		}
		assertEquals("only the fire that's still there", 1, field.size());
		field.clear();
		lamps.clear();
		lamps.keep(field, SPOT, SPOT, 195, 1, 1);
		assertEquals(1, field.size());
	}

	/** Every recipe adds something that lives, moves, draws and ends, with nothing left behind. */
	@Test
	public void everyRecipePlaysOut()
	{
		List<Runnable> recipes = new ArrayList<>();
		HdField field = new HdField(DICE_SEED);
		field.setLimit(500);
		recipes.add(() -> Places.snow(field, SPOT, SPOT));
		recipes.add(() -> Places.snowDrift(field, SPOT, SPOT));
		recipes.add(() -> Places.sand(field, SPOT, SPOT));
		recipes.add(() -> Places.sandDust(field, SPOT, SPOT));
		recipes.add(() -> Places.whirl(field, SPOT, SPOT));
		recipes.add(() -> Places.pollen(field, SPOT, SPOT));
		recipes.add(() -> Places.roomDust(field, SPOT, SPOT));
		recipes.add(() -> Places.torchDust(field, SPOT, SPOT, 180));
		recipes.add(() -> Places.spore(field, SPOT, SPOT, 80));
		recipes.add(() -> Places.seed(field, SPOT, SPOT));
		recipes.add(() -> Places.butterfly(field, SPOT, SPOT));
		recipes.add(() -> Places.lavaEmber(field, SPOT, SPOT));
		recipes.add(() -> Places.lavaGlow(field, SPOT, SPOT));
		recipes.add(() -> Places.lavaBubble(field, SPOT, SPOT));
		recipes.add(() -> Places.ash(field, SPOT, SPOT));
		recipes.add(() -> Places.shimmer(field, SPOT, SPOT));
		recipes.add(() -> Places.glint(field, SPOT, SPOT, 2));
		recipes.add(() -> Places.ripple(field, SPOT, SPOT));
		recipes.add(() -> Places.waterMist(field, SPOT, SPOT));
		recipes.add(() -> Places.swampMist(field, SPOT, SPOT));
		recipes.add(() -> Places.caveMist(field, SPOT, SPOT));
		recipes.add(() -> Places.rainMist(field, SPOT, SPOT));
		recipes.add(() -> Places.graveMist(field, SPOT, SPOT));
		recipes.add(() -> Places.firefly(field, SPOT, SPOT));
		recipes.add(() -> Places.swampBubble(field, SPOT, SPOT));
		recipes.add(() -> Places.breath(field, SPOT, SPOT, 160, 1, 1));
		recipes.add(() -> Places.drip(field, SPOT, SPOT, 300, 0xFFFFFF));
		recipes.add(() -> Places.ghost(field, SPOT, SPOT, 200));
		recipes.add(() -> new Lamps().keep(field, SPOT, SPOT, 195, 1, 1));
		recipes.add(() -> Places.fireSmoke(field, SPOT, SPOT, 195, 0.6, 1));
		recipes.add(() -> Places.fireSpark(field, SPOT, SPOT, 195, 0.6, 1));
		recipes.add(() -> Places.fireHaze(field, SPOT, SPOT, 195, 0.6, 1));
		recipes.add(() -> Places.spray(field, SPOT, SPOT, 85, true));
		double[] fall =
		{
			30, 0, 350, 55, 0, 215
		};
		recipes.add(() -> Places.spill(field, SPOT, SPOT, fall, true));
		recipes.add(() -> Places.spill(field, SPOT, SPOT, fall, false));
		recipes.add(() -> Places.fungusGlow(field, SPOT, SPOT, 80));
		recipes.add(() -> Places.bats(field, SPOT, SPOT, 1));
		recipes.add(() -> Places.leap(field, SPOT, SPOT, 1, 6, (pen, size, age, phase, alpha) -> pen.fillRect(0, 0, 4,
			4)));
		recipes.add(() -> Places.rise(field, SPOT, SPOT));
		recipes.add(() -> Places.rain(field, SPOT, SPOT, 200, 900, 1, 0xFFFFFF, true));
		recipes.add(() -> Places.rain(field, SPOT, SPOT, 200, 900, 1, 0xFFFFFF, false));
		for (TreeLook look : TreeLook.values())
		{
			recipes.add(() -> Places.tree(field, look, SPOT, SPOT, 300, 100));
			if (look.nut() != null)
			{
				recipes.add(() -> Places.nut(field, look, SPOT, SPOT, 300, 100));
			}
		}
		for (Steps.Ground ground : Steps.Ground.values())
		{
			recipes.add(() -> Steps.arrive(field, ground, SPOT, SPOT, 1));
			recipes.add(() -> Steps.foot(field, ground, SPOT, SPOT, 1, true, 1, 3, true));
		}
		recipes.add(() -> Steps.shore(field, SPOT, SPOT));
		for (int i = 0; i < recipes.size(); i++)
		{
			playsOut("recipe " + i, field, recipes.get(i));
		}
	}

	/** Runs one recipe until nothing is left, drawing it now and then. */
	private static void playsOut(String name, HdField field, Runnable recipe)
	{
		field.clear();
		recipe.run();
		Above eye = new Above();
		int pixels = 0;
		int frames = 0;
		while ((!field.isEmpty() || frames < 10) && frames < 1500)
		{
			field.update(FRAME_SECONDS);
			for (Bit bit : field.getBits())
			{
				assertTrue(name, Double.isFinite(bit.x + bit.y + bit.z + bit.size + bit.alpha + bit.spin));
				assertTrue(name + " stays in reach", Math.hypot(bit.x - SPOT, bit.y - SPOT) < 1600);
			}
			if (frames % 5 == 0)
			{
				pixels += drawn(field, eye);
			}
			frames++;
		}
		assertTrue(name + " ends", field.isEmpty());
		assertTrue(name + " shows", pixels > 0);
	}
}
