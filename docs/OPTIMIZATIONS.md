# Optimizations for the Chysalis mods (2026-11-26)

Status key: **done** (in this release), **had** (already in place before), **user** (a setting or mod on the
player's side), **later** (applies, not built yet), **no** (doesn't apply or isn't worth it).
Versions: Chysalis 0.6.0, Ripen 0.4.0.

## Storage and saving
| Optimization | Applies | Status |
|---|---|---|
| Shape catalogue: generated blocks store a shape id in the block state (4 corners x 5 heights = 625 shapes per material) instead of a block entity | yes | done (Ripen) |
| Catalogue shape + stored difference per block | partly | Ripen snaps to the nearest catalogue shape; "Precise" storage keeps exact recipes. A difference layer would need a block entity on most blocks again |
| Vanilla palette compression of block states | yes | done (automatic with the catalogue) |
| Recipe blocks: a few numbers instead of 4096 bits | yes | had (Chysalis 0.5.0, now "Precise" only) |
| Run-length encoded bit grids for player blocks | yes | had |
| One-time heightmap / light check remembered per chiseled block | yes | done (Chysalis) |
| Fewer properties per state (4 small ones instead of one 625-value property, keeps memory per state low) | yes | done |
| Region-file compression setting (LZ4 etc.) | no | user (server.properties `region-file-compression`) |
| Shared design dictionary for repeated player builds on disk | no | rare for player builds; the catalogue covers generated blocks |
| Pebbles as a fixed set of catalogue shapes | yes | later (stage 2 pebbles will use it) |

## World generation
| Optimization | Applies | Status |
|---|---|---|
| Ripen after all other mods' features (one hook before lighting) | yes | had |
| Seam cache instead of locks between chunks | yes | had |
| Planner uses corner bounds instead of sampling 256 curve points per column (twice) | yes | done |
| Write before lighting (no relight afterwards) | yes | had |
| Skip flat columns early | yes | had |
| Limited scan depth | yes | had |
| No block entity creation during generation (catalogue) | yes | done |
| Catalogue storage works without Chysalis installed | yes | done |
| Reusing arrays between chunks (thread-local scratch) | yes | later (small gain) |
| Pre-generation with Chunky | yes | user (compatible, recommended) |
| Ripen lazily when a player first loads a chunk | no | moves the cost into gameplay (stutter) |
| Skip ripening for Distant Horizons-only chunks | no | can't be told apart reliably |
| Parallel generation (C2ME) | yes | user, needs an in-game test |
| Faster noise (Noisium etc.) | yes | user |

## Network
| Optimization | Applies | Status |
|---|---|---|
| No block entity data in chunk packets for generated terrain | yes | done (catalogue) |
| Network compression (Krypton etc.) | yes | user |

## Client rendering
| Optimization | Applies | Status |
|---|---|---|
| No per-frame block entity renderer, everything baked into chunk meshes | yes | had (Chysalis 0.5.1) |
| One cached mesh per catalogue shape and style | yes | done |
| Mesh cache shared by identical player chiseled blocks | yes | had |
| Faces between two terrain blocks never drawn; full neighbours culled | yes | done |
| Planar shapes as one quad | yes | done |
| "Fast" style: corners joined by 1-2 triangles | yes | done |
| "Chunky" / "Terraced": bigger steps for weak PCs (generated blocks only) | yes | done |
| Player chiseled blocks keep every bit | yes | done (styles never touch them) |
| Biome tint as tint index (allows caching) instead of baked colours | yes | done |
| No reflection on the render path of generated terrain | yes | done (catalogue); recipe path still uses it |
| Greedy face merging for player blocks | yes | had |
| Distance level of detail for chiseled blocks | no | chunk meshes aren't rebuilt by distance; far terrain is Distant Horizons' / Voxy's job |
| GPU instancing | no | needs a renderer mod |
| Occlusion culling | yes | user (Sodium); correct occlusion shapes make it work |
| Sodium (Fabric Rendering API) | yes | user, compatible |
| Shader packs (Iris): material IDs for catalogue blocks | partly | later (block.properties entries for ripen:terrain/*) |

## Collision, ticking, light, memory
| Optimization | Applies | Status |
|---|---|---|
| Precomputed collision shape per catalogue state | yes | done |
| Collision from the recipe without building bits | yes | had |
| No random ticks, no ticking block entities | yes | done / had |
| Lazy bit building, soft-referenced mesh cache | yes | had |
| FerriteCore (smaller block state memory: helps with the catalogue's extra states) | yes | user |
| Lithium, ModernFix, ScalableLux | yes | user, compatible |

## Distant Horizons / Voxy
| Optimization | Applies | Status |
|---|---|---|
| Generated terrain readable as normal blocks with the material's texture (no grey LODs) | yes | done (catalogue) |
| Freeze with Distant Horizons | likely | most likely the thousands of block entities per chunk; gone with the catalogue, needs a test |
| DH colour hook for "Precise" terrain | yes | later, only if Precise is used with DH |
