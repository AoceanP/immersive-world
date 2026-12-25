# Immersive World

In the base game the ground never reacts to you. Immersive World changes that. Grass flicks up as you walk through it, sand and snow keep your footprints for a while, puddles splash and the shore ripples as you pass. The weather follows the ground too: snow drifts down over snowy ground, sand blows across deserts, pollen floats over fields, embers rise from lava and light glints on the water. Turn on Weather and drizzle and rain roll through each region, so Morytania is often damp, Karamja gets tropical downpours, the desert stays dry and the snowy north gets snow instead. And the world around you comes alive: leaves fall from trees, fires smoke and spark, fountains throw off mist, butterflies flutter over meadows, fireflies blink over swamps, and bats and fish stir in caves. Effects stay hidden behind walls, roofs, cliffs, docks and boats. Everything is drawn on your client only. Nobody else sees it, and nothing changes how the game plays.

Part of the Immersive series, with Immersive Skilling, Immersive Questing, Immersive Diaries, Immersive Drops, Immersive Hitsplats and Immersive Pets.

## HD look

**HD look** is a smoother, more detailed version of every effect. It's on by default. Turn it off at the top of the settings to bring back the original look. Every other setting works in both.

- **One wind:** slow gusts roll across the land, and everything leans with them: leaves, snow, sand, smoke, seeds, mist and rain.
- **Trees:** each tree drops its own leaf, swinging down and shuffling over the ground when a gust comes by. Pines drop needles, dusted with snow in the cold, and palms drop whole fronds. Once in a long while a pine cone, an acorn or a coconut falls and bounces.
- **Your steps:** blades of grass, low rolls of dust, boot prints with a heel, and proper splashes. When you teleport in, dust curls away from you with a ring of mist.
- **Out in the open:** near and far snowflakes, long threads of sand with a rare small whirl, dandelion seeds, butterflies that glide and land, bubbling lava, light shimmering on water, and breath that drifts away.
- **Fires and fountains:** smoke curls and leans, sparks trail behind, and firelight flickers on the ground. Water spills down a fountain's tiers and lands in the water below, and blood fountains and bloody waterfalls run red.
- **Swamps, graves and caves:** calm, low mist, fireflies with trails, ghost flames that light the ground, bats with real wings, and drips that splash.

## What the ground does

| Ground | When you walk | Marks |
|---|---|---|
| Grass | Green flecks tumble up | None |
| Sand | Grains and a soft tan puff | Footprints that fade |
| Dirt and paths | A brown dust puff and a few grains | Faint, short-lived footprints in the HD look |
| Snow | A cold powder puff | Footprints that fade |
| Stone and cobbles | A few grey bits of grit | None |
| Wood (bridges, docks, floors) | Quiet when walking, a faint puff when running | None |
| Shallow water | Droplets splash up | A ripple ring where you stepped |
| Carpet, lava and anything unknown | Nothing | None |

Running kicks up about twice as much as walking.

- **Shore ripples:** walking along the water's edge sends small ripples across the water beside you.
- **Arrival dust:** when you teleport, a ring of whatever ground you land on puffs out around you. Land in water and it ripples. Climbing stairs and ladders stays quiet.
- **Whose steps:** by default only your own steps make effects. You can turn on other players, or other players and NPCs, as well. They get smaller effects and never do shore ripples or arrivals. Other players' steps are always off in PvP areas (see Fair play).

## Ambience

The plugin looks at the ground around you every game tick and picks the weather from it.

- **Snowfall:** when about a third of the ground near you is snow, flakes drift down and sway.
- **Sand wisps:** on open sand, streaks of sand blow across the ground. Beaches don't count: with water nearby, there are no wisps.
- **Pollen:** pale motes float slowly over grassland.
- **Embers:** sparks rise and flicker over lava near you.
- **Water glints:** little crosses of light twinkle on water near you, out at sea too, including from your boat.
- **Falling ash:** near a lot of lava, grey ash drifts down.
- **Cold breath:** on snowy ground your breath puffs out in front of you every few seconds.
- **Indoor dust:** inside buildings, tiny specks of dust hang in the air, staying under the roof.

## Weather

Weather is off by default for now while it's being built out. Turn it on under Ambience.

Each part of the world has its own climate, and a new weather front rolls in every hour. Morytania and the Wilderness are often wet, Karamja and its neighbours get tropical downpours, Tirannwn has lots of drizzle, the Fremennik Province is cold and wet (with snow over snowy ground), Varlamore is warm and mostly clear, and the desert stays dry. A wet front starts as drizzle, builds to rain and eases off again. Everyone in the same region sees the same sky, because it comes from the clock rather than from chance on your computer.

- **Rain:** thin streaks of different sizes fall at a slant with the wind across everything you can see (about 32 tiles away), sweeping through in heavier sheets as it gusts. Each lands with a splash ring and, on Medium quality and up, a little crown of droplets. On water and puddles near you it makes rings instead. It never falls under a roof. Drizzle is lighter and slower.
- **Sky tint:** the sky darkens while it rains, with paler rain haze in the distance. It's lighter under a roof and always kept faint in PvP areas, so it never hides anyone, and it doesn't show in snowy places, where no rain falls. Turn it off with **Sky tint** under Ambience.
- **Wet ground:** the longer it rains, the wetter the ground gets. Puddles fill on dirt paths and stone, trees drip from their leaves and roofs drip along their edges. They carry on for a few minutes after the rain stops while everything dries. The puddles sit in the same places for everyone, on ground that's close to flat.
- **Snow:** wherever some of the ground near you is snow, it snows instead of raining, thickest when the front is at its strongest. Small piles of snow, made with the game's own models, lie on bare snowy ground, mostly beside walls, trees and rocks. They grow while it snows, sink slowly after, and flatten when you walk over them. They never cover items, and you can't click them. Turn them off with **Snow piles** under Ambience.

**Weather density** under Ambience sets how much rain and snow falls. Rain is the heaviest effect to draw, so turn this down first if it slows your game.

Weather fades in and out over about forty seconds. After a teleport you arrive in whatever weather is there. Caves, dungeons and instances stay dry.

## Living world

The plugin also looks at the objects near you every game tick: trees, dead trees, fires, fountains and fungus.

- **Falling leaves:** leaves tumble and sway down from the trees around you. Each tree drops its own colour: maples go orange and gold, willows pale green, yews dark green and magic trees a pale blue. Stumps and broken trees stay bare.
- **Haunted dead trees:** pale will-o'-wisps drift around dead and bare trees, pulsing and bobbing as they go, while a few dry grey leaves fall and cold mist hugs the roots. Bare trees the game simply calls "Tree", like the ones in the Wilderness, are spotted by their shape, so they no longer drop green leaves.
- **Fire smoke:** fires, torches and braziers send up grey smoke that grows as it rises, with sparks that flicker out. Unlit ones stay quiet, and a fireplace only smokes while its fire is burning.
- **Fountain mist:** fountains and waterfalls throw off a soft mist and a spatter of droplets. A fountain's start right on its water, and dry ones give off nothing.
- **Butterflies:** over grassland, butterflies wander in lazy curves and flap as they go.
- **Swamp life:** over swamp water, fireflies blink and low mist creeps across the surface.
- **Cave life:** underground, water drips from the ceiling and leaves a little splash ring where it lands, bats flit across now and then, cave pools come alive with fish (dark shapes circling under the surface, rings where they rise for flies, and leaps with a splash and spray; trout, salmon, perch, whiskered catfish, pale blind cave fish, and the odd big carp or glowing glowfish), cool mist hugs the floor, fungus gives off glowing green spores, and dust hangs in the light around torches.

When the screen is already busy, the living world waits, so your own footsteps always have room.

## The original look

This is how things are drawn with **HD look** off. Dust, smoke and mist are drawn as smooth, soft puffs that blend into each other with no hard edge. Sparks, fireflies, pollen and glints glow with a white-hot heart, and water glints have a soft halo. Embers cool to a deep red as they die, and smoke turns paler as it spreads. Falling leaves are shaped for their tree (pointed leaves, lobed maple leaves, thin willow leaves and yew needles), show their paler underside as they flip, and settle on the ground before fading. Butterflies have fore and hind wings. Snowflakes have soft edges, and smoke curls from side to side as it rises. On High, falling leaves and butterflies cast soft shadows on the ground, fireflies light the ground beneath them, sparks leave short glowing trails, and water glints become eight-point stars. Snowflakes, sparks, leaves, butterflies, glints, bats, drips, fish, spores and will-o'-wisps grow as you zoom in and look smaller further away, like the world around them.

## Range and quality

**Particle range** sets how far from you the weather, wildlife and scenery reach. A wider range adds more particles over the bigger area (up to the Particle quality's limit, so 200% snow is a little thinner on High, 400% about a fifth as thick, and Low thinner still), and the weather fades out softly towards the edge instead of stopping at a hard line.

**Particle quality** sets how this is drawn. Low keeps the soft puffs but skips the glowing lights and colour changes, and allows fewer particles, for slower computers. Medium adds the glowing lights, glint halos and colour changes. High adds the shadows, firefly glow on the ground, spark trails and star glints, and allows more particles at once. In the HD look, Low also skips the light that fires, lava, fungus and ghost flames throw on the ground, and High adds firefly trails and the finest details, such as the veins of a leaf.

## How it reads the ground

Each tile in the game has a floor id, a colour and sometimes a texture. Immersive World reads these the same way the game draws them:

1. **Texture first.** Water, ice, lava, wood and stone textures are known exactly.
2. **Then the floor ids.** Known floors like paths, cobbles, planks and carpet decide the ground.
3. **Then the colour.** Most natural ground is a blend of colours with no fixed id, so the colour decides between grass, sand, dirt and snow.

Readings are cached for the whole loaded area, so walking costs almost nothing. Bridges and upstairs floors read the floor you're standing on, not the one below.

## Settings

- **HD look** (on), at the top
- **Footsteps:** Footsteps, Footprints, Shore ripples, Arrival dust (all on), Whose steps (Only me)
- **Ambience:** Snowfall, Sand wisps, Pollen, Embers, Water glints, Falling ash, Cold breath, Indoor dust (all on), Weather (off by default while it's being built out), Sky tint (on, needs Weather), Weather density (100%, needs Weather), Snow piles (on, needs Weather)
- **Living world:** Falling leaves, Fire smoke, Fountain mist, Butterflies, Swamp life, Cave life, Haunted dead trees (all on)
- **Look:** Particle density (100%, from 25% to 200%), Particle range (100%, from 50% to 400%), Particle quality (High; Low, Medium or High), Footprint time (10 seconds, from 3 to 30)
- **Debug** (closed by default): Surface grid (off), Grid size (6 tiles), Show occluders (off)

## Surface grid

Turn on **Surface grid** to see what the plugin thinks each tile near you is. Every tile gets a coloured outline (green for grass, gold for sand, white for snow and so on), and an info box shows the raw data for the tile under you. If a tile is read wrong, stand on it and type `::surface sand` (or whatever it really is). The plugin answers in chat with a `Sample:` line holding the tile's data. Copying that line into an issue makes it easy to fix.

## Show occluders

If an effect shows through a wall, roof, tree or boat, turn on **Show occluders**. It outlines everything near you that can hide effects: blue when the plugin checks its real shape, orange when it uses one distance for the whole thing (boats and very detailed models). A screenshot with the outlines on, next to the leak, makes it easy to fix.

## Fair play

Immersive World only reads what the game already draws: the floor under you and around you, the objects you can see, and where you and others are standing. It never changes the ground, the scene, any player or NPC, menus or input, and it doesn't show anything you can't already see. Effects fade in and out smoothly and never flash.

In PvP areas (the Wilderness, and PvP, Deadman, high-risk, PvP Arena, Last Man Standing and Bounty worlds), other players' footsteps are always off, so they can't show where anyone went. The sky tint is kept faint, and puddles and snow piles aren't drawn, so weather never hides anyone. Your own steps, NPC steps, the rest of the weather and the living world carry on. This is automatic and has no setting.

## Credits

The tile id tables and the grass colour rule were worked out from the open tile data in [117 HD](https://github.com/117HD/RLHD), used under the BSD 2-Clause licence. No code from 117 HD is included.

## More plugins

All free on the Plugin Hub. Click a name to see it, or search for it in RuneLite's Plugin Hub.

| Plugin | What it does |
|---|---|
| [Immersive Skilling](https://runelite.net/plugin-hub/show/immersive-skilling) | Logs pile up, catches fly into a basket, ore bounces out and metal comes out red-hot, across every skill. |
| [Immersive Drops](https://runelite.net/plugin-hub/show/immersive-drops) | A celebration around you for valuable drops, pets and new collection log slots. |
| [Immersive Pets](https://runelite.net/plugin-hub/show/immersive-pets) | Your pet celebrates level ups, gasps at drops, cheers at bosses and naps when you're AFK. |
| [Immersive Diaries](https://runelite.net/plugin-hub/show/immersive-diaries) | A burst in each region's style when you finish an Achievement Diary task or tier. |
| [Immersive Questing](https://runelite.net/plugin-hub/show/immersive-questing) | A golden ceremony when you finish a quest, with your rewards floating down to you. |
| [Immersive Hitsplats](https://runelite.net/plugin-hub/show/immersive-hitsplats) | Poison bubbles, burn embers and max hit sparks around hitsplats, plus +HP and +Prayer pops. |
| [Combat & XP Tracker](https://runelite.net/plugin-hub/show/combat-xp-tracker) | Your whole combat session in one panel: kills, loot, profit, luck and Slayer. |
| [Grindset](https://runelite.net/plugin-hub/show/grindset) | XP/hr, profit per hour and time to level for every skilling method you grind. |

## Support

These plugins are free and always will be. If one has added something to your game and you'd like to say thanks, you can leave a tip on Ko-fi. Prefer crypto? Add me on Discord: `quantumcat9875`. Tips are never expected, and they don't unlock anything.

<a href="https://ko-fi.com/aoceanp"><img src="https://storage.ko-fi.com/cdn/brandasset/v2/support_me_on_kofi_dark.png" alt="Support me on Ko-fi" height="48"></a>

<a href="https://discord.com/users/138443480169971712"><img src="https://img.shields.io/badge/Discord-quantumcat9875-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Add me on Discord: quantumcat9875" height="48"></a>

## Feedback

Open an issue on GitHub. For a tile that's read wrong, include the `Sample:` chat line from `::surface`.
