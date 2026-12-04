package dev.chysalis.ripen.core;

/**
 * Decides the chiseled ("Ripen: Chiseled" algorithm) surface of every column of a chunk. All heights are in
 * bits (1/16 block), absolute: a full block whose top is at y = 70 has top 70 * 16; a bottom slab at y = 70
 * has top 70 * 16 + 8, a snow layer of 3 on it ... and so on.
 *
 * <h2>Corners</h2>
 * Every block corner (shared by four columns) gets one height:
 * <ul>
 *   <li><b>smooth</b> if the four columns' tops differ by less than {@code cliff} bits: their average. Hills,
 *       steps of one to three blocks, slabs and snow layers become one continuous surface at bit resolution.</li>
 *   <li><b>sharp</b> where they differ by {@code cliff} or more (mountain walls, cliffs, trees, buildings),
 *       where a column can't be read, and in rare "blocky patches" (a low-frequency noise; a bit more often on
 *       rock): each block keeps its own top there, so walls stay vertical and rise straight out of the ground.</li>
 * </ul>
 * A block column's surface is a Catmull-Rom patch through the 4x4 corners around it ({@link Surface}). It may lie
 * up to {@code depth} bits below or above the column's top: the pass then cuts blocks away or grows bits into
 * the air above.
 *
 * <p>Pure function of a window of column tops plus the seed: any chunk computes the same corner heights for the
 * same corner, so borders are seamless.
 */
public final class SurfacePlanner {
    /** Columns read around the chunk: corners one block out, and the columns around those. */
    public static final int PAD = 2;
    public static final int W = 16 + 2 * PAD;
    public static final int UNKNOWN = Integer.MIN_VALUE;

    private SurfacePlanner() {}

    /**
     * @param blockyPatches share (0..1) of gentle corners that stay sharp, for variety
     * @param rockSharpness extra share (0..1) on rock
     * @param cliff         height difference (bits) from which a corner is a wall
     * @param depth         how far (bits) the surface may move from a column's top
     */
    public record Options(float blockyPatches, float rockSharpness, int cliff, int depth) {
        public static final Options DEFAULT = new Options(0.03f, 0.15f, 4 * 16, 2 * 16);
    }

    /** What happens to one column. */
    public static final class Column {
        /** 16 corner controls, absolute bits (see {@link Surface#heights}). */
        public int[] controls;
        /** The column's top before ripening (absolute bits). */
        public int top;
        /** Lowest / highest surface height in the column (absolute bits). */
        public int min, max;
    }

    /**
     * @param tops     W x W column tops in bits, {@link #UNKNOWN} if unreadable
     * @param eligible W x W: column top may be chiseled
     * @param rocky    W x W: column top is rock (more sharp corners there)
     * @param x0 world x of window column 0 (= chunk min x - PAD), z0 likewise
     * @return 256 columns (index x + 16 * z), null entries for untouched columns
     */
    public static Column[] plan(int[] tops, boolean[] eligible, boolean[] rocky, int x0, int z0, long seed, Options o) {
        return plan(tops, eligible, rocky, null, x0, z0, seed, o);
    }

    /**
     * @param obstacle W x W (or null): columns that stay as they are (a log, mushroom or plant kept on full ground,
     *                 water, anything that isn't ripened). Corners touching one are pinned to its top, so the
     *                 smoothed neighbours meet the full block's edge exactly instead of leaving a triangular wall.
     *                 Must be a pure function of the blocks (both chunks of a border compute the same).
     */
    public static Column[] plan(int[] tops, boolean[] eligible, boolean[] rocky, boolean[] obstacle, int x0, int z0, long seed, Options o) {
        return plan(tops, eligible, rocky, obstacle, null, x0, z0, seed, o);
    }

    /**
     * @param wet W x W (or null): fluid surface top (bits) of columns under water / lava, UNKNOWN for dry ones. At a
     *            corner where dry land meets water, the water columns count at their surface for the wall test (a
     *            low bank is no cliff just because the bed is deep) and one block below the surface for the height
     *            (the bank slopes into the water instead of standing as a wall).
     */
    public static Column[] plan(int[] tops, boolean[] eligible, boolean[] rocky, boolean[] obstacle, int[] wet, int x0, int z0,
                                long seed, Options o) {
        if (tops.length != W * W) throw new IllegalArgumentException("window must be " + W + "x" + W);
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
                if (wet != null) {
                    int[] idx = {(cz - 1) * W + cx - 1, (cz - 1) * W + cx, cz * W + cx - 1, cz * W + cx};
                    int nWet = 0;
                    for (int k : idx) if (wet[k] != UNKNOWN) nWet++;
                    if (nWet > 0 && nWet < 4) {
                        int[] v = {a, b, c, d}, test = {a, b, c, d};
                        for (int k = 0; k < 4; k++)
                            if (wet[idx[k]] != UNKNOWN) {
                                test[k] = wet[idx[k]];
                                v[k] = Math.max(v[k], wet[idx[k]] - 16);
                            }
                        int tmin = Math.min(Math.min(test[0], test[1]), Math.min(test[2], test[3]));
                        int tmax = Math.max(Math.max(test[0], test[1]), Math.max(test[2], test[3]));
                        if (tmax - tmin >= o.cliff()) sharp[i] = true;
                        else corner[i] = Math.round((v[0] + v[1] + v[2] + v[3]) / 4f);
                        continue;
                    }
                }
                int min = Math.min(Math.min(a, b), Math.min(c, d)), max = Math.max(Math.max(a, b), Math.max(c, d));
                int pin = Integer.MIN_VALUE; // highest top of an obstacle at this corner
                if (obstacle != null) {
                    if (obstacle[(cz - 1) * W + cx - 1]) pin = Math.max(pin, a);
                    if (obstacle[(cz - 1) * W + cx]) pin = Math.max(pin, b);
                    if (obstacle[cz * W + cx - 1]) pin = Math.max(pin, c);
                    if (obstacle[cz * W + cx]) pin = Math.max(pin, d);
                }
                if (pin != Integer.MIN_VALUE) {
                    if (max - min >= o.cliff()) sharp[i] = true;
                    else corner[i] = pin;
                    continue;
                }
                int rock = (rocky[(cz - 1) * W + cx - 1] ? 1 : 0) + (rocky[(cz - 1) * W + cx] ? 1 : 0)
                        + (rocky[cz * W + cx - 1] ? 1 : 0) + (rocky[cz * W + cx] ? 1 : 0);
                float blockyChance = o.blockyPatches() + o.rockSharpness() * rock / 4f;
                boolean blocky = max - min >= 16 && Noise.value2(seed, x0 + cx, z0 + cz, 6) < blockyChance;
                if (max - min >= o.cliff() || blocky) sharp[i] = true;
                else corner[i] = Math.round((a + b + c + d) / 4f);
            }

        Column[] out = new Column[256];
        int[] ctrl = new int[16];
        boolean[] sh = new boolean[16];
        for (int z = 0; z < 16; z++)
            for (int x = 0; x < 16; x++) {
                int wx = x + PAD, wz = z + PAD, wi = wz * W + wx;
                if (!eligible[wi]) continue;
                int t = tops[wi];
                // own corners: a sharp corner keeps the block's own top (vertical walls, crisp edges)
                for (int j = 0; j < 4; j++)
                    for (int i = 0; i < 4; i++) {
                        int ci = (wz - 1 + j) * cw + (wx - 1 + i);
                        sh[i + 4 * j] = sharp[ci];
                        ctrl[i + 4 * j] = sharp[ci] ? t : corner[ci];
                    }
                // outer controls that are sharp, or lie beyond a sharp own corner, are extrapolated from the two
                // controls inside them on the same line: a shared edge then sees the same four controls from both
                // blocks (seamless), and the far side of a wall never pulls on the surface
                for (int j = 1; j <= 2; j++) {
                    if (sh[4 * j] || sh[1 + 4 * j]) ctrl[4 * j] = 2 * ctrl[1 + 4 * j] - ctrl[2 + 4 * j];
                    if (sh[3 + 4 * j] || sh[2 + 4 * j]) ctrl[3 + 4 * j] = 2 * ctrl[2 + 4 * j] - ctrl[1 + 4 * j];
                }
                for (int i = 0; i < 4; i++) {
                    if (sh[i] || sh[i + 4]) ctrl[i] = 2 * ctrl[i + 4] - ctrl[i + 8];
                    if (sh[i + 12] || sh[i + 8]) ctrl[i + 12] = 2 * ctrl[i + 8] - ctrl[i + 4];
                }
                boolean any = false;
                for (int k = 0; k < 16; k++) {
                    ctrl[k] = Math.max(t - o.depth(), Math.min(t + o.depth(), ctrl[k]));
                    if (ctrl[k] != t) any = true;
                }
                if (!any) continue;
                // clamped Catmull-Rom never leaves the range of the block's own corners: no need to sample
                int min = Math.min(Math.min(ctrl[5], ctrl[6]), Math.min(ctrl[9], ctrl[10]));
                int max = Math.max(Math.max(ctrl[5], ctrl[6]), Math.max(ctrl[9], ctrl[10]));
                if (min == t && max == t) continue;
                Column col = new Column();
                col.controls = ctrl.clone();
                col.top = t;
                col.min = min;
                col.max = max;
                out[x + 16 * z] = col;
            }
        return out;
    }
}
