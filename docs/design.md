# Immersive World: design

The ground reacts as you move, and the weather follows the ground. Visual only: the plugin reads the floor that
the game already draws and paints effects over the scene. It never changes the scene, actors, menus or input.

## Scope of 1.0.0

| Feature (config name) | Trigger | Effect |
|---|---|---|
| Footsteps | Every 72 local units walked (about two steps a tile) | Per ground: grass flecks, sand grains and dust, dirt dust and grains, snow powder, stone grit, splashes; wood only when running |
| Footprints | A step on snow or sand | An oval print beside the foot that holds, then fades over Footprint time |
| Shore ripples | Your step on land next to water | Half the time, a ripple just inside the nearest water tile |
| Arrival dust | A jump of 3 tiles or more, or the first spot after a load; not within 4 ticks of a floor change within 5 tiles or a ladder animation | A ring of the ground's dust and bits; water ripples twice |
| Whose steps | Other players, or players and NPCs, within 12 tiles | Their steps at 60% size, without arrivals or shore ripples |
| Snowfall | 35% or more of nearby ground is snow | Flakes fall and sway |
| Sand wisps | 50% or more sand, and no water nearby | Streaks blow across the ground |
| Pollen | 55% or more grass | Slow pale motes with a bright core |
| Embers | Lava tiles nearby | Flickering sparks rise, more with more lava (capped) |
| Water glints | Water tiles nearby, Sailing seas included; centred on your boat while sailing | Cross twinkles on random water tiles (capped) |
| Falling ash | 8 or more lava tiles nearby | Grey ash drifts down |
| Cold breath | Snowfall conditions | Every few seconds, puffs from your mouth in the way you face |
| Indoor dust | 45% or more of nearby tiles are wood or unknown floor, and roofed tiles within 6 | Tiny pale specks hang over the roofed tiles |
| Falling leaves | Trees within 10 tiles | Leaves shaped and coloured per tree (lobed maple, thin willow, yew needles) tumble, sway and flip to a paler underside, then lie on the ground for 3 seconds; stumps and patches skipped |
| Haunted dead trees (1.7.0) | Trees named "Dead tree" or "Dying tree" within 10 tiles | Will-o'-wisps (pale green or blue, pulsing and bobbing) wander round the trunk, dry grey leaves fall, cold mist hugs the roots |
| Fire smoke | Fires, torches and braziers within 10 tiles | Rising grey smoke that grows, and sparks; unlit ones skipped |
| Fountain mist | Fountains and waterfalls within 10 tiles | Soft mist and a few droplets, on the water in a fountain's model |
| Butterflies | 55% or more grass | Wanderers that snake about and flap |
| Swamp life | Swamp water (texture 25) nearby | Blinking fireflies and low creeping mist |
| Cave life | Underground: world y 9000 or more | Drips with splash rings, bats, fish in pools, floor mist; spores from fungus and dust in torch light |
| Surface grid | Debug switch | Outlines each nearby tile in its ground colour; a box with the raw data under you |
| Show occluders | Debug switch | Outlines what can hide effects: blue by real surface, orange by one distance |

## Look (1.1.0)

| Particle quality | Particle limit | What it draws |
|---|---|---|
| Low | 300 | Soft puffs for everything (no white-hot lights or halos); fixed colours |
| Medium | 600 | Soft puffs and white-hot lights from `Glow`'s baked pictures; glint halos; embers cool to red and smoke pales with age |
| High (default) | 900 | Medium plus shadows under leaves and butterflies, fireflies lighting the ground, short trails behind sparks, and eight-point star glints |

`Glow` bakes a 64-pixel picture per colour with a bell-shaped falloff (no hard rim) and stretches it over each
particle (nearest-pixel scaling, which is quickest), instead of building a radial gradient for every particle every
frame, so every quality uses it.

## Lens and range (1.3.0; fish 1.5.0 and 1.6.0)

At every quality, things tuned in pixels (flakes, sparks, grains, leaves, butterflies, fireflies, motes, glints, bats,
drips, spores, fish, swimmers, rises, will-o'-wisps and their shadows) are scaled by how many pixels a local unit covers where they
are. The overlay projects a second point one tile to the side, along the camera's turn so it only moves across the
screen, through the game's own projection, so the measure follows the zoom, the distance and GPU or CPU drawing alike.
0.35 pixels per unit draws them as tuned; the scale is kept between 0.6 and 1.8. Puffs are already sized in local units,
and sand wisps are drawn between two projected points, so they're left alone.

**Particle range** (50% to 400% since 1.8.1, key `particleRange`) scales the ambience survey (7 tiles), the spawn
square (6 tiles), the scenery survey (10 tiles) and, by the area, every rate cap, the scenery spot cap and the
per-frame cap, so a wider range is about as full until the ambient share (70% of the quality's limit) is reached. 200%
snow wants about 800 flakes, so High (630) is a little thinner and Low thinner still. Indoor dust keeps its rate,
since it comes from the roofed tiles found, not the square. Flakes, wisps, motes and butterflies fade out over the
last 20% of the spawn square, which leaves default weather slightly fainter at its rim than 1.2.0. The camera's yaw is
14-bit (16384 to a turn, `Perspective.UNIT14`), unlike your 11-bit orientation. **Particle density** is the old Effect
size; its key stays `effectSize` so saved settings carry over.

## Caves (1.4.0; fish 1.5.0 and 1.6.0)

The game keeps nearly every dungeon, mine and cave on an underground copy of the map, 6400 tiles north of the
surface, so `Caves.isUnderground(int)` is one rule: world y 9000 or more (from `WorldPoint.fromLocalInstance`, so
instances count by their template). Places the game keeps elsewhere, such as the God Wars Dungeon and the Motherlode
Mine, are not counted. Cave floors look like any other stone or dirt, so the ground can't tell a cave on its own.

Underground, with Cave life on, `Caves` spawns over the ambience's spawn area and range: drips (6 a second) fall at
650 units a second from ceiling height and rest 0.7 s on the ground for a splash ring (`Particles.rests()`, like
leaves); a bat (about one every 8 s) starts near the edge and wanders across; cool mist puffs hug the floor.
Fish only live in pools the ambience survey found (once a tick, with Cave life on): only water tiles whose four
neighbours are water too. Three things happen there, each placed from where it started every frame (not moved by
speed), so none can drift onto rock:
- leaps (`Particles.leap()`, 0.05 a second for each pool tile, at most 0.25): start and land 35 units either side
  of a pool tile's middle; a leap takes 0.7 s and goes 70 units across and 55 up, with a ring (0.6 s) and spray at
  each end and droplets trailing off the fish;
- swimmers (`Particles.swim()`, 0.03 a second for each pool tile, at most 0.3, each lasting 10 to 16 s): dark fish
  shapes circling 40 units (give or take 12) round a pool tile's middle, which keeps them inside that tile (52 units
  at most, under half a tile), tails swinging;
- rises (0.05 a second for each pool tile, at most 0.4): two spreading rings within 50 units of a pool tile's
  middle, where a fish took a fly.
Pool tiles past the spawn area's edge are skipped, as they would be faded out. Each fish is one of
`Caves.FishSpecies` (trout, salmon, perch, blind cave fish, glowfish, catfish, carp), picked by weight, so glowfish
and carp are rare; the species rides on the particle's `variant` and sets its colours, markings (spots, glowing
spots, bars, whiskers or big scales), eyes, depth and size.
`Scenery` adds glowing `SPORE` specks from objects named fungus, fungi, mushroom or toadstool, and warm specks of
dust around its fires and torches. Drips, bats, fish, swimmers and rises fade at the range's edge like the weather.

## Weather (1.8.0)

`Weather.Region` boxes give each part of the surface a `Climate` (first match wins; elsewhere below y 4160 is
temperate; other realms have none). A front lasts an hour of the wall clock (offset 97 s per region) in six 600 s
spells. The front number and the region's place go through the SplitMix64 finaliser to fractions that pick, by the
climate's weights, whether the front is wet and its peak (drizzle or rain); its spells follow 1, 2, 2, 2, 2, 1,
capped at the peak, so every client agrees with no network. Off, underground, in an instance or over snowy ground,
it's dry. Skies fade out then in over 40 s each, and snap after a reset. Drizzle drops 220 and rain 600 a second per
square range unit (times density, strength and a gust), evenly within 1.4 times the spawn area, thinning from halfway,
never on a roofed tile, as a `RAIN` streak and then a splash ring that rests 0.3 s. Weather stops at 55% of the limit.

1.8.1: Weather is off by default. While it rains, the overlay looks out in two-tile rings along 24 directions for the
last ring with ground on screen (up to 32 tiles), and the rain fills that circle; the rate and per-frame cap grow with
the area (never past the weather's share), and a drop is made only when its landing spot, or the spot 900 units above
it, is on screen (40 px slack). The reach grows at once and eases back in at 1.5 a second. The roof map, edge fade and
occluders use the same reach; occluders stop at 33 tiles. `Occlusion.onCanvas()` tests a hull's bounding box, because
RuneLite's `SimplePolygon.intersects()` only sees shapes crossing the rectangle's edges (and, with its axes swapped on
the right edge, a line at x equal to the canvas height), which dropped nearly every object on screen. Overlay 271
(Stranglewood and Tapoyauik snow) and 381 to 392 (Amoxliatl's ice) are snow.

## Hiding behind things (1.4.1; real shapes 1.6.1)

The overlay paints over the finished scene, so `Occlusion` decides what an effect is behind. Each frame it keeps
screen shapes out to one tile past the scenery's reach (at least 8 tiles; while it rains, the rain's reach; at most
33 tiles since 1.8.1):

- walls, wall decorations and game objects on your floor, plus walls, wall decorations, game objects and floor
  tiles on every floor above that the game draws. Roofs and the tops of tall buildings sit on the upper floors. The
  game hides those floors while you or the camera stand on a tile under a roof, and so does the Hide roofs option
  or a roof removal plugin; then only your floor counts, plus upper-floor tiles the game flags visible from below
  (the Grand Exchange's arches), which it still draws (1.9.1).
- big objects count even when their south-west corner is past the edge of that area (1.9.1).
- floor tiles the game leaves undrawn (the black void at a cave's edge) never count (1.9.1).
- the piece laid over an undrawn floor, such as a dock's planks or a ship's deck and sides (1.9.2). Over a drawn floor
  these are flowers and pebbles, so they're skipped, and so are flat pieces on flat ground on your floor. It must be
  half a tile nearer than a spot to hide it.
- everything on the tile under a bridge (1.9.2). The game moves a bridge's deck down a floor and hangs the real ground,
  with its walls and objects, under it (`Tile.getBridge()`); the Prison of Raeun's cave walls and moored ships' hulls
  are only there. RuneLite's own hull for such a wall is too high, so its outline is worked out here.
- raised ground on your floor: bridges (docks) and tiles whose highest corner stands more than half a tile
  above the lowest corner around them (cliffs, mounds). Flat ground and gentle slopes are skipped.
- the walls, objects and deck tiles of each boat within reach. Each boat is its own world view, measured from
  where it sits on the main map.

Shapes that miss the canvas are dropped. On the main map each shape also keeps where its real surface comes from:
the model of a wall, decoration or object, placed and turned as the game draws it, or a floor tile's four corner
heights. An effect is hidden when its screen point is inside a shape and a drawn face of that surface under the
point is nearer the camera, through the air and counting the effect's height, by more than a quarter of a tile
(a whole tile for floor tiles, whose two triangles can sit a little off the game's smoothed ground height).
Corners are weighted by their distance, as perspective does, and the mesh is only built the first time an effect
falls inside the shape that frame.

Since 1.11.2 (World #8), what's past the scenery's reach, which only weather needs, is gathered in eight slices by
column, one a frame. A slice keeps its camera, and is asked where an effect was on screen then, as old places on screen
let rain through walls while the camera turned. All are gathered at once when the floors drawn change, the reach grows,
you move more than a tile, or the camera turns over 18 degrees, zooms over 15% or shifts over 100 pixels. The sky tint
is 96 flat bands: 1.9 ms at 1646 by 1009, where Java's own gradient took 5.3.

Up to 1.6.0 each object had one distance, from its anchor. That leaked past big things: a tree canopy or a roof
reaches out over effects nearer the camera than its trunk or middle, and a wall stands on its tile's edge, so the
tile behind it read as level with it. Boats (their own world view moves their models) and models with more than
3,000 faces still use one distance with a margin: half a tile for walls and objects, a whole tile for decks.

The **Show occluders** debug switch outlines what was kept: blue when tested by its real surface, orange
when tested by one distance. It draws even when no effects are showing.

Raised ground and floor tiles read their corner heights from the view's array, indexed by scene tile. Up to 1.6.0
they came from the scene's extended array, which is 40 tiles bigger on every side, so cliffs and mounds were
judged from ground 40 tiles away. Tiles in a bridge column read the floor above, as the game draws decks.

The height an object reports is only a guess: moving objects share one scratch model, so it can be another object's,
and it's 1000 until the game measures it. So `Scenery.topOf()` measures the shape itself. A still object is its own
model, and `getModel()` gives null for it, so `Scenery.meshOf()` reads both kinds.

## Reading the ground

`Ground` reads a scene tile the way the renderer does:

1. The floor ids come from `scene.getUnderlayIds()` and `getOverlayIds()` at `tile.getRenderLevel()`, so
   bridges and upstairs floors read what is drawn, not the plane below.
2. The colour is the tile paint's baked colour (`getSwColor()`), or the first drawn triangle of a tile model.
3. The texture is the paint's texture, or the first textured triangle of a model.

`Surface.classify()` decides in this order: texture, overlay id, underlay id, then colour. Hidden or empty tiles
are NONE. The colour rule (`isGrass()`, sand and snow edges) and the id tables were worked out from 117 HD's
open tile data (BSD 2-Clause). Readings are cached per scene and cleared on every load.

## Reading the scenery

`Scenery` walks the tiles within 10 tiles of you each tick and reads their game objects, walls and decorations. It
reads the name each object shows now (through impostors), skips words like dead, stump and unlit, and sorts it
into a tree, fire, fountain or fungus, remembering the answer per name. It keeps at most 40 spots of each kind,
with a height taken from the model. Each frame it spawns leaves, smoke, sparks, mist and droplets (and,
underground, spores and torch dust) from random spots, at a rate per spot with a cap.

Bare trees (1.11.2, World #6): the game names many bare trees like living ones, so every tree not named dead is checked
against its model, once per id (the one it shows now, as farm patches change) and face count. A leaf is a face with a
texture, or with a hue of 9 or more (yellow, green and on round) at saturation 2 or more. At least 10% of the faces
above 40% of its height must be leaves, so grass at its foot doesn't count, and it must stand a tile tall. Maples and
crystal trees have red or blue leaves, so with their names the height is enough. `TreeKinds` lists the ids this still
gets wrong. A bare tree gives off nothing, not even wisps. The game keeps unlit colours only while a GPU plugin asks
for them; the lit ones used otherwise keep hue and saturation, so leaves are found, but snow isn't looked for. A tree
with no colours yet drops nothing and is read again next survey. An object that stands still is its own model, and
`getModel()` gives null for it.

Dead trees (1.7.0): "Dead tree" and "Dying tree" are haunted by name, but give off nothing under snow.
Each dead tree gives off about 0.3 will-o'-wisps, 0.15
dry leaves and 0.4 grave mist puffs a second (capped at 3, 2 and 4). A wisp wanders like a firefly for 5 to 8
seconds and is drawn as a pulsing glow with a flame tip, bobbing a few pixels.

Fountains (1.11.1): `Water` cuts a fountain's model into slices 20 units thick and keeps each with at least 50 square
units of water seen from above, so an upright curtain isn't a pool. Each level falls into the first one at least 20
below it that is bigger, or else at least 8 units wider. Drops start on the upper water and land on the lower, and mist
and glints start on the water too, in both looks. Some water fades out now and then, so the reading with the most water
is kept until the next loading screen. Waterfalls keep to the middle of their object, as the water at their top is often
the river behind them.

## How a step becomes an effect

- `Walker` turns positions into steps by distance walked, alternating feet, with a smoothed speed for running and
  a jump check for arrivals. A long frame makes at most one step.
- `Footsteps` keeps one walker for you and one per nearby player or NPC, reads the ground under each step and
  plays `Effects.step()`. Your walker skips boats and other moving worlds.
- `Effects` holds every recipe: which particle kinds, how many, what colour, and which marks.
- `Ambience` surveys a 15 by 15 tile square every tick, then spawns weather up to 6 tiles from you in each
  direction, with per-weather accumulators, so a long frame never floods.
- `WorldOverlay` updates and draws marks, then particles, projected onto the ground each frame.

## Caps and safety

- At most 300, 600 or 900 particles (Low, Medium or High Particle quality) and 120 marks; the oldest mark is
  dropped first. Ambience and the living world stop adding once 70% of the particle limit is alive, so footsteps
  always have room.
- Every effect draw is wrapped in `guardedDraw()`, which restores the Graphics2D state, both debug overlays
  catch errors in `render()`, and every event handler runs in `safely()`, so one bad frame can't break the client.
- All state is cleared on start, stop, load, hop and the login screen.

## Rules it follows

- Jagex third-party rules: only reads what the client already draws. Never input, menus, camera, or hidden
  information.
- Plugin Hub: no reflection, no network, no files, log.debug only, Java 11, config keys never renamed after
  release.
- Never calls a setter on the scene, tiles, players or NPCs (checked by `ComplianceTest`).
- Photosensitivity: no flashing; everything fades in and out.

## Files

| File | Job |
|---|---|
| `Surface.java` | Pure logic: ground kinds, id and texture tables, colour unpacking and the colour rule. Fully unit tested. |
| `Ground.java` | Reads a scene tile's ids, colour and texture; caches kinds and swamp flags per scene. |
| `Walker.java` | Pure logic: positions to steps, feet, running and arrivals. Fully unit tested. |
| `Effects.java` | The recipe for every step, arrival and shore ripple. |
| `Footsteps.java` | Walkers for you and others; plays steps and shore ripples. |
| `Caves.java` | Knows whether you're underground; spawns drips, bats, fish and floor mist there. |
| `Ambience.java` | Surveys nearby ground; spawns snow, wisps, pollen, embers, glints, ash, butterflies, swamp life, dust and breath. |
| `Scenery.java` | Finds trees, dead trees, fires, fountains and fungus near you by name (living trees by shape too); spawns leaves, wisps, grave mist, smoke, sparks, mist, spores and torch dust. |
| `TreeKinds.java` | The tree ids whose name or colours say the wrong thing. |
| `Water.java` | Where the water is in a fountain's model. |
| `Weather.java` | Regions, climates and the hourly fronts; fades between skies; spawns rain around you, off roofed tiles. |
| `Marks.java` | Footprints and ripples on the ground, capped and fading. |
| `WorldOverlay.java` | Updates and draws marks and particles each frame; `guardedDraw()`. |
| `Occlusion.java` | Screen shapes each frame of walls, decorations and objects (your floor and the drawn floors above), raised ground, docks and boats; tests effects against their real model or tile surface (one distance for boats); outlines them for Show occluders. |
| `Glow.java` | Bakes one soft picture per colour (puff or white-hot light), up to 128 cached, and stretches it over each particle. |
| `SurfaceGridOverlay.java`, `SurfaceInfoOverlay.java` | The debug grid and the info box. |
| `ImmersiveWorldPlugin.java` | Events, resets, the `::surface` sample command, `safely()`. |
| `ImmersiveWorldConfig.java` | Footsteps, Ambience, Weather, Living world, Look (with `Quality`) and Debug sections. |
| `Particles.java`, `Motion.java`, `Checks.java` | Shared engine, copied from the other Immersive plugins; Particles gains ground and living-world kinds, wander(), leaper() and swimmer(). |

## Checks before push

Build, tests, hub scan 0, number scan, dev client launch, read-only Sonnet 5.5 max review of comments and style
(including Allman braces), then demo images.
