# Chysalis - Ripen

A world-generation add-on for [Chysalis](https://github.com/TripleStandart/Chysalis) (Minecraft 26.3, Fabric Loader 0.20.1).

**Ripen shapes freshly generated terrain with Chysalis.** Vanilla and every other world-gen mod build the
land first; Ripen adds the last, fine layer. Choose the algorithm per world in the **Ripen** tab of the
Create World screen (defaults for new worlds in Mod Menu, or `config/ripen.json` on servers):

* **Chiseled** (default, needs Chysalis 0.5.0+): the top of the ground becomes real chiseled blocks shaped
  at bit resolution. Gentle steps turn into smooth slopes that rise bit by bit across several blocks;
  cliffs, mountain walls and steps next to trees or buildings stay sharp and rise straight out of the
  ground; a few "blocky patches" (more on rock) keep terraces for variety. Each generated chiseled block
  is a Chysalis *recipe block*: it stores ~40 bytes and rebuilds its bits when needed, so worlds stay as
  light as vanilla ones. The first edit by a player turns it into a normal chiseled block.
* **Carved and Smooth**: the first version (0.1): whole-block slopes and corners as block states.
* **Off**: vanilla terrain.

**Gameplay setting** (Mod Menu, on by default): *natural blocks drop full blocks*. Mining a chiseled block
that world generation placed (and nobody changed) gives its normal drop, e.g. cobblestone from stone, so
the start of the game plays like vanilla. Chiseled blocks you make yourself and blocks of structures keep
their normal chiseled drops.

*The name:* a physalis fruit grows inside its papery lantern first and ripens afterwards. Here the world
grows first (noise, biomes, caves, features, structures, from vanilla or any mod), and Ripen ripens it.

Install it on the server **and** on every client (clients need the blocks to draw them).

### Roadmap (stages)
1. **0.2.0** Chiseled surface, settings tab, Mod Menu, natural drops. *(this release)*
2. Roughness per material (toggle), extra bit smoothing with other materials (toggle), pebbles on land and
   in shallow water (toggle), underwater chiseling (toggle).
3. Caves: chiseled floors and rougher roofs, stalactites / stalagmites and round holes across several
   blocks; ores as full blocks of coal / iron / gold / emerald ... at vanilla-equivalent rarity (toggle).
4. Adding the chiseled layer to worlds you already play, with a protective ... radical setting that leaves
   your own builds and dug areas alone.

## How it works (both algorithms)

* **Last in line.** Ripen hooks into the start of a chunk's LIGHT step. Vanilla only lights a chunk once
  all 8 neighbours have finished their features, and features only write one chunk far, so at that
  moment the chunk's blocks are final: Terralith, Tectonic, Biomes O' Plenty, or any other generator has
  done its work. Ripen doesn't replace or wrap any generator, biome source or feature.
* **One pass per chunk, on the world-gen threads.** It finds each column's ground (through leaves and
  plants, from the heightmap down, usually 1 to 3 block reads), then decides every block from the heights
  of its 8 neighbours: each corner of a block sits at the lowest of the four columns that share the
  corner, but never more than one block lower. One low corner gives an inner corner, two a slope, three
  an outer corner. Neighbouring blocks share their corners, so the surface is seamless, also across chunk
  borders (the decision only depends on a fixed window of columns, which both chunks read the same way).
* **Structures keep their full ground.** Right after a chunk's own features, Ripen notes the bounding box
  of every structure piece that reaches into it (villages, temples, outposts, mod structures ...) plus a
  2-block margin, and leaves that ground full. Structures in `#ripen:ripens_around` (made for ripened
  ground) keep only the ground right under their pieces full, so slopes run up to their walls; structures
  in `#ripen:ripens_under` aren't guarded at all.
* **Things on the ground stay planted.** Anything with collision on a ground block (doors, Unfurl pieces,
  chiseled blocks, fences, anything with a block entity) keeps that block full, and its neighbours never
  slope towards it.
* **Plants:** with [Propagate](https://github.com/TripleStandart/Chysalis---Propagate) installed, flowers
  and grass stay and sit on the slope. Without it, short grass and similar are removed from blocks that
  ripen, and blocks under other plants, saplings, snow layers, trees and anything else stay full.
* **Water:** never slopes towards water or lava at its own level (no "glass walls" of water).

### Why it is cheap

| | Ripened ground | A Chysalis shaped / chiseled block |
|---|---|---|
| Storage | a block state in the section palette (36 states per material) | a block entity with NBT |
| Network | like any block | block entity data per block |
| Loading a chunk | nothing extra | one block entity per block |
| Meshing | ~6 quads (top, sides, bottom), culled against full neighbours | voxel mesh |
| World-gen cost | ~1000 column scans and a small array pass per chunk, off the main thread | - |

Thousands of ripened blocks per chunk would be impossible as block entities; as block states they cost
next to nothing. A ripened block becomes real Chysalis bits only when a player touches it with a Chysalis
tool (the first click "loosens" it into a chiseled block of the same shape; the next one chisels).

## Shapes

Ripened blocks use the terrain shapes of the Chysalis Block Shaper: `slope`, `corner_in`, `corner_out`,
`gentle_low` + `gentle_high` (1:2 over two blocks), `shallow_1` .. `shallow_4` (1:4 over four blocks).
Each block copies its material's sound, hardness, tool, loot, name and its main tags (`#minecraft:dirt`,
`#minecraft:sand`, mineable tags ...), and draws with the material's own textures (grass keeps its tint
and side fringe along the slope).

Materials (44): grass, dirt, coarse / rooted dirt, podzol, mycelium, mud, moss, pale moss, sand, red sand,
gravel, clay, snow block, stone, deepslate, andesite, diorite, granite, tuff, calcite, dripstone, sandstone,
red sandstone, all terracottas, netherrack, soul soil, end stone. More via `extra_materials`.

## Config

`config/ripen.json` holds the defaults for new worlds and the global settings; every world keeps its own
generation settings in `<world>/ripen.json` (written when the world first starts, from the Ripen tab).

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `true` | ripen new chunks |
| `algorithm` | `"chiseled"` | `chiseled`, `carved_smooth` ("Carved and Smooth") or `off` |
| `blocky_patches` | `0.12` | Chiseled: share of gentle steps that stay blocky |
| `rock_sharpness` | `0.35` | Chiseled: extra chance that steps on rock stay sharp |
| `natural_blocks_drop_full` | `true` | gameplay (global): mining unedited world-gen chiseled blocks gives the normal drop |
| `dimensions` | `["minecraft:overworld"]` | where (empty = everywhere) |
| `slope_length` | `2` | blocks of run on straight slopes: 1 (45 degrees), 2 (1:2), 4 (1:4) |
| `round_cliff_edges` | `true` | also round the top edge of higher drops |
| `plants` | `"auto"` | `auto`, `remove`, `keep_full` (see above) |
| `protect_structures` | `true` | keep ground full under / around structures |
| `structure_margin` | `2` | blocks of full ground around structure pieces |
| `scan_depth` | `32` | how far below the top a column's ground is searched |
| `disabled_materials` | `[]` | vanilla materials that should not ripen |
| `extra_materials` | `[]` | modded ground blocks that should ripen (restart; clients need the same list) |

Tags: `#ripen:see_through` (looked through when finding the ground), `#ripen:clear_on_slope`,
`#ripen:rests_on_slope`, `#ripen:never`, structure tags `#ripen:ripens_around`, `#ripen:ripens_under`.

## Commands

* `/ripen inspect` - shape and material of the looked-at block
* `/ripen status` - active settings
* `/ripen area <radius>` - ripen loaded chunks around you (terrain generated before Ripen was installed)
* `/ripen restore <radius>` - turn ripened blocks back into full blocks

**Before removing Ripen from a world**, run `/ripen restore` over the areas you care about: without the
mod its blocks are unknown and turn into air.

## For add-on authors

`dev.chysalis.ripen.api.RipenApi` (API level 1) and `RipenEvents`:

```java
RipenApi.isRipened(state); RipenApi.material(state); RipenApi.shape(state); RipenApi.cornerHeights(state);
RipenApi.surfaceY(level, pos, fx, fz);           // top of the ground at a point, for trunks and posts
RipenApi.ripenedState(Blocks.GRASS_BLOCK, "slope", 2);
RipenApi.registerGuard((level, chunk) -> boxes); // keep ground full (e.g. where your structure goes)
RipenEvents.CHUNK_RIPENED.register((level, chunk, ripened) -> { ... }); // blocks that just ripened
RipenEvents.CHUNK_FINISHED.register((level, chunk) -> { ... });          // every new chunk, final + ripened, before light
```

`CHUNK_FINISHED` is the hook for placing things on the finished surface during world generation, for
example structure parts with Unfurl pieces (doors, beds) or Chysalis chiseled blocks: write them into the
ProtoChunk with `setBlockState` / `setBlockEntity`; light is computed right after.

Planned next add-ons build on this: tree growth (trees that root into slopes) and structures made for
chiseled ground (replacing vanilla ones), each as its own mod.
