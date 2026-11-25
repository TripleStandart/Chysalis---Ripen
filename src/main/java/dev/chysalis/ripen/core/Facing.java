package dev.chysalis.ripen.core;

/**
 * Horizontal directions as small ints, clockwise seen from above: 0 = north (-Z), 1 = east (+X),
 * 2 = south (+Z), 3 = west (-X). Kept free of Minecraft classes so the core is unit-testable.
 */
public final class Facing {
    public static final int NORTH = 0, EAST = 1, SOUTH = 2, WEST = 3;
    public static final String[] NAMES = {"north", "east", "south", "west"};

    private Facing() {}

    public static int dx(int f) {
        return f == EAST ? 1 : f == WEST ? -1 : 0;
    }

    public static int dz(int f) {
        return f == SOUTH ? 1 : f == NORTH ? -1 : 0;
    }

    public static int cw(int f) {
        return (f + 1) & 3;
    }

    public static int opposite(int f) {
        return (f + 2) & 3;
    }
}
