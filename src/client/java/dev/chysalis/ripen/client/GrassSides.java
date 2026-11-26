package dev.chysalis.ripen.client;

import dev.chysalis.ripen.Ripen;
import dev.chysalis.ripen.block.TerrainBlock;
import dev.chysalis.ripen.config.RipenConfig;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.AtlasIds;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * "Natural grass sides": instead of every grass block showing the same green band on its side (stripes on
 * terraced hills), each exposed side shows one of five levels, chosen from the blocks around it:
 * 0 dirt, 1-3 dirt with evenly scattered grass tufts (Ripen's own overlays, tinted like vanilla grass),
 * 4 full grass. Down a wall the grass thins out block by block (the bottom of a high wall is dirt); single
 * steps stay mostly green; blocks under an overhang stay nearly bare. The level is smoothed with the
 * neighbouring blocks along the same wall, so plateaus blend in. Vanilla grass blocks and Ripen's grass
 * terrain both use it; client setting {@code grass_sides} ("natural" / "vanilla").
 */
final class GrassSides {
    private GrassSides() {}

    static final int VARIANTS = 3;
    private static final TextureAtlasSprite[][] SPRITES = new TextureAtlasSprite[4][VARIANTS];
    private static volatile boolean loaded, warned;

    static void clear() {
        loaded = false;
        TEMPLATES.clear();
    }

    static boolean enabled() {
        return !"vanilla".equals(RipenConfig.defaults().grass_sides);
    }

    static boolean isGrass(BlockState material) {
        return material.is(Blocks.GRASS_BLOCK);
    }

    private static TextureAtlasSprite sprite(int level, int variant) {
        if (!loaded) {
            synchronized (SPRITES) {
                if (!loaded) {
                    var atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
                    for (int l = 1; l <= 3; l++)
                        for (int v = 0; v < VARIANTS; v++) SPRITES[l][v] = atlas.getSprite(Ripen.id("block/grass_side_" + l + "_" + v));
                    loaded = true;
                }
            }
        }
        return SPRITES[level][variant];
    }

    // ---- level ------------------------------------------------------------------------------------

    /** Blocks that make up a wall (anything with collision). */
    private static boolean wall(BlockAndTintGetter v, BlockPos p, BlockState s) {
        return !s.isAir() && !s.getCollisionShape(v, p).isEmpty();
    }

    /** The face towards d is open (air, plants, slopes: anything that isn't a full block). */
    private static boolean open(BlockAndTintGetter v, BlockPos p, Direction d) {
        BlockPos n = p.relative(d);
        return !v.getBlockState(n).isCollisionShapeFullBlock(v, n);
    }

    /** How far a wall is followed up and down (blocks of height). */
    private static final int REACH = 6;
    /** Horizontal offset allowed per block of height: slopes down to 1:2 (stairs of 2-deep steps) count as a wall. */
    private static final int SLANT = 2;

    /**
     * Height of the wall that continues from this block upwards (dir = +1, stepping back, away from the face) or
     * downwards (dir = -1, stepping forward). A block straight above / below counts 1; a step that is set back
     * (a slanted wall, stairs) counts half, so a staircase greens up more slowly than a straight wall.
     */
    private static float follow(BlockAndTintGetter v, BlockPos pos, Direction d, int dir) {
        Direction horizontal = dir > 0 ? d.getOpposite() : d;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        float height = 0;
        int offset = 0;
        for (int k = 1; k <= REACH; k++) {
            boolean found = false;
            for (int j = 0; j <= SLANT; j++) {
                m.set(pos).move(0, dir * k, 0).move(horizontal, offset + j);
                if (wall(v, m, v.getBlockState(m)) && open(v, m, d)) {
                    offset += j;
                    height += j == 0 ? 1f : 0.5f;
                    found = true;
                    break;
                }
            }
            if (!found) break;
        }
        return height;
    }

    /** Level of this block's side towards d, before smoothing. */
    private static int raw(BlockAndTintGetter v, BlockPos pos, Direction d) {
        float above = follow(v, pos, d, 1), below = follow(v, pos, d, -1);
        boolean covered = false;
        if (above == 0) {
            BlockPos up = pos.above();
            BlockState us = v.getBlockState(up);
            covered = us.isCollisionShapeFullBlock(v, up) && !(us.getBlock() instanceof TerrainBlock); // under an overhang
        }
        // greener towards the top of a wall, dirt at the bottom of high walls
        int level = Math.round(Math.min(4 - above, 3 + below));
        if (covered) level = Math.min(level, 1);
        return Math.max(0, Math.min(4, level));
    }

    /** Smoothed level (the same wall's neighbours to the left and right count half). */
    static int level(BlockAndTintGetter v, BlockPos pos, Direction d) {
        int self = raw(v, pos, d);
        int sum = 2 * self;
        for (Direction s : new Direction[]{d.getClockWise(), d.getCounterClockWise()}) {
            BlockPos n = pos.relative(s);
            BlockState ns = v.getBlockState(n);
            sum += wall(v, n, ns) && open(v, n, d) ? raw(v, n, d) : self;
        }
        return Math.round(sum / 4f);
    }

    // ---- emission ---------------------------------------------------------------------------------

    /** Vertical quad on face d between edge points a and b (see {@link Faces#sideQuad}) at the given level. */
    static void side(QuadEmitter e, Mesh grassFaces, Direction d, float[] a, float[] b, float ta, float tb, float ba, float bb,
                     int level, int variant) {
        boolean swap = d == Direction.NORTH || d == Direction.EAST;
        float[] L = swap ? b : a, R = swap ? a : b;
        float tl = swap ? tb : ta, tr = swap ? ta : tb, bl = swap ? bb : ba, br = swap ? ba : bb;
        float[] q = {L[0], tl, L[1], L[0], bl, L[1], R[0], br, R[1], R[0], tr, R[1]};
        face(e, grassFaces, d, q, level, variant);
    }

    /** A side polygon (4 vertices, vanilla order of face d) of a grass block at the given level. */
    static void face(QuadEmitter e, Mesh grassFaces, Direction d, float[] p, int level, int variant) {
        boolean flip = variant >= VARIANTS;
        Mesh[] t = templates(grassFaces, d);
        Mesh dirt = t[0], top = t[1], overlay = t[2];
        if (overlay == null && level > 0 && level < 4) level = level >= 2 ? 4 : 0; // resource pack without an overlay
        if (level == 4 && top != null) {
            put(e, top, d, p, null, false);
            return;
        }
        if (dirt != null) put(e, dirt, d, p, null, false);
        if (level <= 0 || overlay == null) return;
        try {
            TextureAtlasSprite s = sprite(level, variant % VARIANTS);
            put(e, overlay, d, p, new float[]{s.getU0(), s.getU1(), s.getV0(), s.getV1()}, flip);
        } catch (RuntimeException ex) {
            if (!warned) {
                warned = true;
                Ripen.LOG.error("Ripen: grass side textures missing; using plain dirt sides", ex);
            }
        }
    }

    private static final java.util.Map<Mesh, Mesh[][]> TEMPLATES = new java.util.concurrent.ConcurrentHashMap<>();

    /** Single-quad meshes of the material: [dirt (down face), grass top (up face), side overlay (tinted, facing d)]. */
    private static Mesh[] templates(Mesh faces, Direction d) {
        Mesh[][] all = TEMPLATES.get(faces);
        if (all == null) {
            all = new Mesh[6][];
            for (Direction side : Direction.Plane.HORIZONTAL) {
                Mesh[] out = new Mesh[3];
                faces.forEach(q -> {
                    int slot = q.nominalFace() == Direction.DOWN ? 0 : q.nominalFace() == Direction.UP ? 1
                            : q.nominalFace() == side && q.tintIndex() >= 0 ? 2 : -1;
                    if (slot < 0 || out[slot] != null) return;
                    var mm = net.fabricmc.fabric.api.client.renderer.v1.Renderer.get().mutableMesh();
                    mm.emitter().copyFrom(q).emit();
                    out[slot] = mm.immutableCopy();
                });
                all[side.ordinal()] = out;
            }
            TEMPLATES.put(faces, all);
        }
        return all[d.ordinal()];
    }

    /**
     * Copies the template quad (sprite, layer, tint index, flags) onto polygon p with planar side UVs, inside uv
     * bounds {u0, u1, v0, v1} (null: the template's own sprite).
     */
    private static void put(QuadEmitter e, Mesh template, Direction d, float[] p, float[] uvIn, boolean flip) {
        template.forEach(q -> {
            float[] uv = uvIn;
            if (uv == null) {
                float u0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v0 = Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
                for (int i = 0; i < 4; i++) {
                    u0 = Math.min(u0, q.u(i));
                    u1 = Math.max(u1, q.u(i));
                    v0 = Math.min(v0, q.v(i));
                    v1 = Math.max(v1, q.v(i));
                }
                uv = new float[]{u0, u1, v0, v1};
            }
            e.copyFrom(q);
            for (int i = 0; i < 4; i++) {
                float px = p[i * 3], py = p[i * 3 + 1], pz = p[i * 3 + 2];
                float fu = switch (d) {
                    case NORTH -> 1 - px;
                    case SOUTH -> px;
                    case WEST -> pz;
                    default -> 1 - pz;
                };
                if (flip) fu = 1 - fu;
                float fv = 1 - py; // continuous between stacked blocks
                e.pos(i, px, py, pz);
                e.uv(i, uv[0] + (uv[1] - uv[0]) * clamp01(fu), uv[2] + (uv[3] - uv[2]) * clamp01(fv));
            }
            e.nominalFace(d);
            e.cullFace(null);
            e.emit();
        });
    }

    /** Per-position variation: one of 3 tuft layouts, mirrored or not (0..5), so neighbours never repeat exactly. */
    static int variant(BlockPos pos, Direction d) {
        long h = (pos.asLong() + d.ordinal()) * 0x9E3779B97F4A7C15L;
        return (int) Long.remainderUnsigned(h >>> 17, 2L * VARIANTS);
    }

    private static float clamp01(float f) {
        return f < 0 ? 0 : f > 1 ? 1 : f;
    }

    /** Ripen's terrain blocks of grass and vanilla grass: do they use natural sides? */
    static boolean applies(Block block) {
        return block == Blocks.GRASS_BLOCK || block instanceof TerrainBlock t && isGrass(t.materialState());
    }
}
