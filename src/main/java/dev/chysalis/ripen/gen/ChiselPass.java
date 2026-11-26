package dev.chysalis.ripen.gen;

import dev.chysalis.ripen.compat.Recipes;
import dev.chysalis.ripen.config.RipenConfig;
import dev.chysalis.ripen.core.Surface;
import dev.chysalis.ripen.core.SurfacePlanner;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import dev.chysalis.ripen.gen.RipenTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The "Chiseled" algorithm: the top of the ground becomes real Chysalis chiseled blocks shaped at bit
 * resolution (see {@link SurfacePlanner}). Each block is a Chysalis recipe block (a few numbers, rebuilt
 * into bits on demand), so a chunk full of them stays cheap to save, load and send.
 */
public final class ChiselPass {
    private ChiselPass() {}

    /**
     * One block to write. {@code controls == null}: a plain block ({@code material}, or air when material is null).
     * Otherwise a recipe block of {@code material} with controls and original top relative to the block's bottom.
     */
    public record Write(BlockPos pos, BlockState material, int kind, int[] controls, int top) {
        public boolean air() {
            return material == null;
        }
    }

    /** Result for one chunk. */
    public record Result(List<Write> writes, List<BlockPos> clearAbove, int[] tops) {}

    // ---- neighbour tops, for seamless borders during multi-threaded generation -----------------------

    /**
     * Column tops of chunks as they were before ripening, published before a chunk writes anything. A
     * neighbour that ripens later reads these instead of the (already chiseled) blocks, so both sides
     * see the same ground no matter which ran first.
     */
    private static final Map<ResourceKey<Level>, Map<Long, int[]>> TOPS = new ConcurrentHashMap<>();
    private static final Queue<Long> ORDER = new ConcurrentLinkedQueue<>();
    private static final int MAX_CACHED = 16384;

    private static Map<Long, int[]> tops(ResourceKey<Level> dim) {
        return TOPS.computeIfAbsent(dim, d -> new ConcurrentHashMap<>());
    }

    public static void publish(ResourceKey<Level> dim, ChunkPos cp, int[] chunkTops) {
        long key = key(cp.getMinBlockX() >> 4, cp.getMinBlockZ() >> 4);
        tops(dim).put(key, chunkTops);
        ORDER.add(key);
        while (ORDER.size() > MAX_CACHED) {
            Long old = ORDER.poll();
            if (old == null) break;
            for (Map<Long, int[]> m : TOPS.values()) m.remove(old);
        }
    }

    private static long key(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xffffffffL);
    }

    public static void clear() {
        TOPS.clear();
        ORDER.clear();
    }

    // ---- planning ---------------------------------------------------------------------------------

    /**
     * @param dim dimension for the neighbour cache, or null to read only blocks (live level, one thread)
     */
    public static Result plan(ColumnSource src, ChunkPos cp, List<BoundingBox> guards, RipenConfig cfg, long seed,
                              ResourceKey<Level> dim) {
        int p = SurfacePlanner.PAD, w = SurfacePlanner.W;
        int x0 = cp.getMinBlockX() - p, z0 = cp.getMinBlockZ() - p;
        int[] tops = new int[w * w];
        boolean[] eligible = new boolean[w * w], rocky = new boolean[w * w], obstacle = new boolean[w * w];
        Scanner.Column[] own = new Scanner.Column[256];
        Scanner.Column col = new Scanner.Column();
        for (int wz = 0; wz < w; wz++)
            for (int wx = 0; wx < w; wx++) {
                int x = x0 + wx, z = z0 + wz, i = wz * w + wx;
                int lx = wx - p, lz = wz - p;
                boolean inside = lx >= 0 && lx < 16 && lz >= 0 && lz < 16;
                Scanner.Column c = inside ? new Scanner.Column() : col;
                Scanner.scan(src, x, z, cfg, c, true);
                tops[i] = c.top16;
                rocky[i] = c.rocky;
                // kept as it is, decided by blocks alone (not by structure guards, which only this chunk knows):
                // the neighbours of both chunks pin their corners to it the same way
                // (only columns on real ground: a log, mushroom or kept plant on top; not water or ravines)
                obstacle[i] = !c.eligible && !c.recipe && c.material != null && c.top16 != SurfacePlanner.UNKNOWN;
                if (inside) {
                    eligible[i] = c.eligible && !c.recipe && c.material != null && !guarded(guards, x, c.y, z);
                    own[lx + 16 * lz] = c;
                }
            }
        // neighbours that already published their tops: use those (their blocks may be chiseled by now)
        if (dim != null) {
            Map<Long, int[]> cache = tops(dim);
            int cx = cp.getMinBlockX() >> 4, cz = cp.getMinBlockZ() >> 4;
            for (int dz = -1; dz <= 1; dz++)
                for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dz == 0) continue;
                    int[] nt = cache.get(key(cx + dx, cz + dz));
                    if (nt == null) continue;
                    int bx = (cx + dx) << 4, bz = (cz + dz) << 4;
                    for (int wz = 0; wz < w; wz++)
                        for (int wx = 0; wx < w; wx++) {
                            int x = x0 + wx - bx, z = z0 + wz - bz;
                            if (x >= 0 && x < 16 && z >= 0 && z < 16) tops[wz * w + wx] = nt[x + 16 * z];
                        }
                }
        }
        int[] ownTops = new int[256];
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) ownTops[x + 16 * z] = tops[(z + p) * w + x + p];

        SurfacePlanner.Options o = new SurfacePlanner.Options(cfg.blocky_patches, cfg.rock_sharpness,
                cfg.cliff_height * 16, cfg.max_depth * 16);
        SurfacePlanner.Column[] plan = SurfacePlanner.plan(tops, eligible, rocky, obstacle, x0, z0, seed, o);
        List<Write> writes = new ArrayList<>();
        List<BlockPos> clearAbove = new ArrayList<>();
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int j = 0; j < 256; j++) {
            SurfacePlanner.Column pc = plan[j];
            Scanner.Column sc = own[j];
            if (pc == null || sc == null || sc.material == null) continue;
            int x = cp.getMinBlockX() + (j & 15), z = cp.getMinBlockZ() + (j >> 4);
            int ground = sc.y; // the column's top block (a slab / snow layer cell when partial)
            boolean plantStays = !sc.clearAbove && !src.get(x, ground + 1, z).isAir();
            int yLo = Math.floorDiv(pc.min, 16), yHi = Math.floorDiv(pc.max - 1, 16);
            yLo = Math.min(yLo, ground);
            yHi = Math.max(yHi, ground);
            boolean changed = false;
            for (int y = yHi; y >= yLo; y--) {
                int base = y * 16;
                // the surface inside a block stays between its corner heights (clamped Catmull-Rom)
                boolean allFull = pc.min - base >= 16, allEmpty = pc.max - base <= 0;
                BlockState cur = src.get(x, y, z);
                BlockPos pos = new BlockPos(x, y, z);
                if (y > ground) {
                    // air above the ground: grow bits (or a whole block) into it
                    if (allEmpty || plantStays && y == ground + 1) continue;
                    if (!cur.isAir() && !(y == ground + 1 && sc.clearAbove)) continue;
                    BlockState mat = sc.material.defaultBlockState();
                    if (allFull) writes.add(new Write(pos, mat, 0, null, 0));
                    else writes.add(new Write(pos, mat, Recipes.KIND_FILL, rel(pc.controls, base), pc.top - base));
                    changed = true;
                } else {
                    // the ground block, or blocks below it: cut away
                    BlockState mat = y == ground ? sc.material.defaultBlockState() : cur;
                    // snow covers the slope: where the surface cuts into the block under a snow layer, that block
                    // turns to snow as well (no grass stripes between snow on snowy slopes)
                    if (y == ground - 1 && sc.partial && sc.material == Blocks.SNOW_BLOCK && !allFull) mat = sc.material.defaultBlockState();
                    // a snow layer or slab that stays (nearly) as thin as it was, on full ground: keep the original
                    if (y == ground && sc.partial && pc.min - base >= 0 && pc.max - base <= 2) continue;
                    if (y < ground && (cur.hasBlockEntity() || cur.is(RipenTags.NEVER) || !cur.canOcclude()
                            || !cur.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
                            || guarded(guards, x, y, z))) break; // don't dig into anything that isn't plain ground
                    if (allFull) {
                        if (y == ground && sc.partial) {
                            writes.add(new Write(pos, mat, 0, null, 0)); // slab / snow becomes the full block
                            changed = true;
                        }
                        continue;
                    }
                    if (allEmpty) writes.add(new Write(pos, null, 0, null, 0));
                    else writes.add(new Write(pos, mat, Recipes.KIND_CUT, rel(pc.controls, base), pc.top - base));
                    changed = true;
                }
            }
            if (changed && sc.clearAbove) clearAbove.add(new BlockPos(x, ground + 1, z));
        }
        return new Result(writes, clearAbove, ownTops);
    }

    private static int[] rel(int[] controls, int base) {
        int[] r = new int[16];
        for (int k = 0; k < 16; k++) r[k] = controls[k] - base;
        return r;
    }

    private static boolean guarded(List<BoundingBox> guards, int x, int y, int z) {
        for (BoundingBox b : guards) if (b.isInside(x, y, z) || b.isInside(x, y + 1, z)) return true;
        return false;
    }

    /** Ripen chiseled terrain on a live level back to full blocks (fill blocks to air). */
    public static boolean restore(Level level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        if (st.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock t) {
            int[] c = dev.chysalis.ripen.block.TerrainBlock.corners(st);
            boolean solid = c[0] + c[1] + c[2] + c[3] >= 32; // at least half full: the ground it was
            level.setBlock(pos, solid ? t.materialState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            return true;
        }
        int kind = Recipes.kind(level, pos);
        if (kind == 0) return false;
        var mats = Recipes.materials(level, pos);
        BlockState to = kind == Recipes.KIND_FILL || mats == null || mats.isEmpty() ? Blocks.AIR.defaultBlockState() : mats.get(0);
        level.setBlock(pos, to, Block.UPDATE_CLIENTS);
        return true;
    }
}
