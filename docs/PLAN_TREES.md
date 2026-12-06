# Plan: detailed chiseled trees (Ripen, 2026-11-27)

User request: trees with thinner, rounder, more detailed trunks with branches, leaves in a realistic round
(but chiseled) crown, also for trees that grow from saplings later. Mining a tree still gives full blocks.
Later, toggles: mining the lowest log fells the tree, or an axe removes all chisels; felled trees can drop
their chisels onto the ground as fallen bits.

Status (0.5.3): the user preferred chiseled square wood over round trunks. Done: chiseled wood in place of every
log (`WoodBlock`, tapering trunks, slim branches, twigs, bridges, styles per tree type + standard for mod trees),
round crowns (`tree_leaves`), rounded leaf cells (`leaf_shapes`, chiselable via Chysalis 0.7.2), saplings. Wood and
crowns are separate settings. Next: 2x2 trunks slimmer (cores offset towards the group's middle: needs an offset
property), longer generated branches for big trees, felling options (`tree_felling`, `tree_fallen_bits`, not read
yet), round corals. Sections 1-3 below are the original round-trunk / octant-crown design, superseded by this.

## What is already in place (0.5.0)

- Config keys (per world, `ripen.json`): `trees` ("vanilla" | "detailed"), `tree_felling`
  ("whole_blocks" | "fell" | "axe_strips"), `tree_fallen_bits` (bool). No effect yet.
- Block-state catalogue technique (`TerrainBlock`): shapes as block-state properties, no block entity, a cached
  mesh per state on the client, collision cached per state, Chysalis reads them as bits (`BlockBits` API,
  Chysalis 0.6.0). Trees reuse this, so whole forests stay as cheap as plain logs.
- Hanging variant (`CeilingBlock`) and the flip transform in `TerrainMesher`: the same catalogue upside down.
  Branch undersides and leaf crown bottoms need exactly that.
- Fluid-logging (`TerrainFluid`): mangrove roots and trees standing in water keep their water.
- `#ripen:stands_on_ground`: logs are already looked through by the surface pass, so the ground around a
  trunk is shaped as if the tree weren't there and the block under the trunk stays full.

## Design

### 1. Trunk catalogue: `ripen:trunk/<log>`
A trunk block is a vertical round column, described by properties instead of bits:
- `radius` 2..8 bits (4 values: 3, 4, 6, 8 = full width), `cx`/`cz` centre offset -2..2 bits (lean, so a
  trunk can wander and taper), `axis` (y, x, z for branches).
- Mesh: a 12-sided prism with bark on the sides (the log's side texture), the end grain on cut faces.
  Collision: the 4x4 column approximation like `TerrainBlock`.
- 4 x 5 x 5 x 3 = 300 states per log type, 11 log types (oak, spruce, birch, jungle, acacia, dark oak,
  mangrove, cherry, pale oak, crimson/warped stems): 3 300 states.
- Joints (trunk to branch, trunk to roots) get a separate `ripen:trunk_joint/<log>` with a few fixed shapes
  (T, elbow, root flare) rather than more properties.

### 2. Leaf crown catalogue: `ripen:crown/<leaves>`
Leaves become rounded lumps. A crown block uses the same corner idea as terrain, on all six faces at once is
too many states, so instead:
- `shape` 0..15: which of the 8 octants (2x2x2) are filled, with rounded outer corners (the "round but
  chiseled" look): 256 combinations reduced by symmetry to 22 shapes x 24 rotations = the `shape`/`facing`
  pair, about 300 states per leaf type, plus `persistent` and `distance` from vanilla leaves (decay keeps
  working: 7 x 2 x 300 = 4 200 states per leaf type; 11 types: 46 000 states).
  Cheaper alternative if that is too many: drop `distance` (crowns decay by a Ripen tick instead of vanilla's).
- Leaves keep their cut-out render layer and tint; faces between crown blocks are culled like vanilla leaves.

### 3. Shaping trees: `TreePass`
Runs in the same world-generation hook as `ChiselPass`, after it, per chunk with the 3x3 neighbourhood.
1. Find trees: log columns standing on ground (`#ripen:stands_on_ground` scan already does this), follow the
   connected logs and leaves (flood fill, bounded to 32 x 48 x 32 blocks) into a `TreeModel`
   (trunk spine, branch spines, leaf cloud).
2. Re-shape: a spine is a polyline through the log centres; radius tapers from the base (full width or a bit
   less) to the top (3 bits); branches start at the trunk with the trunk's radius at that height and taper
   to 2 bits. Each block on a spine gets the trunk state that best matches the spine's radius and centre
   at that height (`cx`/`cz` from the spine's offset, so it curves smoothly instead of in block steps).
3. Crown: a signed distance field of the leaf cloud (spheres around branch ends and the trunk top, radius
   from the vanilla leaf count), sampled at the 8 octant centres of every block in it: octant filled if
   inside. Blocks that would be empty are removed; new crown blocks may appear one block outside the vanilla
   leaves where the round shape needs them (only into air).
4. Trees that cross chunk borders: the pass works on the 3x3 neighbourhood and only writes the centre chunk,
   like `ChiselPass`; the tree model is rebuilt identically from the same blocks on each side (deterministic,
   seeded by the tree's base position).

### 4. Growing trees
Vanilla grows a sapling by placing a tree feature. Mixin on `TreeGrower.growTree` (or the
`SaplingBlock.advanceTree` success path): after the feature placed its blocks, run `TreePass` on the
bounding box of the new tree in the live level. Same for bonemeal and modded trees that go through
`TreeFeature`. Huge fungi likewise.

### 5. Mining and felling
- Default (`whole_blocks`): every trunk and crown block drops what its vanilla block drops (loot copied
  like `TerrainBlock`). Nothing else changes.
- `fell`: breaking the lowest trunk block of a tree (or any trunk block with nothing below it) breaks the
  whole connected tree (bounded, the same flood fill as the pass), drops counted per vanilla block.
- `axe_strips`: an axe on a trunk block removes all chisels of the connected tree at once (one action
  removes the tree, durability per block).
- `tree_fallen_bits`: instead of item drops, the felled tree's blocks fall over: a falling-block style
  animation (or instantly) places the pieces as Chysalis chiseled blocks lying on the ground in the
  direction the player faced, which the player then mines or uses. Needs Chysalis (block entities are fine
  here: it's a player action, not world generation).

### 6. Compatibility
- Propagate: crowns and trunks are not supports (nothing stands on leaves).
- Vanilla mechanics that look for logs/leaves (bee nests, leaf decay, cocoa beans, vines, tree growth checks,
  villagers' farm checks): trunk and crown blocks carry the vanilla tags of their material (`#minecraft:logs`,
  `#minecraft:leaves`, `#minecraft:logs_that_burn`), so they keep working. Cocoa and vines need a full face:
  `getBlockSupportShape` full, like terrain.
- Distant Horizons / Voxy: they read block states; unknown blocks fall back to the material colour via the
  block's map colour (copied from the material).
- Modded trees: logs and leaves are found by tag; a modded log type without a catalogue entry is left as it is.

## Corals (added 2026-12-04)
Vanilla corals don't grow, so they only need the world-generation side: reef features (coral blocks) become round
lumps with the crown catalogue (section 2), coral fans / plants follow them with `PlantModel`. Toggle `round_corals` in
the Ripen tab. Mining gives the vanilla coral block (loot copied).

## Order of work
1. Trunk catalogue + mesh + `TreePass` for trunks only (no branches). Done in 0.5.2 (9 vanilla logs, radius only, no lean yet).
2. Branches and joints.
3. Crown catalogue (decide on decay states after counting memory).
4. Growing trees (mixin).
5. Felling options and fallen bits.

## Risks
- Block-state count (memory, start-up time) — keep each catalogue under ~5 000 states per material family,
  measure with `/ripen stats` and the start-up log.
- Leaf decay rules (distance) with fewer crown blocks than vanilla leaves.
- Performance of the flood fill in dense jungles: bound it, cache the tree model per base position.
