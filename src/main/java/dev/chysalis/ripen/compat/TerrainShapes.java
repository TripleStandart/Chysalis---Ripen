package dev.chysalis.ripen.compat;

import dev.chysalis.ripen.core.Surface;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Collision / outline of Ripen terrain blocks straight from their recipe: 4x4 columns of a quarter block, each
 * as high as the surface at its centre (steps of at most a few bits, far below the 0.6 step height). A handful of
 * boxes instead of a voxel shape; identical surfaces share one shape.
 */
final class TerrainShapes {
    private static final Map<Long, VoxelShape> CACHE = new ConcurrentHashMap<>();

    private TerrainShapes() {}

    static VoxelShape of(int[] params) {
        int[] c = Recipes.controls(params);
        if (c == null) return Shapes.block();
        int[] col = new int[16];
        long key = 0;
        for (int z = 0; z < 4; z++)
            for (int x = 0; x < 4; x++) {
                int h = Math.round(Surface.heightAt(c, (x + 0.5f) / 4f, (z + 0.5f) / 4f));
                h = Math.max(0, Math.min(16, h));
                col[x + 4 * z] = h;
                key = key * 17 + h;
            }
        return CACHE.computeIfAbsent(key, k -> build(col));
    }

    private static VoxelShape build(int[] col) {
        VoxelShape out = Shapes.empty();
        for (int z = 0; z < 4; z++)
            for (int x = 0; x < 4; x++) {
                int h = col[x + 4 * z];
                if (h > 0) out = Shapes.or(out, Block.box(x * 4, 0, z * 4, x * 4 + 4, h, z * 4 + 4));
            }
        return out.isEmpty() ? Block.box(0, 0, 0, 16, 1, 16) : out.optimize();
    }
}
