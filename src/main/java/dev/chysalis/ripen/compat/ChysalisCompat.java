package dev.chysalis.ripen.compat;

import dev.chysalis.ripen.Ripen;
import dev.chysalis.ripen.core.Corners;
import dev.chysalis.ripen.core.Geometry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The only place that calls Chysalis (its public API {@code dev.chysalis.api}, Chysalis >= 0.3.0).
 * Without Chysalis, {@link #AVAILABLE} is false and no Chysalis class is loaded.
 */
public final class ChysalisCompat {
    public static final boolean AVAILABLE = detect();

    private ChysalisCompat() {}

    private static boolean detect() {
        if (!FabricLoader.getInstance().isModLoaded("chysalis")) return false;
        try {
            Class.forName("dev.chysalis.api.ChysalisApi", false, ChysalisCompat.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            Ripen.LOG.info("Ripen: Chysalis is older than 0.3.0 (no public API); ripened ground can't be chiseled.");
            return false;
        }
    }

    /**
     * Turns a ripened block into a real chiseled block with the same shape (the stepped version of it,
     * one bit = one voxel whose centre lies under the slope). From then on it is ordinary Chysalis ground.
     */
    public static boolean promote(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState material, Corners corners) {
        if (!AVAILABLE) return false;
        try {
            Api.promote(player, level, pos, material, corners);
            return true;
        } catch (LinkageError e) {
            Ripen.LOG.error("Ripen: Chysalis API call failed", e);
            return false;
        }
    }

    /** A Chysalis voxel grid of one material from a solid mask (index x + 16 * (y + 16 * z)). Chysalis must be present. */
    static Object grid(BlockState material, boolean[] solid) {
        return Api.grid(material, solid);
    }

    private static final class Api {
        static Object grid(BlockState material, boolean[] solid) {
            dev.chysalis.voxel.VoxelGrid<BlockState> grid = dev.chysalis.voxel.VoxelGrid.filled(material);
            for (int z = 0; z < 16; z++)
                for (int y = 0; y < 16; y++)
                    for (int x = 0; x < 16; x++)
                        if (!solid[x + 16 * (y + 16 * z)]) grid.set(dev.chysalis.voxel.Voxels.index(x, y, z), 0);
            return grid;
        }

        static void promote(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState material, Corners corners) {
            boolean[] solid = Geometry.voxels(corners);
            dev.chysalis.voxel.VoxelGrid<BlockState> grid = dev.chysalis.voxel.VoxelGrid.filled(material);
            for (int z = 0; z < 16; z++)
                for (int y = 0; y < 16; y++)
                    for (int x = 0; x < 16; x++)
                        if (!solid[x + 16 * (y + 16 * z)]) grid.set(dev.chysalis.voxel.Voxels.index(x, y, z), 0);
            dev.chysalis.api.ChysalisApi.runGuarded(player, pos, () -> dev.chysalis.api.ChysalisApi.writeBits(level, pos, grid));
        }
    }
}
