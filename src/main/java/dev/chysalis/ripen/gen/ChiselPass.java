package dev.chysalis.ripen.gen;

import dev.chysalis.ripen.block.TerrainFluid;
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
    public record Write(BlockPos pos, BlockState material, int kind, int[] controls, int top, TerrainFluid fluid) {
        public Write(BlockPos pos, BlockState material, int kind, int[] controls, int top) {
            this(pos, material, kind, controls, top, TerrainFluid.NONE);
        }

        /** Nothing solid: air, or the fluid block when {@link #fluid} is set. */
        public boolean air() {
            return material == null;
        }
    }

    /** What is left of a block when the plant in it is removed: its water (seagrass, kelp) or air. */
    public static BlockState cleared(BlockState plant) {
        return plant.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : plant.getFluidState().createLegacyBlock();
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
        // water / lava over each column: surface y and kind (shores take the level of the water next to them)
        int[] wetTop = new int[w * w];
        int[] wetSurface = new int[w * w]; // fluid surface top in bits for the planner (UNKNOWN: dry)
        TerrainFluid[] wetFluid = new TerrainFluid[w * w];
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
                wetFluid[i] = c.fluid != TerrainFluid.NONE && c.fluidSource ? c.fluid : TerrainFluid.NONE;
                wetTop[i] = c.fluidTop;
                wetSurface[i] = c.fluid != TerrainFluid.NONE && c.material != null ? (c.fluidTop + 1) * 16 : SurfacePlanner.UNKNOWN;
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
        SurfacePlanner.Column[] plan = SurfacePlanner.plan(tops, eligible, rocky, obstacle, wetSurface, x0, z0, seed, o);
        List<Write> writes = new ArrayList<>();
        List<BlockPos> clearAbove = new ArrayList<>();
        List<Write> plants = new ArrayList<>();
        int[] surfaceLow = new int[256];
        for (int j = 0; j < 256; j++) surfaceLow[j] = own[j] != null && own[j].material != null ? own[j].y : Integer.MAX_VALUE;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int j = 0; j < 256; j++) {
            SurfacePlanner.Column pc = plan[j];
            Scanner.Column sc = own[j];
            if (pc == null || sc == null || sc.material == null) continue;
            int x = cp.getMinBlockX() + (j & 15), z = cp.getMinBlockZ() + (j >> 4);
            int ground = sc.y; // the column's top block (a slab / snow layer cell when partial)
            int yLo = Math.floorDiv(pc.min, 16), yHi = Math.floorDiv(pc.max - 1, 16);
            yLo = Math.min(yLo, ground);
            yHi = Math.max(yHi, ground);
            surfaceLow[j] = yLo;
            // the water (or lava) this column's cut and grown blocks hold: its own, or on a shore the highest
            // lake / sea surface next to it (no dry pockets in the bank below the water line)
            TerrainFluid fl = sc.fluid;
            int flTop = sc.fluidTop;
            if (fl == TerrainFluid.NONE) {
                int wi = ((j >> 4) + p) * w + (j & 15) + p;
                for (int dz = -1; dz <= 1; dz++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int n = wi + dz * w + dx;
                        if (wetFluid[n] != TerrainFluid.NONE && (fl == TerrainFluid.NONE || wetTop[n] > flTop)) {
                            fl = wetFluid[n];
                            flTop = wetTop[n];
                        }
                    }
            }
            boolean changed = false;
            // 1. grow into the space above the ground, bottom-up and only while it stays connected to the ground
            //    (never a block floating over a plant or anything else that stays)
            BlockState movedPlant = null;
            int grownTop = ground;
            for (int y = ground + 1; y <= yHi; y++) {
                int base = y * 16;
                boolean allFull = pc.min - base >= 16, allEmpty = pc.max - base <= 0;
                if (allEmpty) break;
                BlockState cur = src.get(x, y, z);
                TerrainFluid here = fl != TerrainFluid.NONE && y <= flTop ? fl : TerrainFluid.NONE;
                BlockState mat = sc.material.defaultBlockState();
                BlockPos pos = new BlockPos(x, y, z);
                Write grow = allFull ? new Write(pos, mat, 0, null, 0)
                        : new Write(pos, mat, Recipes.KIND_FILL, rel(pc.controls, base), pc.top - base, here);
                if (!TerrainWriter.places(grow, cfg)) break; // too thin to become a block here
                boolean free = cur.isAir() || here != TerrainFluid.NONE && cur.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock
                        && TerrainFluid.of(cur.getFluidState().getType()) == here;
                if (!free && y == ground + 1) {
                    if (sc.clearAbove) free = true; // removed anyway
                    else if (!cur.getFluidState().isEmpty() && TerrainFluid.of(cur.getFluidState().getType()) != here) free = false;
                    else if (cur.getBlock() instanceof net.minecraft.world.level.block.DoublePlantBlock) {
                        clearAbove.add(new BlockPos(x, y, z)); // tall grass / tall seagrass: both halves go
                        free = true;
                    } else if (movable(cur)) {
                        movedPlant = cur; // the plant moves up onto the grown block
                        clearAbove.add(new BlockPos(x, y, z));
                        free = true;
                    }
                }
                if (!free) break;
                writes.add(grow);
                grownTop = y;
                changed = true;
            }
            if (movedPlant != null) {
                BlockPos to = new BlockPos(x, grownTop + 1, z);
                BlockState there = src.get(x, grownTop + 1, z);
                boolean fits = movedPlant.getFluidState().isEmpty() ? there.isAir()
                        : there.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock && there.getFluidState().isSource()
                        && there.getFluidState().getType() == movedPlant.getFluidState().getType();
                if (fits && grownTop > ground) plants.add(new Write(to, movedPlant, 0, null, 0));
            }
            // 2. cut the ground block and, on steep slopes, the blocks below it (top-down)
            for (int y = ground; y >= yLo; y--) {
                int base = y * 16;
                boolean allFull = pc.min - base >= 16, allEmpty = pc.max - base <= 0;
                BlockState cur = src.get(x, y, z);
                BlockPos pos = new BlockPos(x, y, z);
                TerrainFluid here = fl != TerrainFluid.NONE && y <= flTop ? fl : TerrainFluid.NONE;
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
                if (allEmpty) writes.add(new Write(pos, null, 0, null, 0, here));
                else writes.add(new Write(pos, mat, Recipes.KIND_CUT, rel(pc.controls, base), pc.top - base, here));
                changed = true;
            }
            if (changed && sc.clearAbove) clearAbove.add(new BlockPos(x, ground + 1, z));
        }
        writes.addAll(plants); // moved plants last, on top of the grown blocks
        if (TreePass.enabled(cfg)) TreePass.plan(src, cp, guards, cfg, writes);
        if (cfg.caves && TerrainWriter.shapes(cfg)) CavePass.plan(src, cp, own, surfaceLow, guards, cfg, seed, writes);
        return new Result(writes, clearAbove, ownTops);
    }

    /** A single-block plant that can move up onto a grown block (short grass, flowers, seagrass, mushrooms). */
    private static boolean movable(BlockState s) {
        if (!s.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) return false;
        if (s.hasBlockEntity() || s.getBlock() instanceof net.minecraft.world.level.block.GrowingPlantBlock) return false; // kelp, vines
        return s.is(RipenTags.RESTS_ON_SLOPE) || s.is(RipenTags.CLEAR_ON_SLOPE) || s.is(RipenTags.RESTS_UNDERWATER);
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
            level.setBlock(pos, solid ? t.materialState() : dev.chysalis.ripen.block.TerrainBlock.fluid(st).block(), Block.UPDATE_CLIENTS);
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
