package dev.chysalis.ripen.core;

/**
 * Decides which cells of one chunk ripen into which shape. Pure function of column heights, so it is
 * unit-tested and gives the same answer for a cell no matter which chunk computes it (seamless borders).
 *
 * <h2>Input</h2>
 * A square window of columns centred on the chunk: {@code width(run)} columns per side, the chunk's
 * 16x16 in the middle and {@code pad(run)} columns of the neighbouring chunks around it.
 * <ul>
 *   <li>{@code eff[i]}: block y of the column's top (what you stand on: terrain, an obstacle, or the
 *       fluid surface). {@link #UNKNOWN} for columns that could not be read (counts as high).</li>
 *   <li>{@code eligible[i]}: the column's top is a ripenable terrain block with nothing in the way above
 *       and no structure around it.</li>
 * </ul>
 *
 * <h2>Rule</h2>
 * Every corner of a cell sits at the lowest top of the four columns sharing that corner, but never more
 * than one block below the cell's own top. Neighbouring cells therefore share corner heights and the
 * surface is continuous. A cell with one low corner is an inner corner, two neighbouring low corners a
 * slope, three an outer corner; two opposite or four low corners stay full blocks (saddles and lone
 * bumps). With {@code run} 2 or 4, straight slopes whose back is flat are stretched over 2 or 4 blocks
 * (1:2 / 1:4); the ends of such runs and every corner stay 1:1.
 */
public final class Planner {
    /** Column height for unreadable columns: counts as higher than anything. */
    public static final int UNKNOWN = Integer.MAX_VALUE;

    private Planner() {}

    /** Columns of neighbouring chunks needed around the chunk so border cells are decided exactly. */
    public static int pad(int run) {
        return run <= 1 ? 1 : 4 * run - 1;
    }

    public static int width(int run) {
        return 16 + 2 * pad(run);
    }

    /** Encodes a decision: 0 = keep the block, otherwise shape and downhill facing. */
    public static int code(Shape s, int facing) {
        return 1 + s.ordinal() * 4 + (facing & 3);
    }

    public static Shape shape(int code) {
        return code <= 0 ? null : Shape.VALUES[(code - 1) >> 2];
    }

    public static int facing(int code) {
        return (code - 1) & 3;
    }

    /**
     * @param run          1 (only 1:1 slopes), 2 or 4
     * @param roundCliffs  also round the top edge of drops of two blocks or more
     * @return 256 codes for the chunk, index {@code x + 16 * z}
     */
    public static int[] plan(int[] eff, boolean[] eligible, int run, boolean roundCliffs) {
        run = run >= 4 ? 4 : run >= 2 ? 2 : 1;
        int p = pad(run), w = 16 + 2 * p;
        if (eff.length != w * w || eligible.length != w * w)
            throw new IllegalArgumentException("window must be " + w + "x" + w + " for run " + run);

        int[] base = new int[w * w];
        for (int z = 1; z < w - 1; z++)
            for (int x = 1; x < w - 1; x++) {
                int i = z * w + x;
                if (eligible[i]) base[i] = classify(eff, w, x, z, roundCliffs);
            }

        int[] result = base;
        if (run > 1) {
            result = base.clone();
            int lo = run + 1, hi = w - 2 - run;
            boolean[] cand = new boolean[w * w];
            int[] claims = new int[w * w];
            for (int z = lo; z <= hi; z++)
                for (int x = lo; x <= hi; x++) {
                    int i = z * w + x;
                    if (!candidate(base, eff, eligible, w, x, z, run)) continue;
                    cand[i] = true;
                    int f = facing(base[i]);
                    for (int k = 1; k < run; k++) claims[(z - k * Facing.dz(f)) * w + (x - k * Facing.dx(f))]++;
                }
            for (int z = lo; z <= hi; z++)
                for (int x = lo; x <= hi; x++) {
                    int i = z * w + x;
                    if (!cand[i]) continue;
                    int f = facing(base[i]);
                    boolean ok = true;
                    for (int k = 1; k < run && ok; k++)
                        ok = claims[(z - k * Facing.dz(f)) * w + (x - k * Facing.dx(f))] == 1;
                    if (!ok) continue; // a back block wanted by two slopes: both stay 1:1
                    for (int k = 0; k < run; k++)
                        result[(z - k * Facing.dz(f)) * w + (x - k * Facing.dx(f))] = code(Shape.ofRun(run, k), f);
                }
        }

        int[] out = new int[256];
        for (int z = 0; z < 16; z++)
            for (int x = 0; x < 16; x++) out[x + 16 * z] = result[(z + p) * w + (x + p)];
        return out;
    }

    /** 1:1 decision of one cell from its 8 neighbours. */
    static int classify(int[] eff, int w, int x, int z, boolean roundCliffs) {
        int h = eff[z * w + x];
        boolean n = low(eff, w, x, z - 1, h, roundCliffs);
        boolean s = low(eff, w, x, z + 1, h, roundCliffs);
        boolean e = low(eff, w, x + 1, z, h, roundCliffs);
        boolean wst = low(eff, w, x - 1, z, h, roundCliffs);
        boolean cNW = n || wst || low(eff, w, x - 1, z - 1, h, roundCliffs);
        boolean cNE = n || e || low(eff, w, x + 1, z - 1, h, roundCliffs);
        boolean cSW = s || wst || low(eff, w, x - 1, z + 1, h, roundCliffs);
        boolean cSE = s || e || low(eff, w, x + 1, z + 1, h, roundCliffs);
        int count = (cNW ? 1 : 0) + (cNE ? 1 : 0) + (cSW ? 1 : 0) + (cSE ? 1 : 0);
        switch (count) {
            case 1:
                if (cSW) return code(Shape.CORNER_IN, Facing.SOUTH);
                if (cNW) return code(Shape.CORNER_IN, Facing.WEST);
                if (cNE) return code(Shape.CORNER_IN, Facing.NORTH);
                return code(Shape.CORNER_IN, Facing.EAST);
            case 2:
                if (cNW && cNE) return code(Shape.SLOPE, Facing.NORTH);
                if (cSW && cSE) return code(Shape.SLOPE, Facing.SOUTH);
                if (cNE && cSE) return code(Shape.SLOPE, Facing.EAST);
                if (cNW && cSW) return code(Shape.SLOPE, Facing.WEST);
                return 0; // saddle
            case 3:
                if (!cNE) return code(Shape.CORNER_OUT, Facing.SOUTH);
                if (!cSE) return code(Shape.CORNER_OUT, Facing.WEST);
                if (!cSW) return code(Shape.CORNER_OUT, Facing.NORTH);
                return code(Shape.CORNER_OUT, Facing.EAST);
            default:
                return 0; // flat, or a lone bump
        }
    }

    private static boolean low(int[] eff, int w, int x, int z, int h, boolean roundCliffs) {
        int n = eff[z * w + x];
        return n < h && (roundCliffs || n >= h - 1);
    }

    /** A 1:1 slope that can be stretched: flat, eligible blocks of the same height behind it and beside
     *  every block of the run, and the same slope on both sides of the front. */
    private static boolean candidate(int[] base, int[] eff, boolean[] eligible, int w, int x, int z, int run) {
        int i = z * w + x;
        int c = base[i];
        if (c == 0 || shape(c) != Shape.SLOPE) return false;
        int f = facing(c), h = eff[i];
        int dx = Facing.dx(f), dz = Facing.dz(f);
        int px = Facing.dx(Facing.cw(f)), pz = Facing.dz(Facing.cw(f));
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            int j = (z + sgn * pz) * w + (x + sgn * px);
            if (base[j] != c || eff[j] != h) return false;
        }
        for (int k = 1; k < run; k++) {
            int bx = x - k * dx, bz = z - k * dz;
            if (!flat(base, eff, eligible, w, bx, bz, h)) return false;
            for (int sgn = -1; sgn <= 1; sgn += 2)
                if (!flat(base, eff, eligible, w, bx + sgn * px, bz + sgn * pz, h)) return false;
        }
        return true;
    }

    private static boolean flat(int[] base, int[] eff, boolean[] eligible, int w, int x, int z, int h) {
        int j = z * w + x;
        return eligible[j] && eff[j] == h && base[j] == 0;
    }
}
