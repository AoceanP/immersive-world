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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import java.awt.image.BufferedImage;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.Test;

/**
 * WHAT: Checks the source against the Plugin Hub's rules and Jagex's third-party client guidelines.
 * FUNCTION: Each test scans the plugin's code (comments removed) for patterns that must never appear, or reads the
 * listing and icons:
 * - no reflection, network, processes or file access;
 * - no input automation or menu changes, and nothing that changes players, NPCs or the ground itself;
 * - debug logging only, and Java 11 only;
 * - everything is cleaned up on shutdown, and the hub listing is valid.
 * WHY: These are the rules a hub reviewer checks by hand. Testing them on every build catches a slip before it ships.
 * PRE: None.
 * POST: Nothing changes.
 * RETURN: Not applicable.
 * THROWS: AssertionError when a check fails.
 */
public class ComplianceTest
{
	/** Where the plugin's own code lives, relative to the project. */
	private static final Path SOURCE_FOLDER = Paths.get("src/main/java/com/immersiveworld");
	/** The largest icon.png the Plugin Hub accepts, in pixels. */
	private static final int ICON_MAX_WIDTH = 48;
	private static final int ICON_MAX_HEIGHT = 72;

	/**
	 * WHAT: A source file as text.
	 * FUNCTION: Reads every byte and decodes it as UTF-8.
	 * WHY: Every test reads the code it checks.
	 * PRE: p is a file.
	 * POST: Nothing changes.
	 * RETURN: the file's text
	 * THROWS: IOException if it can't be read.
	 */
	private static String read(Path p) throws IOException
	{
		return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
	}

	/**
	 * WHAT: Every Java file in the plugin's code.
	 * FUNCTION: Lists SOURCE_FOLDER and keeps the .java files.
	 * WHY: assertNone() checks them all, so a new file can't slip past.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: the files
	 * THROWS: IOException if the folder can't be listed.
	 */
	private static List<Path> sources() throws IOException
	{
		try (Stream<Path> s = Files.list(SOURCE_FOLDER))
		{
			return s.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
		}
	}

	/**
	 * WHAT: The code of a source, with every comment removed.
	 * FUNCTION: Two regular expressions drop block comments and line comments.
	 * WHY: Comments may mention banned words to explain them; only code counts.
	 * PRE: source isn't null.
	 * POST: Nothing changes.
	 * RETURN: the code
	 * THROWS: Nothing.
	 */
	private static String code(String source)
	{
		return source.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
	}

	/**
	 * WHAT: Fails if any pattern is found in any source.
	 * FUNCTION: Checks every pattern against the code of every file, collects each match as "file: pattern", and fails
	 * with the list if it isn't empty.
	 * WHY: One helper gives every rule the same clear failure message.
	 * PRE: what names the rule; patterns are regular expressions.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: IOException if a source can't be read; AssertionError when a check fails.
	 */
	private static void assertNone(String what, String... patterns) throws IOException
	{
		List<String> found = new ArrayList<>();
		for (Path p : sources())
		{
			String c = code(read(p));
			for (String pattern : patterns)
			{
				if (Pattern.compile(pattern).matcher(c).find())
				{
					found.add(p.getFileName() + ": " + pattern);
				}
			}
		}
		assertTrue(what + ": " + found, found.isEmpty());
	}

	/**
	 * WHAT: No reflection, network, processes, threads or file access.
	 * FUNCTION: assertNone() looks for each banned class and call.
	 * WHY: The Plugin Hub refuses all of these.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: IOException if a source can't be read; AssertionError when a check fails.
	 */
	@Test
	public void noReflectionNetworkProcessesOrFiles() throws IOException
	{
		assertNone("Banned by the Plugin Hub",
			"java\\.lang\\.reflect", "getDeclared(Field|Method|Constructor)", "setAccessible", "Class\\.forName",
			"java\\.net\\.", "HttpURLConnection", "OkHttpClient", "Runtime\\.getRuntime", "ProcessBuilder",
			"System\\.exit", "java\\.io\\.File\\b", "Files\\.(write|newOutputStream|delete)", "new Thread\\(",
			"Unsafe", "JNI", "loadLibrary");
	}

	/**
	 * WHAT: No input automation, menu changes, camera control or hidden widgets.
	 * FUNCTION: assertNone() looks for robots, fake events, menu calls, camera setters and widget changes.
	 * WHY: Jagex's guidelines allow visual changes only, never ones that play or click for you.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: IOException if a source can't be read; AssertionError when a check fails.
	 */
	@Test
	public void noInputAutomationOrMenuChanges() throws IOException
	{
		// Jagex's guidelines: nothing that clicks, types or changes menus for you.
		assertNone("Not a visual change",
			"java\\.awt\\.Robot", "dispatchEvent", "KeyEvent", "MenuEntry", "createMenuEntry", "menuAction",
			"MenuOptionClicked", "setMenuEntries", "invokeMenuAction", "setCameraYaw", "setCameraPitch",
			"client\\.set(Var|Skill|Selected)", "getWidget\\(.*\\)\\.set", "setHidden");
	}

	/**
	 * WHAT: Players and NPCs are never animated or changed.
	 * FUNCTION: assertNone() looks for the calls that animate or change actors.
	 * WHY: The plugin reads where people stand, to put footsteps under them, but never changes anyone.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: IOException if a source can't be read; AssertionError when a check fails.
	 */
	@Test
	public void neverChangesOtherPlayersOrNpcs() throws IOException
	{
		// Actors are only ever read; every effect is drawn by the plugin's own overlay.
		assertNone("Players and NPCs are only read, never changed",
			"getPlayers\\(\\)", "getNpcs\\(\\)", "\\.setAnimation\\(", "\\.setPoseAnimation", "\\.setSpotAnim",
			"\\.setOverheadText", "setModelOverride");
	}

	/**
	 * WHAT: The plugin never repaints or changes the ground or scene.
	 * FUNCTION: assertNone() looks for the setters on tiles, tile paints and tile models.
	 * WHY: Every effect is drawn on top by the plugin's own overlay; the game's own ground is only read.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: IOException if a source can't be read; AssertionError when a check fails.
	 */
	@Test
	public void neverChangesTheGround() throws IOException
	{
		assertNone("The ground is only read", "\\.setSceneTile(Paint|Model)\\(", "\\.set(Sw|Se|Nw|Ne)Color\\(",
			"\\.setTexture\\(", "\\.setTileHeights", "\\.setSkybox", "setDrawDistance");
	}

	/**
	 * WHAT: Logging is at debug level only, with nothing printed.
	 * FUNCTION: assertNone() looks for info, warn and error logs on any logger (log or LOG, ignoring case),
	 * System.out, System.err and printStackTrace.
	 * WHY: The Plugin Hub asks plugins not to fill people's logs.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: IOException if a source can't be read; AssertionError when a check fails.
	 */
	@Test
	public void loggingIsDebugOnly() throws IOException
	{
		assertNone("Hub plugins log at debug level only", "(?i)\\blog\\.(info|warn|error)\\(", "System\\.out",
			"System\\.err", "printStackTrace");
	}

	/**
	 * WHAT: The code uses nothing newer than Java 11.
	 * FUNCTION: assertNone() looks for records, text blocks, arrow switches, pattern matching, toList(),
	 * sealed and permits.
	 * WHY: The Plugin Hub builds with Java 11, so newer syntax would fail there even though it builds here.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: IOException if a source can't be read; AssertionError when a check fails.
	 */
	@Test
	public void java11Only() throws IOException
	{
		// The hub builds with Java 11.
		assertNone("Needs a newer Java than 11", "\\brecord\\s+\\w+\\s*\\(", "\"\"\"", "case [^:\\n]*->",
			"instanceof \\w+ \\w+\\s*[)&|]", "\\.toList\\(\\)", "sealed ", "permits ");
	}

	/**
	 * WHAT: Turning the plugin off removes its overlays and clears every effect and cache.
	 * FUNCTION: Reads the body of shutDown() and checks each clean-up call is there, and that resetAll() clears the
	 * ground cache, the overlay, the walkers, the ambience, the scenery and the caves.
	 * WHY: Turning a plugin off must leave nothing behind.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: IOException if a source can't be read; AssertionError when a check fails.
	 */
	@Test
	public void everythingIsCleanedUpOnShutdown() throws IOException
	{
		String plugin = code(read(SOURCE_FOLDER.resolve("ImmersiveWorldPlugin.java")));
		int start = plugin.indexOf("protected void shutDown()");
		String body = plugin.substring(start, plugin.indexOf("private void resetAll(", start));
		String[] overlays =
		{
			"worldOverlay", "gridOverlay", "infoOverlay"
		};
		for (String overlay : overlays)
		{
			assertTrue(overlay + " removed", body.contains("overlayManager.remove(" + overlay + ")"));
		}
		assertTrue("Everything cleared", body.contains("resetAll(false)"));
		assertTrue("Snow piles cleared on the client thread",
			body.contains("clientThread.invokeLater(() -> safely(\"shutDown\", snowPiles::clear))"));
		int reset = plugin.indexOf("private void resetAll(");
		String clears = plugin.substring(reset, plugin.indexOf("private static void safely(", reset));
		String[] calls =
		{
			"ground.reset()", "worldOverlay.clear()", "footsteps.reset(", "ambience.clear()",
			"scenery.clear()", "caves.clear()"
		};
		for (String call : calls)
		{
			assertTrue(call + " in resetAll()", clears.contains(call));
		}
	}

	/**
	 * WHAT: The hub listing, descriptor, icons and version all agree.
	 * FUNCTION: Loads runelite-plugin.properties and checks the name, author, class, description, descriptor name, icon
	 * size, and that build.gradle's version matches the listing's.
	 * WHY: A mismatch here is the most common reason a hub PR is sent back.
	 * PRE: None.
	 * POST: Nothing changes.
	 * RETURN: Nothing.
	 * THROWS: IOException if a source can't be read; AssertionError when a check fails.
	 */
	@Test
	public void pluginListingIsValid() throws IOException
	{
		Properties p = new Properties();
		try (InputStreamReader in = new InputStreamReader(new FileInputStream("runelite-plugin.properties"),
			StandardCharsets.UTF_8))
		{
			p.load(in);
		}
		assertEquals("Immersive World", p.getProperty("displayName"));
		assertEquals("AoceanP", p.getProperty("author"));
		assertEquals("com.immersiveworld.ImmersiveWorldPlugin", p.getProperty("plugins"));
		assertNotNull(p.getProperty("description"));
		assertTrue(Files.exists(SOURCE_FOLDER.resolve("ImmersiveWorldPlugin.java")));
		String plugin = read(SOURCE_FOLDER.resolve("ImmersiveWorldPlugin.java"));
		assertTrue("Descriptor name matches the listing", plugin.contains("name = \"Immersive World\""));
		BufferedImage icon = ImageIO.read(Paths.get("icon.png").toFile());
		assertNotNull("icon.png", icon);
		assertTrue("Hub icons are at most 48x72",
			icon.getWidth() <= ICON_MAX_WIDTH && icon.getHeight() <= ICON_MAX_HEIGHT);
		assertTrue("build.gradle's version matches the listing",
			read(Paths.get("build.gradle")).contains("version = '" + p.getProperty("version") + "'"));
	}
}
