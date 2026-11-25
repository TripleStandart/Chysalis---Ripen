package dev.chysalis.ripen.core;

/**
 * Decides the chiseled ("Ripen: Chiseled" algorithm) shape of the top of every column of a chunk.
 *
 * <h2>Corners</h2>
 * Every block corner (shared by four columns) gets one height, in bits:
 * <ul>
 *   <li><b>smooth</b> if the four columns' tops differ by at most one block: their average. Gentle ground
 *       becomes a continuous surface at bit resolution, rising and falling in steps of single bits.</li>
 *   <li><b>sharp</b> where the tops differ by two blocks or more (cliffs, mountain walls, trees, buildings),
 *       where a column can't be read, and in "blocky patches" (a low-frequency noise; more often on rock):
 *       each block keeps its own top there, so walls stay vertical, rise straight out of the ground and keep
 *       crisp edges.</li>
 * </ul>
 * A block's surface is a Catmull-Rom patch through the 4x4 corners around it ({@link Surface}). It can cut
 * into the block (lower ground) and grow into the air block above (higher ground), at most one block
 * either way.
 *
 * <p>Pure function of a window of column tops plus the seed: any chunk computes the same corner heights
 * for the same corner, so borders are seamless.
 */
public final class SurfacePlanner {
    /** Columns read around the chunk: corners one block out, and the columns around those. */
    public static final int PAD = 2;
    public static final int W = 16 + 2 * PAD;
    public static final int UNKNOWN = Integer.MIN_VALUE;

    private SurfacePlanner() {}

    /** Settings (all in 0..1). */
    public record Options(float blockyPatches, float rockSharpness) {
        public static final Options DEFAULT = new Options(0.12f, 0.35f);
    }

    /** What happens to one column. Controls are relative to the bottom of the column's top block. */
    public static final class Column {
        /** 16 corner controls (see {@link Surface#heights}) for the top block; null = nothing to do. */
        public int[] controls;
        /** The top block is cut (some bits removed). */
        public boolean cut;
        /** Bits grow into the block above (controls minus 16 for that block). */
        public boolean fill;
        /** The whole top block goes (surface fell a full block). */
        public boolean empty;
    }

    /**
     * @param tops     W x W column tops in blocks (y of the top block + 1), {@link #UNKNOWN} if unreadable
     * @param eligible W x W: column top may be chiseled
     * @param rocky    W x W: column top is rock (more sharp corners there)
     * @param x0 world x of window column 0 (= chunk min x - PAD), z0 likewise
     * @return 256 columns (index x + 16 * z), null entries for untouched columns
     */
    public static Column[] plan(int[] tops, boolean[] eligible, boolean[] rocky, int x0, int z0, long seed, Options o) {
        if (tops.length != W * W) throw new IllegalArgumentException("window must be " + W + "x" + W);
        // corners: index cx + (W+1) * cz, corner (cx, cz) is the north-west corner of window column (cx, cz)
        int cw = W + 1;
        int[] corner = new int[cw * cw];
        boolean[] sharp = new boolean[cw * cw];
        for (int cz = 1; cz < W; cz++)
            for (int cx = 1; cx < W; cx++) {
                int a = tops[(cz - 1) * W + cx - 1], b = tops[(cz - 1) * W + cx], c = tops[cz * W + cx - 1], d = tops[cz * W + cx];
                int i = cz * cw + cx;
                if (a == UNKNOWN || b == UNKNOWN || c == UNKNOWN || d == UNKNOWN) {
                    sharp[i] = true;
                    continue;
                }
                int min = Math.min(Math.min(a, b), Math.min(c, d)), max = Math.max(Math.max(a, b), Math.max(c, d));
                int rock = (rocky[(cz - 1) * W + cx - 1] ? 1 : 0) + (rocky[(cz - 1) * W + cx] ? 1 : 0)
                        + (rocky[cz * W + cx - 1] ? 1 : 0) + (rocky[cz * W + cx] ? 1 : 0);
                float blockyChance = o.blockyPatches() + o.rockSharpness() * rock / 4f;
                boolean blocky = max > min && Noise.value2(seed, x0 + cx, z0 + cz, 6) < blockyChance;
                if (max - min >= 2 || blocky) sharp[i] = true;
                else corner[i] = (a + b + c + d) * 4; // average * 16
            }

        Column[] out = new Column[256];
        int[] ctrl = new int[16];
        for (int z = 0; z < 16; z++)
            for (int x = 0; x < 16; x++) {
                int wx = x + PAD, wz = z + PAD, wi = wz * W + wx;
                if (!eligible[wi]) continue;
                int t = tops[wi];
                int base = (t - 1) * 16;
                boolean any = false;
                // own corners first: a sharp corner keeps the block's own top (vertical walls, crisp edges)
                boolean[] sh = new boolean[16];
                for (int j = 0; j < 4; j++)
                    for (int i = 0; i < 4; i++) {
                        int ci = (wz - 1 + j) * cw + (wx - 1 + i);
                        sh[i + 4 * j] = sharp[ci];
                        ctrl[i + 4 * j] = sharp[ci] ? t * 16 : corner[ci];
                    }
                // outer sharp controls: extrapolate from the two controls inside them on the same line, so a
                // shared edge always sees the same four controls from both blocks (seamless)
                // (also when the line crosses a sharp own corner: the far side of a cliff must not pull on the surface)
                for (int j = 1; j <= 2; j++) {
                    if (sh[4 * j] || sh[1 + 4 * j]) ctrl[4 * j] = 2 * ctrl[1 + 4 * j] - ctrl[2 + 4 * j];
                    if (sh[3 + 4 * j] || sh[2 + 4 * j]) ctrl[3 + 4 * j] = 2 * ctrl[2 + 4 * j] - ctrl[1 + 4 * j];
                }
                for (int i = 0; i < 4; i++) {
                    if (sh[i] || sh[i + 4]) ctrl[i] = 2 * ctrl[i + 4] - ctrl[i + 8];
                    if (sh[i + 12] || sh[i + 8]) ctrl[i + 12] = 2 * ctrl[i + 8] - ctrl[i + 4];
                }
                for (int k = 0; k < 16; k++) {
                    int v = Math.max(base, Math.min(base + 32, ctrl[k]));
                    if (v != t * 16) any = true;
                    ctrl[k] = v - base;
                }
                if (!any) continue;
                int[] h = Surface.heights(ctrl);
                boolean cut = false, fill = false, empty = true;
                for (int k = 0; k < 256; k++) {
                    if (h[k] < 16) cut = true;
                    if (h[k] > 16) fill = true;
                    if (h[k] > 0) empty = false;
                }
                if (!cut && !fill) continue;
                Column col = new Column();
                col.controls = ctrl.clone();
                col.cut = cut;
                col.fill = fill;
                col.empty = empty;
                out[x + 16 * z] = col;
            }
        return out;
    }
}
