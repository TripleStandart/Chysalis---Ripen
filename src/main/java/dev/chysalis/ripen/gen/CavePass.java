package dev.chysalis.ripen.gen;

import dev.chysalis.ripen.block.CeilingBlock;
import dev.chysalis.ripen.block.RipenBlocks;
import dev.chysalis.ripen.block.TerrainBlock;
import dev.chysalis.ripen.config.RipenConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.List;

/**
 * Caves (chiseled algorithm, catalogue storage): cave floors are rounded off where they step up or down and curve
 * up into the walls, cave roofs get rough, rounded hanging shapes ({@link CeilingBlock}). Purely local: each floor
 * or roof block looks at its 8 neighbours one block up and down, so it works for any number of caves stacked above
 * each other and never digs or grows more than one block. Ores, structures, fluids and block entities are left alone.
 */
final class CavePass {
    private CavePass() {}

    /** Neighbour offsets around a corner: corner (cx, cz) in {0,1}^2 touches these columns. */
    private static final int[][] AROUND = {{-1, -1}, {0, -1}, {-1, 0}, {0, 0}};

    /** @param surfaceLow per column, the lowest y the surface pass writes (or the ground y); caves stay below it */
    static void plan(ColumnSource src, ChunkPos cp, Scanner.Column[] own, int[] surfaceLow, List<BoundingBox> guards, RipenConfig cfg,
                     long seed, List<ChiselPass.Write> writes) {
        int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ();
        int minY = src.minY();
        // highest y the cave pass may touch per column: well below the surface the surface pass shapes
        int[] limit = new int[256];
        int maxLimit = Integer.MIN_VALUE;
        for (int j = 0; j < 256; j++) {
            Scanner.Column c = own[j];
            int top = src.top(x0 + (j & 15), z0 + (j >> 4));
            if (top == ColumnSource.UNKNOWN) {
                limit[j] = Integer.MIN_VALUE;
                continue;
            }
            int ground = c != null && c.material != null ? c.y : top - 1;
            limit[j] = Math.min(Math.min(ground, top - 1), surfaceLow[j]) - 1; // cave writes stay below the surface pass
            maxLimit = Math.max(maxLimit, limit[j]);
        }
        if (maxLimit == Integer.MIN_VALUE) return;
        int rough = cfg.cave_roofs ? cfg.cave_roughness : 0;
        for (int sy = minY >> 4; sy <= maxLimit >> 4; sy++) {
            LevelChunkSection sec = src.section(x0, sy, z0);
            if (sec != null && (sec.hasOnlyAir() || !sec.maybeHas(BlockState::isAir))) continue; // all rock or all sky
            int yA = Math.max(minY + 1, sy << 4), yB = (sy << 4) + 15;
            // fluids anywhere near: check each candidate's surroundings (else skip those reads)
            LevelChunkSection up = src.section(x0, sy + 1, z0), down = src.section(x0, sy - 1, z0);
            boolean fluidNear = sec == null || sec.hasFluid() || up == null || up.hasFluid() || down == null || down.hasFluid();
            for (int j = 0; j < 256; j++) {
                int lx = j & 15, lz = j >> 4, x = x0 + lx, z = z0 + lz;
                if (limit[j] == Integer.MIN_VALUE) continue;
                int lim = Math.min(yB, limit[j] - 1);
                boolean checkWet = fluidNear || lx == 0 || lx == 15 || lz == 0 || lz == 15;
                for (int y = yA; y <= lim; y++) {
                    BlockState s = sec != null ? sec.getBlockState(lx, y & 15, lz) : src.get(x, y, z);
                    if (s.isAir() || !plain(s)) continue;
                    if (src.get(x, y + 1, z).isAir()) floor(src, x, y, z, s, guards, checkWet, writes);
                    else if (cfg.cave_roofs && src.get(x, y - 1, z).isAir()) roof(src, x, y, z, s, guards, rough, seed, checkWet, writes);
                }
            }
        }
    }

    /** Plain natural ground: full block, no block entity, not #ripen:never (ores, structure blocks). */
    private static boolean plain(BlockState s) {
        return !s.hasBlockEntity() && !s.is(RipenTags.NEVER) && s.getFluidState().isEmpty()
                && !(s.getBlock() instanceof TerrainBlock)
                && s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    /** Counts as rock for the neighbour heights (full blocks, mostly full terrain, fluids: never round towards those). */
    private static boolean solid(BlockState s) {
        if (s.isAir()) return false;
        if (s.getBlock() instanceof TerrainBlock) {
            int[] c = TerrainBlock.corners(s);
            return c[0] + c[1] + c[2] + c[3] >= 32;
        }
        return !s.getFluidState().isEmpty() || s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
                || !s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }

    private static boolean wet(ColumnSource src, int x, int y, int z) {
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = 0; dy <= 1; dy++)
                    if (!src.get(x + dx, y + dy, z + dz).getFluidState().isEmpty()) return true;
        return false;
    }

    // ---- floors ---------------------------------------------------------------------------------------

    /**
     * The fluid of a pool beside a floor block at y (source blocks at the same level), NONE if there is none, null if
     * the floor shouldn't be touched (fluid above the floor's level, flowing fluid, water and lava both).
     */
    private static dev.chysalis.ripen.block.TerrainFluid poolFluid(ColumnSource src, int x, int y, int z) {
        var found = dev.chysalis.ripen.block.TerrainFluid.NONE;
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++) {
                if (!src.get(x + dx, y + 1, z + dz).getFluidState().isEmpty()) return null;
                var fs = src.get(x + dx, y, z + dz).getFluidState();
                if (fs.isEmpty()) continue;
                var f = dev.chysalis.ripen.block.TerrainFluid.of(fs.getType());
                if (!fs.isSource() || f == dev.chysalis.ripen.block.TerrainFluid.NONE || found != dev.chysalis.ripen.block.TerrainFluid.NONE && found != f)
                    return null;
                found = f;
            }
        return found;
    }

    /** Floor height of a column next to a floor block at y, relative to that block's top, in bits (-16..16). */
    private static int floorHeight(ColumnSource src, int x, int y, int z) {
        if (solid(src.get(x, y + 1, z))) return 16; // a step up or a wall: the floor curves up into it
        BlockState here = src.get(x, y, z);
        if (!here.getFluidState().isEmpty() && here.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) return -16; // a pool
        if (solid(here)) return 0;
        return -16; // a step down or a drop
    }

    private static void floor(ColumnSource src, int x, int y, int z, BlockState s, List<BoundingBox> guards, boolean checkWet,
                              List<ChiselPass.Write> writes) {
        TerrainBlock t = RipenBlocks.terrain(s.getBlock());
        if (t == null || guarded(guards, x, y, z)) return;
        // a pool next to the floor: the floor rounds down into it and the cut part holds its fluid
        dev.chysalis.ripen.block.TerrainFluid fl = checkWet ? poolFluid(src, x, y, z) : dev.chysalis.ripen.block.TerrainFluid.NONE;
        if (fl == null) return; // mixed or flowing fluids around: leave it
        int[] h = new int[9];
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++)
                h[(dz + 1) * 3 + dx + 1] = dx == 0 && dz == 0 ? 0 : floorHeight(src, x + dx, y, z + dz);
        int[] corner = corners(h);
        // the floor block itself: cut where neighbours are lower
        int[] cut = new int[4], grow = new int[4];
        boolean anyCut = false, anyGrow = false;
        for (int k = 0; k < 4; k++) {
            cut[k] = TerrainBlock.step(Math.max(0, Math.min(16, 16 + corner[k])));
            grow[k] = TerrainBlock.step(Math.max(0, Math.min(16, corner[k])));
            anyCut |= cut[k] < TerrainBlock.STEPS;
            anyGrow |= grow[k] > 0;
        }
        BlockPos pos = new BlockPos(x, y, z);
        if (anyCut) {
            if (cut[0] + cut[1] + cut[2] + cut[3] == 0) writes.add(new ChiselPass.Write(pos, null, 0, null, 0, fl));
            else writes.add(new ChiselPass.Write(pos, TerrainBlock.withFluid(t.withCorners(cut[0], cut[1], cut[2], cut[3]), fl), 0, null, 0));
        }
        // the cell above: grows where neighbours are higher (only with headroom left: two free blocks above it)
        if (anyGrow && !anyCut && fl == dev.chysalis.ripen.block.TerrainFluid.NONE && src.get(x, y + 2, z).isAir() && src.get(x, y + 3, z).isAir() && !guarded(guards, x, y + 1, z))
            writes.add(new ChiselPass.Write(pos.above(), t.withCorners(grow[0], grow[1], grow[2], grow[3]), 0, null, 0));
    }

    // ---- roofs ----------------------------------------------------------------------------------------

    /** Roof depth of a column next to a roof block at y, relative to that block's bottom, in bits (-16..16). */
    private static int roofDepth(ColumnSource src, int x, int y, int z) {
        if (solid(src.get(x, y - 1, z))) return 16; // the roof steps down, or a wall
        if (solid(src.get(x, y, z))) return 0;
        return -16; // the roof steps up
    }

    private static void roof(ColumnSource src, int x, int y, int z, BlockState s, List<BoundingBox> guards, int rough, long seed,
                             boolean checkWet, List<ChiselPass.Write> writes) {
        CeilingBlock t = RipenBlocks.ceiling(s.getBlock());
        BlockState above = src.get(x, y + 1, z); // a roof one block thick (its top is the surface) stays: its top is flat
        if (!above.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) return;
        if (t == null || guarded(guards, x, y - 1, z) || checkWet && wet(src, x, y - 1, z)) return;
        int[] h = new int[9];
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++)
                h[(dz + 1) * 3 + dx + 1] = dx == 0 && dz == 0 ? 0 : roofDepth(src, x + dx, y, z + dz);
        int[] corner = corners(h);
        // unevenness per corner, the same for every block sharing the corner
        for (int k = 0; k < 4; k++) {
            int cx = x + (k & 1), cz = z + (k >> 1);
            corner[k] += rough == 0 ? 0 : noise(seed, cx, y, cz, rough);
        }
        int[] cut = new int[4], hang = new int[4];
        boolean anyCut = false, anyHang = false;
        for (int k = 0; k < 4; k++) {
            cut[k] = TerrainBlock.step(Math.max(0, Math.min(16, 16 + corner[k])));
            hang[k] = TerrainBlock.step(Math.max(0, Math.min(16, corner[k])));
            anyCut |= cut[k] < TerrainBlock.STEPS;
            anyHang |= hang[k] > 0;
        }
        BlockPos pos = new BlockPos(x, y, z);
        if (anyCut && cut[0] + cut[1] + cut[2] + cut[3] > 0) // never open a hole into the rock above
            writes.add(new ChiselPass.Write(pos, t.withCorners(cut[0], cut[1], cut[2], cut[3]), 0, null, 0));
        // the cell below hangs down where the roof is lower around it (with room to walk under it)
        if (anyHang && !anyCut && src.get(x, y - 2, z).isAir() && src.get(x, y - 3, z).isAir() && !guarded(guards, x, y - 1, z))
            writes.add(new ChiselPass.Write(pos.below(), t.withCorners(hang[0], hang[1], hang[2], hang[3]), 0, null, 0));
    }

    // ---- shared ---------------------------------------------------------------------------------------

    /**
     * Corner heights (nw, ne, sw, se) from the 3x3 neighbour heights (index (dz + 1) * 3 + dx + 1): the average of
     * the four columns meeting at each corner.
     */
    private static int[] corners(int[] h) {
        int[] c = new int[4];
        for (int k = 0; k < 4; k++) {
            int cx = k & 1, cz = k >> 1, sum = 0;
            for (int[] a : AROUND) sum += h[(cz + a[1] + 1) * 3 + cx + a[0] + 1];
            c[k] = Math.round(sum / 4f);
        }
        return c;
    }

    private static int noise(long seed, int x, int y, int z, int amp) {
        long hsh = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L);
        hsh = (hsh ^ (hsh >>> 31)) * 0xBF58476D1CE4E5B9L;
        hsh ^= hsh >>> 29;
        return (int) Math.floorMod(hsh, 2L * amp + 1) - amp;
    }

    private static boolean guarded(List<BoundingBox> guards, int x, int y, int z) {
        for (BoundingBox b : guards) if (b.isInside(x, y, z)) return true;
        return false;
    }
}
