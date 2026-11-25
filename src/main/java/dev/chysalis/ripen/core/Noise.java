package dev.chysalis.ripen.core;

/** Small deterministic noise (no Minecraft classes), seeded per world. */
public final class Noise {
    private Noise() {}

    /** Hash of integer coordinates to 0..1. */
    public static float hash(long seed, int x, int y, int z) {
        long h = seed ^ 0x9E3779B97F4A7C15L;
        h = (h ^ x) * 0xBF58476D1CE4E5B9L;
        h = (h ^ y) * 0x94D049BB133111EBL;
        h = (h ^ z) * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 31;
        return (h >>> 40) / (float) (1L << 24);
    }

    /** Smooth 2D value noise, 0..1, features about {@code scale} blocks wide. */
    public static float value2(long seed, int x, int z, int scale) {
        int gx = Math.floorDiv(x, scale), gz = Math.floorDiv(z, scale);
        float fx = (x - gx * scale) / (float) scale, fz = (z - gz * scale) / (float) scale;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        float a = hash(seed, gx, 0, gz), b = hash(seed, gx + 1, 0, gz);
        float c = hash(seed, gx, 0, gz + 1), d = hash(seed, gx + 1, 0, gz + 1);
        return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
    }
}
