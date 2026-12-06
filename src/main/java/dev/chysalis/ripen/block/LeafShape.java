package dev.chysalis.ripen.block;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Rounded, chiseled leaves ({@code leaf_shapes = round}). Vanilla leaf blocks stay what they are (decay, drops,
 * shears, tree fellers all work as usual); only their shape is drawn rounded, in quarter-block cells: the crown is
 * a smooth field (trilinear between the centres of the 3x3x3 blocks around, leaves and wood = 1) and a cell is
 * filled where the field is high enough, with a little noise. Corners and edges of the crown round off, the inside
 * stays full. The field is continuous across blocks, so neighbouring leaf blocks agree at their shared faces.
 * <p>
 * The same cells are the bits Chysalis tools see ({@code BlockBits#mask(level, pos, state)}), so a chiseled leaf
 * block keeps its rounded shape.
 */
public final class LeafShape {
    private LeafShape() {}

    public static final int N = 4; // cells per block edge
    private static final float THRESHOLD = 0.42f, NOISE = 0.07f;

    public static boolean isLeaves(BlockState s) {
        return s.getBlock() instanceof LeavesBlock;
    }

    private static float occupancy(BlockState s) {
        if (s.getBlock() instanceof LeavesBlock) return 1f;
        if (s.getBlock() instanceof WoodBlock || s.is(BlockTags.LOGS)) return 1f;
        return 0f;
    }

    /** The 3x3x3 occupancy around pos, index (dx + 1) + 3 * ((dy + 1) + 3 * (dz + 1)). */
    public static float[] around(BlockGetter level, BlockPos pos) {
        float[] o = new float[27];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dz = -1; dz <= 1; dz++)
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++)
                    o[(dx + 1) + 3 * ((dy + 1) + 3 * (dz + 1))] = dx == 0 && dy == 0 && dz == 0 ? 1f
                            : occupancy(level.getBlockState(m.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz)));
        return o;
    }

    /**
     * Filled cells of an extended (N + 2)^3 grid: the block's own N^3 cells plus one layer of the neighbours' cells,
     * index (i + 1) + (N + 2) * ((j + 1) + (N + 2) * (k + 1)) for i, j, k in -1..N.
     */
    public static boolean[] cells(BlockPos pos, float[] o) {
        int e = N + 2;
        boolean[] out = new boolean[e * e * e];
        for (int k = -1; k <= N; k++)
            for (int j = -1; j <= N; j++)
                for (int i = -1; i <= N; i++) {
                    // cell centre in block coordinates (0..1 inside the block)
                    float x = (i + 0.5f) / N, y = (j + 0.5f) / N, z = (k + 0.5f) / N;
                    float f = field(o, x, y, z);
                    long gx = (long) pos.getX() * N + i, gy = (long) pos.getY() * N + j, gz = (long) pos.getZ() * N + k;
                    f += (hash(gx, gy, gz) - 0.5f) * 2f * NOISE;
                    out[(i + 1) + e * ((j + 1) + e * (k + 1))] = f >= THRESHOLD;
                }
        return out;
    }

    /** Trilinear field at (x, y, z) in block coordinates, from block-centre samples (centre of this block at 0.5). */
    private static float field(float[] o, float x, float y, float z) {
        // the sample cell: centres at -0.5, 0.5, 1.5
        int bx = x < 0.5f ? -1 : 0, by = y < 0.5f ? -1 : 0, bz = z < 0.5f ? -1 : 0;
        float tx = x - (bx + 0.5f), ty = y - (by + 0.5f), tz = z - (bz + 0.5f);
        float f = 0f;
        for (int c = 0; c < 8; c++) {
            int ox = c & 1, oy = (c >> 1) & 1, oz = (c >> 2) & 1;
            float w = (ox == 1 ? tx : 1 - tx) * (oy == 1 ? ty : 1 - ty) * (oz == 1 ? tz : 1 - tz);
            int ix = bx + ox, iy = by + oy, iz = bz + oz; // -1..1
            f += w * o[(ix + 1) + 3 * ((iy + 1) + 3 * (iz + 1))];
        }
        return f;
    }

    private static float hash(long x, long y, long z) {
        long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 40) / (float) (1L << 24);
    }

    /** True if every own cell is filled (inside the crown: drawn and chiseled as a plain full block). */
    public static boolean full(boolean[] cells) {
        int e = N + 2;
        for (int k = 0; k < N; k++)
            for (int j = 0; j < N; j++)
                for (int i = 0; i < N; i++) if (!cells[(i + 1) + e * ((j + 1) + e * (k + 1))]) return false;
        return true;
    }

    /** 4096-voxel mask (x + 16 * (y + 16 * z)) of the block's own cells. */
    public static byte[] mask(BlockGetter level, BlockPos pos) {
        boolean[] c = cells(pos, around(level, pos));
        int e = N + 2, s = 16 / N;
        byte[] m = new byte[4096];
        for (int k = 0; k < N; k++)
            for (int j = 0; j < N; j++)
                for (int i = 0; i < N; i++) {
                    if (!c[(i + 1) + e * ((j + 1) + e * (k + 1))]) continue;
                    for (int z = k * s; z < k * s + s; z++)
                        for (int y = j * s; y < j * s + s; y++)
                            for (int x = i * s; x < i * s + s; x++) m[x + 16 * (y + 16 * z)] = 1;
                }
        // never empty: a lone leaf keeps its middle
        boolean any = false;
        for (byte b : m) if (b != 0) {
            any = true;
            break;
        }
        if (!any) for (int z = 4; z < 12; z++) for (int y = 4; y < 12; y++) for (int x = 4; x < 12; x++) m[x + 16 * (y + 16 * z)] = 1;
        return m;
    }
}
