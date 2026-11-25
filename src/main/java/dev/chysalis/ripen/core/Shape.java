package dev.chysalis.ripen.core;

/**
 * The terrain shapes Ripen grows. Each one is a top surface given by the heights of its four corners
 * (in 1/16 block, 0..16). The table is written for a cell whose downhill side faces south (+Z);
 * {@link Corners#of(Shape, int)} turns it to any facing.
 *
 * <p>The shapes are the terrain subset of the Chysalis Block Shaper (same ids where they exist), so a
 * ripened block that is chiseled becomes the same shape made of bits.
 */
public enum Shape {
    //            id               NW  NE  SW  SE   (downhill = south)
    SLOPE("slope", 16, 16, 0, 0),
    CORNER_IN("corner_in", 16, 16, 0, 16),     // one low corner (south-west): the inside of a curve
    CORNER_OUT("corner_out", 0, 16, 0, 0),     // one high corner (north-east): the outside of a curve
    GENTLE_LOW("gentle_low", 8, 8, 0, 0),      // 1:2 slope over two blocks, front block
    GENTLE_HIGH("gentle_high", 16, 16, 8, 8),  // 1:2 slope over two blocks, back block
    SHALLOW_1("shallow_1", 4, 4, 0, 0),        // 1:4 slope over four blocks, front block
    SHALLOW_2("shallow_2", 8, 8, 4, 4),
    SHALLOW_3("shallow_3", 12, 12, 8, 8),
    SHALLOW_4("shallow_4", 16, 16, 12, 12);    // back block

    public static final Shape[] VALUES = values();

    private final String id;
    final int nw, ne, sw, se;

    Shape(String id, int nw, int ne, int sw, int se) {
        this.id = id;
        this.nw = nw;
        this.ne = ne;
        this.sw = sw;
        this.se = se;
    }

    public String id() {
        return id;
    }

    /** True if the four corners lie in one plane (one quad on top instead of two triangles). */
    public boolean planar() {
        return this != CORNER_IN && this != CORNER_OUT;
    }

    /** The front shape of a slope of the given run length (1, 2 or 4 blocks per block of height). */
    public static Shape front(int run) {
        return run >= 4 ? SHALLOW_1 : run >= 2 ? GENTLE_LOW : SLOPE;
    }

    /** Shape of the k-th block behind the front (k = 0 is the front) of a slope of the given run. */
    public static Shape ofRun(int run, int k) {
        if (run >= 4) return switch (k) {
            case 0 -> SHALLOW_1;
            case 1 -> SHALLOW_2;
            case 2 -> SHALLOW_3;
            default -> SHALLOW_4;
        };
        if (run >= 2) return k == 0 ? GENTLE_LOW : GENTLE_HIGH;
        return SLOPE;
    }

    public static Shape byId(String id) {
        for (Shape s : VALUES) if (s.id.equals(id)) return s;
        return null;
    }
}
