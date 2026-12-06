# Chysalis - Ripen: status (v0.5.3, 2026-12-06)

World-generation add-on. Repo: TripleStandart/Chysalis---Ripen (private; CI publishes a release for every new mod_version on main). Install on server and clients.
Chysalis is optional ("recommends" >= 0.3.0, compile-only against `libs/chysalis-0.3.1.jar`, all calls in
`compat/ChysalisCompat`); Propagate is optional (detected by mod id; Ripen adds `#ripen:ripened` to `#propagate:supports`).

## 0.5.3 (chiseled trees, rounded leaves, snow holes)
User feedback on 0.5.2: some snow faces didn't render (holes); round trunks aren't the wanted look: trees should be
chiseled (a chisel keeps the shape, normal tools give full logs), work with tree feller mods (sneak + axe), also when
grown from saplings; square-ish trunks, slimmer, tapering, very slim realistic branches; per-type styles and a standard
for mod trees; leaves more rounded but chiseled, still behaving like leaves; wood and leaves switchable separately.
- Holes: since 0.5.2 the drawn surface follows the slope across blocks (`TerrainMesher.ext`) and can be lower than
  the stored corners, but neighbours still hid faces behind the stored shape. `TerrainBlock#getOcclusionShape` is now
  empty (nothing hides a neighbour's face; a few more hidden faces drawn under slopes).
- `WoodBlock` (`ripen:wood/<log>`, 11 vanilla logs / stems + every mod log "*_log" / "*_stem" pillar as it registers):
  square core 2..16 bits (`width` 1..8) + arms to the connected sides (up / down as wide as the core, sideways at
  most 4 bits), `added` = placed where there was no log (twig / bridge). 1 024 states per log. Loot, name, item and
  map colour of the log, flammable like it; tags: vanilla wood by data, every wood by a mixin on
  `TypedInstance#is(TagKey)` (optional; a mod log whose wood doesn't count as #logs is left alone, so mod leaves
  never decay). Chysalis: `registerBlockBits` with its exact shape. `WoodMesher`: boxes with bark / end grain (arms
  along x / z use the sideways log textures), frames where an arm meets a narrower neighbour.
- `TreePass` (setting `trees` = chiseled / vanilla): every log of a natural tree (leaves near it or near its trunk's
  top; fallen logs stay) becomes wood in place, so the layout, leaf decay distances and tree feller adjacency stay.
  Trunks taper block by block from the ground; sideways logs and stems above a branch are slim; 2x2 trunks stay full
  width; something hanging on the side (cocoa, vines, nests) keeps the block full width. Twigs (2 bits) from the upper
  trunk and branches into the crown (replacing leaves), level or zig-zagging up. Logs touching only at an edge or corner
  (acacia bends, fancy oak and cherry branches) get bridge pieces through air / leaves. Styles (bits, base -> top,
  branch, twig chance / length / climbing / from height): oak and mod trees 10 -> 4, birch 6 -> 2, spruce 8 -> 2 with
  level twigs from low down, jungle 10 -> 4, acacia 8 -> 4 level, dark / pale oak 12 -> 6 (2x2: full), cherry 8 -> 4,
  mangrove 8 -> 4, fungi stems 8 -> 6 without twigs. Saplings / bone meal via the `TreeGrower` mixin.
- Crowns (setting `tree_leaves` = round / vanilla, independent): lone corner leaves (<= 6 crown neighbours, <= 2 by a
  face, not touching wood) go; air with >= 3 leaf faces and >= 14 crown neighbours becomes a leaf of the neighbours'
  kind with decay distance = nearest + 1 (<= 6). Persistent leaves untouched.
- Rounded leaves (`leaf_shapes` = round / vanilla, global): `LeafShape` (main, shared): quarter-block cells of a
  trilinear field over the 3x3x3 neighbourhood (leaves and wood = 1), threshold 0.42 +- noise 0.07 per global cell:
  crown corners and edges round off, the inside stays a plain block (vanilla model). `LeafModel` draws the cells (rows
  merged); Chysalis 0.7.2 `BlockBits#mask(level, pos, state)` chisels them in that shape. Leaf blocks stay vanilla.
- Verified on CI: 11 server game tests, client screenshots of a gallery of all 11 vanilla tree types. Not verified in
  a real world: generation time in forests, mod trees (BOP), tree feller mods, chiseling with Chysalis 0.7.2.
- The 0.5.2 round trunk block (`ripen:trunk/*`) stays registered for worlds that have it; nothing places it any more.

## 0.5.2 (lips, shores, floating plants, rough borders, round trunks)
User test of 0.5.0 (marked screenshots): red = overhang lips still there, yellow = blocks not shaped (pond banks, cave
mouth and cave pool edges), turquoise / purple = plants floating over slopes, green = too clean material seams;
corals: do they grow; start the trees.
- Lips (red): a surface that crosses a block boundary was drawn as two separate bilinear patches of clamped corners,
  which leave a wedge-shaped gap (the upper block's underside showed as a thin shelf). The mesher now extends each
  block's corners into the terrain block above / below (`TerrainMesher.ext`: 16 + upper corner, or lower corner - 16)
  and draws the part of that one surface inside the block (triangles clipped to 0..16, sides split at 0 / 16),
  no underside where the block continues the one below. Cache key = state id + extended corners.
- Banks (yellow): the wall test at a corner where land meets water uses the water surface, the height uses one block
  below the surface (`SurfacePlanner.plan(..., wet, ...)`), so low banks over deep water slope in instead of standing.
- Caves: floors beside still pools round down into them, the cut part holds the pool's fluid; cave writes may come up
  to one block below the surface pass (was three); roofs are only shaped under solid rock (a one-block roof is a
  surface on its other side).
- Floating plants (turquoise / purple): `PlantModel` draws plants, dripstone, corals, sea pickles, carpets, snow layers
  and kelp moved down onto the shaped surface below their middle (stacks move together; hanging things move up to a
  shaped roof). Client setting `plant_offsets` (on). If Propagate already moves a thing (its `ClientOffsets.forModel`),
  Ripen leaves it.
- Seams (green): client setting `edge_blend` = rough (default) / off. Tops of ground blocks next to another ground
  material are drawn as 4x4 cells; cells near the edge take the neighbour's top at random (55 / 28 / 10 / 0 % by
  distance), on both sides: a ragged, interlocking border. Vanilla full ground blocks (`EdgeBlend.Model`, only when
  their top shows) and catalogue terrain (smooth styles; stepped styles keep straight edges). Blocks stay one
  material. Connected textures: none built in; Better Blending (seam blending for terrain, Sodium) remains the
  recommendation and can be combined.
- Trees, stage 1: `TrunkBlock` (`ripen:trunk/<log>`, 9 vanilla logs, radius 3..8 bits, 6 states each), 12-sided bark
  column with end grain caps (`TrunkMesher`); tags of the log (#logs, #<wood>_logs, axe, burn), loot of the log.
  `TreePass` (in the chiseled pass, setting `trees` = round_trunks default / vanilla): single vertical trunks of natural
  trees (leaves at the top, on ground, not 2x2, not guarded) taper from radius 7 (birch / cherry 6) to 5 (4); a block
  with something attached beside it stays full width. Saplings / bone meal: mixin `TreeGrower#growTree` (require 0)
  shapes the grown tree. Branches, joints, crowns, felling options: next stages of docs/PLAN_TREES.md.
- Corals: vanilla corals don't grow (reefs only come from world generation), so they get the world-gen treatment:
  planned with the round crown catalogue of the tree plan (toggle in the Ripen tab), not in this version.
- Settings screens: world tab adds Under water / Caves / Trees; Mod Menu screen uses two columns.

## 0.5.1 (grass grows)
User request: grass has to grow on chiseled and shaped blocks (Chysalis 0.7.0 does that, also next to Ripen grass, which it
reads through `registerBlockBits`) and look good from all sides together with vanilla blocks.
- Grass and dirt `TerrainBlock`s tick randomly (other materials don't): grass terrain under a solid block turns into dirt
  terrain (same corners and fluid); in light >= 9 it spreads like vanilla grass (3x5x3) onto vanilla dirt (-> grass block)
  and dirt terrain (-> grass terrain). Dirt terrain turns green when vanilla or terrain grass is next to it, so vanilla
  grass also spreads onto slopes. Natural grass sides (0.4.1) follow automatically (they read the block's material).
- Chysalis 0.7.0 draws the side of grass bits with the texture's top row at each step's top edge, so carved grass shows its
  green fringe on every step like Ripen's slopes.

## 0.5.0 (water, plants, caves, overhangs; tree groundwork)
User test (20 screenshots): overhangs, weeds (short / tall grass, with Propagate) and dripstone blocking the shaping,
caves untouched, no fluid-logging, request for detailed trees.
- Plants: growth into the space above the ground goes bottom-up and stops at the first cell it can't use (nothing
  floats over a plant or anything else any more; the old loop skipped the plant cell and filled the cell above it).
  A kept single plant (Propagate, seagrass) whose cell the ground grows into moves up onto the grown block; tall
  grass / tall seagrass are removed; vines, kelp and anything else stop the growth.
- See-through additions (`#ripen:see_through`): pointed dripstone and every `SpeleothemBlock`, carpets, moss carpets,
  big dripleaf, sea pickles, amethyst buds, azaleas. Cactus counts as standing on the ground.
- Fluid-logging: `TerrainBlock` has `fluid` = none / water / lava (`TerrainFluid`, `BucketPickup` +
  `LiquidBlockContainer`: buckets, flowing fluids, ticks on updates; lava-logged blocks glow 15). 1 875 states per
  material (was 625).
- Underwater (`underwater`, `lava`, default on): the scan looks through water / lava (and kelp, seagrass) down to
  the bed (scan depth counted from the surface); beds and shores are shaped; cut and grown cells at or below the
  surface hold the fluid, empty ones become source blocks. Shores take the level of a neighbouring lake / sea surface
  (source blocks only, so streams down a hill don't spread). Ground floating on a fluid (ice sheets) is left alone.
  Kelp, seagrass, corals, sea pickles (`#ripen:rests_underwater`) stay on shaped beds. Precise (recipe) storage
  leaves underwater blocks as they are (Chysalis blocks can't hold water).
- Caves (`caves`, `cave_roofs`, `cave_roughness`, default on, catalogue storage): `CavePass`, purely local per
  block (8 neighbours, one block up / down): floors round off at steps and curve up into walls (growing only with
  2 free blocks above), roofs get rough rounded hanging shapes (`CeilingBlock`, `ripen:ceiling/<rock>`, 16 rock
  materials, 625 states each, drawn by the floor mesher through a flip transform). Ores (`#c:ores` in never),
  structures, fluids nearby and block entities are skipped; sections that are all rock or all air are skipped.
  Stays 3 blocks below the surface pass. Stalactites as shapes and holes in roofs: not yet (needs a cone shape).
- Overhangs: catalogue blocks drew their whole underside even where the block is empty (a block grown over a slope
  is empty along its low edge): a paper-thin lip with the material's underside (dirt under grass). The underside is
  now drawn only under the filled part (per 4x4 column, or per step cell).
- Trees: plan in `docs/PLAN_TREES.md`; config keys `trees`, `tree_felling`, `tree_fallen_bits` exist (no effect yet).
- CI: artifact uploads may fail (quota) without failing the build; screenshots are printed as base64 in the log.

## 0.4.6 (edges, snow, spawning)
User test (snowy taiga, BOP fallen logs with shelf mushrooms, Propagate): triangular walls next to logs, mushrooms and
kept plants; snow / grass zig-zags on snowy slopes; snow drawn too thick in terraced / chunky; The Veiled's pilgrim
found no spot; "Bits" looked like Smooth; ~8 ms per chunk at first, 1.2-1.4 ms later.
- Obstacles: columns kept as they are on real ground (log / mushroom block / kept plant on top) pin the corners they
  touch to their top (`SurfacePlanner.plan(..., obstacle, ...)`, block-based so both chunks agree): neighbours meet the
  full block's edge. `#ripen:stands_on_ground` (logs, mushroom blocks, pumpkins, melons, hay, bee nests) is looked
  through: the column counts at the ground under it (tall trunks out of scan reach count as high, as before).
- Snow: where the surface cuts into the block under a snow layer, that block becomes snow terrain; a snow layer or
  slab that stays within 2 bits of its height on full ground is kept as the original block. Corner steps round halves
  down (a 2-bit layer is 0, not a quarter block).
- Rendering: stepped styles round halves down; a cell that would be empty over ground gets a thin plate at its real
  height (no lumps, no holes). "Bits" draws catalogue blocks as 16x16 bit columns.
- `TerrainBlock#getBlockSupportShape` = full block: mob spawning, The Veiled's pilgrim spot check (`isFaceSturdy` UP),
  snow layers and torches on slopes.

## 0.4.5 (timing)
- Time per generated chunk logged once a minute while chunks generate ("Ripen: N chunks in the last minute, X ms per
  chunk on average, slowest Y ms") and `/ripen stats`, to tell whether slow generation is Ripen's.

## 0.4.4 (no block entities with "shapes")
- User log (DH + Turbo + SeedGen, i5-6400T, 4 GB heap): generation crawled; thousands of "unsafe terrain read" errors
  at step spawn from Chysalis recipe blocks (materials without a catalogue block fell back to recipes). Now "shapes"
  storage never places recipe blocks: such materials are not eligible (stay full, neighbours treat them as obstacles).
  Chysalis 0.6.1 also stops reading block entities from WorldGenRegion.

## 0.4.3 (slanted walls)
- Natural grass sides follow walls diagonally: per block of height the wall may be set back up to 2 blocks (slopes to
  1:2, stairs of 2-deep steps). Straight blocks count 1, set-back ones 0.5, up to 6 blocks up and down, so a staircase
  greens up from its bottom step to its top instead of every step looking the same.

## 0.4.2 (texture variation)
- Catalogue terrain: each block's textures get one of 8 orientations from its position (tops rotate and mirror,
  sides mirror), like vanilla's random rotations; cached tops per (state, orientation) (`Faces.ORIENT`).
- Natural grass sides: 3 tuft layouts per level x mirrored = 6 looks per side (`grass_side_<level>_<variant>.png`).
- Seams between materials (stone / dirt): not done here. Better Blending (CurseForge, MIT, 26.3 Fabric, needs a terrain
  renderer such as Sodium) does exactly this; to be tested with Chysalis / Ripen blocks in game.

## 0.4.1 (natural grass sides)
- Client setting `grass_sides` (natural / vanilla). Vanilla grass blocks (not snowy, `GrassModel` wraps the model and
  drops the vanilla side quads) and Ripen's grass terrain draw each exposed side at a level 0..4: dirt, three overlays
  of evenly scattered tufts (`textures/block/grass_side_1..3.png`, original art from `tools/gen_grass_textures.py`,
  tinted through the vanilla overlay quad), full grass top texture. Level = min(4 - wall blocks above, 3 + wall blocks
  below), at most 1 under an overhang, averaged with the same wall's left/right neighbours (`GrassSides`). Reads up to 4
  blocks up/down. Verified by a client screenshot (terraces + 7-high wall).

## 0.4.0 (shape catalogue; Chysalis 0.6.0 optional)
User feedback on 0.3: still very laggy, Smooth still seemed to show small bits, stuck with Distant Horizons.
Idea from the user: a catalogue of common shapes, store only the shape id. Full list: `docs/OPTIMIZATIONS.md`.

- `TerrainBlock` (`ripen:terrain/<material>`, 50 materials): corners NW/NE/SW/SE as 4 integer properties 0..4
  (quarter blocks), 625 states per material, surface = bilinear patch (shared corners, straight edges: seamless).
  No block entity. Loot / name / tags of the material. Collision = 4x4 columns, cached per state.
- Storage setting (`storage`, per world): `shapes` (default) or `precise` (0.3 recipe blocks). Materials without a
  catalogue block use recipes (needs Chysalis), else stay full. The chiseled algorithm no longer needs Chysalis.
- Writer (`gen/TerrainWriter`): own corners = controls 5, 6, 9, 10 rounded to quarters; all full -> material,
  all empty -> air. Planner min/max now from corner bounds (no 256-point sampling per column).
- Rendering (`client/TerrainMesher`, `Faces`): top part cached as a Fabric mesh per state; sides per block only
  above the neighbour's edge; bottom unless culled. Styles fast / smooth (2x2) / smooth_fine (4x4) / terraced /
  chunky (bits = recipe blocks only). Tint via tint index (block colours copied from the material).
- Chysalis 0.6.0 `registerBlockBits`: tools read catalogue blocks as material bits (mask from `TerrainBits`), the
  first edit makes a normal chiseled block. Older Chysalis: first click loosens it (`Promote`).
- Natural drops: catalogue blocks drop via the material's loot table; with the setting off they drop bits.
- Restore: at least half full -> material, else air (original slab heights are not kept).
- Verified on CI: compiles, 7 server game tests (3 Carved, 3 catalogue, plants), client screenshot of catalogue
  slopes (smooth, tinted, seamless). Not verified: Distant Horizons / C2ME, in-game FPS.
- Catalogue limits: quarter-block corners (gentle 1:8 slopes show small kinks), no bulges inside a block.

## 0.3.0 (look and performance; needs Chysalis 0.5.1 for the fast path)
User feedback on 0.2 (screenshots): slabs from other world-gen mods not integrated, too many plain blocks
sticking out, 1-bit detail looks noisy, performance abysmal.

- Performance (root causes): per-frame block-entity renderer on thousands of BEs -> Chysalis 0.5.1 bakes
  chiseled blocks into chunk meshes (BER only with `fallback_renderer=true`); voxel meshing of unique grids ->
  Ripen registers a recipe renderer (`client/TerrainRenderer`) that draws the surface straight from the 16
  controls, the 4096-bit grid is never built client-side; collision from voxels -> `compat/TerrainShapes`
  (4x4 columns, cached). Recipe shape/renderer hooks are new in Chysalis 0.5.1.
- Render styles (client setting, Mod Menu, re-meshes instantly): **Smooth** (4x4 sloped quads, default),
  **Smooth fine** (8x8), **Terraced** (flat steps with risers), **Bits** (Chysalis voxel mesh, old look).
- Surface planned in absolute bits across up to several blocks (PAD 2): walls start at `cliff_height`
  (3/4/6 blocks, default 4), fewer blocky patches (none/few/some/many, default few), rock sharpness
  soft/normal/sharp. Writes span every cell between the lowest and highest surface point.
- Slabs and snow layers: fractional tops; a bottom slab becomes its base material (stone_slab -> stone,
  oak_slab -> oak_planks, ...) and is extended or chiseled down with the surface. Recipe format 2 stores the
  original top so restore can put slabs back.
- More plants cleared on reshaped ground (`#minecraft:replaceable`, `#minecraft:small_flowers`); saplings and
  other plants keep their block full. More "never" blocks (wool, planks, storage blocks, ores, glass, ...).

## Performance mods (researched 2026-11-25)
- **Chunky**: uses the vanilla chunk pipeline -> Ripen runs during pregeneration; recommended (pregen spawn
  area so ripening never happens while playing).
- **C2ME**: reworks chunk scheduling; the LIGHT-status hook needs an in-game test. `/ripen area` is the fallback.
- **Distant Horizons**: internal-server LOD generation goes through vanilla features, but LODs read block
  colors: chiseled blocks may show gray. Next: DH API 4.x `DhApiBlockColorOverrideEvent` /
  `DhApiChunkProcessingEvent` to map Ripen blocks to their main material. **Voxy**: same issue, same fix idea.
- **Sodium** 0.6+ (FRAPI support), **Lithium**, **ScalableLux** (lighting), **ModernFix**, **FerriteCore**:
  compatible in principle and help; Sodium + recipe renderer is the intended setup.
- BE-render optimizers (EBE/BBE/OBE) prove the BER -> terrain-mesh gain; Chysalis 0.5.1 now does this itself.

## 0.2.0 (stage 1 of the chiseled revision)
User feedback on 0.1: the block-state slopes ("carved blocks") are not what was meant; wanted real
chiseled blocks with bit-level control. 0.1's algorithm stays as the non-default option "Carved and Smooth".

Decisions (asked 2026-11-25): store generated chiseled blocks as **Chysalis recipe blocks** (Chysalis 0.5.0,
PR #7: block entity keeps a `GridRecipe` = source id + materials + ints, bits built lazily, first edit drops
the recipe = "natural" marker); ores as **whole material blocks** at vanilla-equivalent rarity (stage 3);
mining a natural block with the setting on = **full block + other materials as bits**; deliver **in stages**.

- `algorithm`: `chiseled` (default) | `carved_smooth` | `off`, per world (`<world>/ripen.json`, created at first
  start from the Create World tab via `RipenConfig.pendingNewWorld`, else `config/ripen.json` defaults).
- Chiseled pass (`gen/ChiselPass`, core `SurfacePlanner` + `Surface`): corner heights = average of the 4 column
  tops where they differ by <= 1 block, otherwise "sharp" (own top: cliffs, mountain walls, trees, buildings,
  unknown columns, blocky-patch noise, more often on #ripen:rocky). Each block's surface = Catmull-Rom patch
  through its 4x4 corners, each segment clamped to its own ends (no dips/bumps, and both blocks of an edge
  compute the same edge curve: seamless). Outer controls across a sharp corner are extrapolated. Cuts the
  top block and grows bits into the air block above (at most one block either way). Recipe params:
  `[1, kind (1 cut, 2 fill), 16 controls relative to the block's bottom]`, grid source `ripen:terrain`.
- Seams during multi-threaded generation: each chunk publishes its pre-ripening column tops (in-memory map,
  16k chunks) before writing; neighbours prefer those over reading already-chiseled blocks.
- Chysalis 0.5.0 API reached by method handles (`compat/Recipes`), so Ripen builds against the 0.3.1 jar and
  falls back to Carved and Smooth on older Chysalis.
- Create World screen: mixin wraps `MenuTabBar$Builder#build` in `CreateWorldScreen#init` to add the "Ripen"
  tab; `onCreate` hands the choices to the new world. Mod Menu screen: pages Gameplay / New worlds.
- `NaturalDrops`: `PlayerBlockBreakEvents.BEFORE`, unedited Ripen recipe block + setting on + not creative ->
  material's normal drop (if the tool can harvest it), tool wear, destroy, cancel the chiseled drop.
- Verified on CI: compiles, mixins apply, 5 server game tests, screenshot of the Ripen tab. **Not tested in
  game: the chiseled terrain itself** (CI has no Chysalis jar at runtime: the private release can't be
  downloaded here). A repo secret with read access to Chysalis would let CI run it.

## Name
**Ripen**: the physalis fruit grows inside its lantern first and ripens afterwards. The world grows first
(vanilla + other world-gen mods), then Ripen ripens it. Alternatives considered: Burgeon, Calyx.
Ideas for the planned add-ons: trees "Burgeon" or "Tendril", structures "Graft" or "Calyx".

## Design decisions
- **Order / compatibility:** no generator, biome source, noise or feature is replaced. Two hooks in
  `ChunkStatusTasks` (mixin `ChunkStatusTasksMixin`):
  1. FEATURES (`@WrapOperation` around `ChunkGenerator#applyBiomeDecoration`): after the chunk's own
     features, structure piece boxes reaching into the chunk (+ margin) are stored on the chunk (persistent
     Fabric attachment `ripen:guards`, removed after ripening). Structure starts are reachable only here.
  2. LIGHT (HEAD): all 8 neighbours have finished FEATURES (vanilla's requirement for lighting) and features
     write at most one chunk far, so the chunk's blocks are final. Ripen scans, plans and writes into this
     chunk only (ProtoChunk#setBlockState, before lighting: no relight later).
- **Seamless borders without locks:** the planner decides a cell from a fixed window of columns (pad
  `4*run-1` columns into the neighbours, i.e. 18x18 / 30x30 / 46x46 for run 1 / 2 / 4). A ripened block
  reads as the same height as its material, so it doesn't matter whether a neighbour ripened first.
  Neighbours are only read (PalettedContainer reads are lock-free); writes only go to the own chunk,
  which nothing else writes at that stage.
- **Rule:** each corner = lowest top of the 4 columns sharing it, clamped to one block below the cell.
  1 low corner = `corner_in`, 2 adjacent = `slope`, 3 = `corner_out`; 2 opposite (saddle) or 4 (lone bump)
  stay full. `slope_length` 2/4 stretches straight 1:1 slopes with flat backs into `gentle_low/high` or
  `shallow_1..4` (every block of the run and its side neighbours must match; a back block wanted by two
  slopes keeps both 1:1). Run ends and corners stay 1:1 (small visible step there, by design for now).
- **Storage = block states, not block entities:** one `RipenedBlock` per material (`ripen:<path>`, modded
  `ripen:<ns>/<path>`), properties `shape` (9) x `facing` (downhill, 4) = 36 states. No BE, no NBT, no extra
  network data, native palette compression. Copies material properties (`ofFullCopy`), loot table and name;
  generated tags put it into the material's mineable / dirt / sand / terracotta / base_stone tags.
  Alternative considered and rejected: keep vanilla blocks and store the shape in a per-section attachment
  (survives uninstalling, maximal tag compat) - needs position-dependent mixins on collision / outline /
  rendering of every terrain block (hot paths) and attachment sync. Price of the chosen design: removing
  Ripen turns ripened blocks into air -> `/ripen restore` first.
- **Bits on demand:** a ripened block becomes a Chysalis chiseled block (stepped version of the same
  shape, `ChysalisApi.writeBits`) on the first click with any `chysalis:` item: left click via client
  `ClientPreAttackCallback` in a phase before Chysalis' + `PromotePayload`, right click via `UseBlockCallback`.
  Reach 8, `mayInteract`, `mayBuild` checked on the server. Ripened blocks are in `#chysalis:not_chiselable`.
- **Structures:** ground under / around every structure piece (+`structure_margin`, default 2) stays full
  (vanilla structures need full blocks). Structure tags (both empty): `#ripen:ripens_around` = made for
  ripened ground, only the ground right under the pieces stays full (flat floors for doors, beds, Unfurl
  pieces), no margin; `#ripen:ripens_under` = no guard. `RipenApi.registerGuard` reserves ground.
- **Ready for structures with Unfurl pieces / chiseled blocks:** anything with collision (or anything not in
  the plant tags) on a ground block keeps that block full, and neighbours never slope towards it, so such
  things can be placed before (vanilla structure pipeline, `#ripen:ripens_around`) or after ripening.
  `RipenEvents.CHUNK_FINISHED` fires for every newly generated chunk in every dimension, after Ripen's pass
  and before lighting: the planned structure / tree add-ons place blocks and block entities (Unfurl pieces,
  chiseled blocks) into the ProtoChunk there (own chunk only, no chunk loading).
- **Plants:** `auto` = with Propagate keep `#ripen:rests_on_slope` (Propagate lowers them), without it
  remove `#ripen:clear_on_slope` (short grass, fern, ...) and keep blocks under anything else full.
  Trees (logs) count as obstacles (neighbours don't slope towards a trunk), leaves are looked through.
- **Fluids:** Carved and Smooth: a fluid surface counts as that column's height. Chiseled (0.5.0): beds and shores
  are shaped under the fluid, fluid-logged catalogue blocks hold it.
- **Rendering:** `RipenModel` (WrapperBlockStateModel) over the material's own block model (blockstate file
  points at `minecraft:block/<material>`, so particles are right and a failing mesher falls back to a full
  block). `RipenMesher` emits ~6 quads from the material's faces captured once per material as a Fabric
  mesh (`MaterialFaces`: copyFrom keeps sprite, tint, layer). Top projected from above, sides mapped so the
  texture's top row follows the sloped edge (grass fringe along the slope), culled against full neighbours.
- **Collision:** 4x4 columns per block at the surface height of each column centre (steps <= 4/16).
  Occlusion shape = collision shape (the block below's top face is culled). Grass and dirt terrain tick
  randomly since 0.5.1 (grass spreads and dies like vanilla). `isPathfindable = false` like stairs (mobs walk on top).

## Verified
- Core (`dev.chysalis.ripen.core`: Shape, Corners, Planner, Geometry): 20 unit tests pass locally
  (plain javac + a JUnit stub; CI runs them with JUnit): plateau slopes / corners, inner corners, saddles and
  bumps stay, cliffs only rounded when asked, unknown columns count as high, gentle and shallow runs and
  their ends, narrow ridges, continuity of shared corners on random hills, same decision from shifted
  windows (chunk borders), corner shapes equal Chysalis' `min/max(a, c)`, outward winding of every face,
  triangulation, voxel counts.
- Minecraft code: **compiles on CI** against 26.3 + Fabric API 0.163, mixins apply, 5 server game tests pass
  (plateau slopes / outer corner / full middle / ground untouched / half height in the middle, second pass
  changes nothing, restore, flower keeps the block full). Client game test screenshots: ripened grass slopes
  are tinted and continuous with flat grass. The client test world is superflat, so the "natural terrain"
  screenshot shows no hills; the real world-gen hook still needs a look in a normal world.
- Releases: v0.1.0 (grass slopes untinted), v0.1.1 (tint fix).

## 26.3 API notes (found on the first CI builds)
- `StructureManager#startsForStructure` takes (int, int, ...) now; Ripen uses `fillStartsForStructure(structure, refs, consumer)`.
- Block state models: `ModelManager#getBlockStateModelSet().get(state)` (`getBlockModelSet()` returns the new `BlockModel`).
- Tints are looked up by the drawn block: `BlockColors#register(getTintSources(material), ripenedBlock)` at each model reload (`client/Tints`).
- `LocalPlayer#displayClientMessage` is gone; the "loosened" hint comes from the server (`sendSystemMessage(.., true)`).
- Game test areas have a roof: `RipenPass.ripenLoaded(level, chunk, maxY)` searches ground below a given y.

## Original risk list (all compiled fine except the ones above)
1. `ChunkStatusTasks.generateFeatures` / `light` names and parameters (`WorldGenContext`, `ChunkStep`,
   `StaticCache2D<GenerationChunkHolder>`, `ChunkAccess`), and the `applyBiomeDecoration` descriptor.
2. `GenerationChunkHolder#getLatestChunk()`.
3. `ChunkAccess#setBlockState(BlockPos, BlockState, int flags)`; `ChunkAccess#getHeight` (assumed to return
   the top block's y), `getMinY()`, `getAllReferences()`.
4. `BlockBehaviour.Properties#setId / overrideLootTable(Optional) / overrideDescription`, `Block#getLootTable()`.
5. `BlockBehaviour#getOcclusionShape(BlockState)`, `useShapeForLightOcclusion`, `isRandomlyTicking`, `isPathfindable`.
6. Client: `ModelManager#getBlockModelShaper().getBlockModel(state)`; Fabric `Renderer.get().mutableMesh()`,
   `MutableMesh#emitter/immutableCopy`, `Mesh#forEach`, `QuadView#u/v/nominalFace`, `MutableQuadView#copyFrom/pos/uv/cullFace`.
7. `BoundingBox.CODEC`, `BoundingBox#intersects(int,int,int,int)`, `inflatedBy`, `Registry#wrapAsHolder`.
8. `Player#displayClientMessage`, `Level#mayInteract`, `LevelChunkSection#maybeHas`.
`.github/probe-classes.txt` lists these for the API probe workflow.

## Tests on CI (to run)
Server game tests: plateau ripens (slope facing, outer corner, full middle, ground below untouched,
half height in the middle), second pass changes nothing, restore, small flowers cleared / saplings keep the block full.
Client game test: screenshots of natural terrain at spawn (real world-gen hook) and a hand-built test hill
(grass, sand, stone tiers with a notch) after `/ripen area`.

## Known gaps / next
- Small steps where a 1:2 / 1:4 run ends beside a 1:1 slope (transition shapes would fix it).
- Cliff faces and overhang undersides stay vanilla (caves: floors and roofs since 0.5.0, see above).
- Verified for 0.5.0 on CI: 11 server game tests (incl. underwater mound holds water / no dry pockets, seagrass moves
  up, nothing grows over a kept plant, cave floor step rounded) and client screenshots of a pond and a cave room
  (rounded floor steps, rough roof). Not verified: generation time with caves on in a real world, ocean beds at
  scale, lava lakes, Sodium's fluid rendering of fluid-logged blocks.
- Ripened grass spreads and dies since 0.5.1; no snow layers form on slopes; no mob spawns on slopes
  (top face isn't sturdy). Bone meal on ripened grass does nothing.
- Modded `extra_materials` have no blockstate file (missing-model warning; drawing still works) and no
  generated tags (add them with a data pack).
- Chunk-pipeline mods (C2ME etc.) may skip the LIGHT hook; `/ripen area` is the fallback.
- Chysalis API wish (0.3.6): a voxel-source hook so Chysalis reads ripened blocks as partial blocks directly
  (no "loosen" click), and `emitShape` in `ChysalisRender` to share the shaped-block mesher.
- Planned add-ons: tree growth on slopes (use `RipenApi.surfaceY` / `CHUNK_RIPENED`), structures for
  chiseled ground with Unfurl pieces (`#ripen:ripens_around`, `CHUNK_FINISHED`, `registerGuard`).
