package dev.chysalis.ripen.block;

/** Bit masks of the 625 terrain shapes (Chysalis' view of a {@link TerrainBlock}), built once each. */
public final class TerrainBits {
    private static final byte[][] MASKS = new byte[625][];

    private static final byte[][] HANGING = new byte[625][];

    private TerrainBits() {}

    /** Mask of a floor or ceiling terrain state. */
    public static byte[] mask(net.minecraft.world.level.block.state.BlockState s) {
        int i = TerrainBlock.index(s);
        if (!(s.getBlock() instanceof TerrainBlock t) || !t.hanging()) return mask(i);
        byte[] m = HANGING[i];
        if (m == null) {
            byte[] f = mask(i);
            m = new byte[4096];
            for (int z = 0; z < 16; z++)
                for (int y = 0; y < 16; y++)
                    for (int x = 0; x < 16; x++) m[x + 16 * (y + 16 * z)] = f[x + 16 * (15 - y + 16 * z)];
            HANGING[i] = m;
        }
        return m;
    }

    /** 4096 voxels, index x + 16 * (y + 16 * z), filled up to the bilinear surface at each voxel column's centre. */
    public static byte[] mask(int index) {
        byte[] m = MASKS[index];
        if (m == null) {
            int[] q = TerrainBlock.cornersOf(index);
            int[] c = new int[4];
            for (int k = 0; k < 4; k++) c[k] = q[k] * (16 / TerrainBlock.STEPS);
            m = new byte[4096];
            for (int z = 0; z < 16; z++)
                for (int x = 0; x < 16; x++) {
                    int h = Math.round(TerrainBlock.height(c, (x + 0.5f) / 16f, (z + 0.5f) / 16f));
                    h = Math.max(0, Math.min(16, h));
                    for (int y = 0; y < h; y++) m[x + 16 * (y + 16 * z)] = 1;
                }
            MASKS[index] = m;
        }
        return m;
    }
}
