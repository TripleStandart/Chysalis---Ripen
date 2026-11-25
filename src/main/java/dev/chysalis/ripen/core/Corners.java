package dev.chysalis.ripen.core;

/**
 * Corner heights of one ripened cell in 1/16 block (0..16), plus how its top is split into triangles.
 *
 * @param splitNwSe true: the top is split along the NW-SE diagonal, false: along NE-SW. Planar tops
 *                  don't care; corner shapes split through their odd corner so the surface matches the
 *                  Chysalis corner shapes ({@code min(a, c)} / {@code max(a, c)}).
 */
public record Corners(int nw, int ne, int sw, int se, boolean splitNwSe) {

    private static final Corners[] CACHE = new Corners[Shape.VALUES.length * 4];

    static {
        for (Shape s : Shape.VALUES) for (int f = 0; f < 4; f++) CACHE[s.ordinal() * 4 + f] = build(s, f);
    }

    /** The corners of a shape whose downhill side faces {@code facing} (see {@link Facing}). */
    public static Corners of(Shape shape, int facing) {
        return CACHE[shape.ordinal() * 4 + (facing & 3)];
    }

    private static Corners build(Shape s, int facing) {
        int nw = s.nw, ne = s.ne, sw = s.sw, se = s.se;
        // The table faces south; each clockwise quarter turn moves NW->NE->SE->SW->NW.
        int turns = (facing - Facing.SOUTH) & 3;
        for (int i = 0; i < turns; i++) {
            int oNw = nw, oNe = ne, oSw = sw, oSe = se;
            ne = oNw;
            se = oNe;
            sw = oSe;
            nw = oSw;
        }
        boolean split = true;
        if (!s.planar()) {
            // Split through the odd corner (the only high one, or the only low one).
            int odd = oddCorner(nw, ne, sw, se);
            split = odd == 0 || odd == 3; // NW or SE -> NW-SE diagonal
        }
        return new Corners(nw, ne, sw, se, split);
    }

    /** 0 = NW, 1 = NE, 2 = SW, 3 = SE: the corner whose height differs from the other three. */
    static int oddCorner(int nw, int ne, int sw, int se) {
        int[] h = {nw, ne, sw, se};
        // The value that occurs exactly once.
        for (int i = 0; i < 4; i++) {
            int count = 0;
            for (int j = 0; j < 4; j++) if (h[j] == h[i]) count++;
            if (count == 1) return i;
        }
        return 0;
    }

    /** Height of the top surface (1/16 block) at a point of the cell, fx and fz in 0..1. */
    public float heightAt(float fx, float fz) {
        if (splitNwSe) {
            if (fz >= fx) return nw + (sw - nw) * fz + (se - sw) * fx;   // triangle NW, SW, SE
            return nw + (ne - nw) * fx + (se - ne) * fz;                 // triangle NW, SE, NE
        }
        if (fx + fz <= 1f) return nw + (ne - nw) * fx + (sw - nw) * fz;  // triangle NW, SW, NE
        return se + (sw - se) * (1f - fx) + (ne - se) * (1f - fz);       // triangle SW, SE, NE
    }

    /** Height of one side edge at its two ends, for a face: 0 = north (west end, east end), 1 = east
     *  (north end, south end), 2 = south (west end, east end), 3 = west (north end, south end). */
    public int[] edge(int face) {
        return switch (face & 3) {
            case Facing.NORTH -> new int[]{nw, ne};
            case Facing.EAST -> new int[]{ne, se};
            case Facing.SOUTH -> new int[]{sw, se};
            default -> new int[]{nw, sw};
        };
    }

    /** True if voxel (x, y, z) of the 16x16x16 grid is inside: its centre lies below the surface. */
    public boolean solid(int x, int y, int z) {
        return y + 0.5f < heightAt((x + 0.5f) / 16f, (z + 0.5f) / 16f);
    }
}
