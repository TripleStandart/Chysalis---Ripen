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

    /** One block to write. */
    public record Write(BlockPos pos, BlockState material, int kind, int[] controls, boolean air) {}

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
        boolean[] eligible = new boolean[w * w], rocky = new boolean[w * w];
        int[] groundY = new int[256];
        boolean[] clear = new boolean[256];
        Block[] material = new Block[256];
        Scanner.Column col = new Scanner.Column();
        for (int wz = 0; wz < w; wz++)
            for (int wx = 0; wx < w; wx++) {
                int x = x0 + wx, z = z0 + wz, i = wz * w + wx;
                Scanner.scan(src, x, z, cfg, col);
                tops[i] = col.eff == dev.chysalis.ripen.core.Planner.UNKNOWN ? SurfacePlanner.UNKNOWN : col.eff + 1;
                rocky[i] = col.rocky;
                int lx = wx - p, lz = wz - p;
                if (lx >= 0 && lx < 16 && lz >= 0 && lz < 16) {
                    boolean ok = col.eligible && !col.recipe && !guarded(guards, x, col.y, z);
                    eligible[i] = ok;
                    int j = lx + 16 * lz;
                    groundY[j] = col.y;
                    clear[j] = col.clearAbove;
                    material[j] = ok ? col.material : null;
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
        int[] own = new int[256];
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) own[x + 16 * z] = tops[(z + p) * w + x + p];

        SurfacePlanner.Options o = new SurfacePlanner.Options(cfg.blocky_patches, cfg.rock_sharpness);
        SurfacePlanner.Column[] plan = SurfacePlanner.plan(tops, eligible, rocky, x0, z0, seed, o);
        List<Write> writes = new ArrayList<>();
        List<BlockPos> clearAbove = new ArrayList<>();
        for (int j = 0; j < 256; j++) {
            SurfacePlanner.Column c = plan[j];
            if (c == null || material[j] == null) continue;
            BlockPos pos = new BlockPos(cp.getMinBlockX() + (j & 15), groundY[j], cp.getMinBlockZ() + (j >> 4));
            BlockState mat = material[j].defaultBlockState();
            boolean plantStays = !clear[j] && !src.get(pos.getX(), pos.getY() + 1, pos.getZ()).isAir();
            if (c.empty) writes.add(new Write(pos, mat, 0, null, true));
            else if (c.cut) writes.add(new Write(pos, mat, Recipes.KIND_CUT, c.controls, false));
            if (c.fill && !plantStays) {
                int[] up = new int[16];
                for (int k = 0; k < 16; k++) up[k] = c.controls[k] - 16;
                if (anyAbove(up)) writes.add(new Write(pos.above(), mat, Recipes.KIND_FILL, up, false));
            }
            if (clear[j] && (c.cut || c.fill || c.empty)) clearAbove.add(pos.above());
        }
        return new Result(writes, clearAbove, own);
    }

    private static boolean anyAbove(int[] controls) {
        for (int h : Surface.heights(controls)) if (h > 0) return true;
        return false;
    }

    private static boolean guarded(List<BoundingBox> guards, int x, int y, int z) {
        for (BoundingBox b : guards) if (b.isInside(x, y, z) || b.isInside(x, y + 1, z)) return true;
        return false;
    }

    /** Ripen chiseled terrain on a live level back to full blocks (fill blocks to air). */
    public static boolean restore(Level level, BlockPos pos) {
        int kind = Recipes.kind(level, pos);
        if (kind == 0) return false;
        var mats = Recipes.materials(level, pos);
        BlockState to = kind == Recipes.KIND_FILL || mats == null || mats.isEmpty() ? Blocks.AIR.defaultBlockState() : mats.get(0);
        level.setBlock(pos, to, Block.UPDATE_CLIENTS);
        return true;
    }
}
