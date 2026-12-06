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

    /** True once Chysalis (0.6.0+) reads catalogue terrain blocks as bits itself (no "loosen" click needed). */
    public static boolean BLOCK_BITS;

    /** Registers the catalogue terrain blocks with Chysalis 0.6.0+ ({@code ChysalisApi.registerBlockBits}). */
    public static void registerTerrainBits(Iterable<dev.chysalis.ripen.block.TerrainBlock> blocks) {
        if (!AVAILABLE) return;
        try {
            ClassLoader cl = ChysalisCompat.class.getClassLoader();
            Class<?> api = Class.forName("dev.chysalis.api.ChysalisApi", true, cl);
            Class<?> iface = Class.forName("dev.chysalis.api.BlockBits", true, cl);
            var reg = java.lang.invoke.MethodHandles.publicLookup().findStatic(api, "registerBlockBits",
                    java.lang.invoke.MethodType.methodType(void.class, net.minecraft.world.level.block.Block.class, iface));
            Object bits = java.lang.reflect.Proxy.newProxyInstance(cl, new Class<?>[]{iface}, (proxy, m, a) -> switch (m.getName()) {
                case "material" -> ((dev.chysalis.ripen.block.TerrainBlock) ((BlockState) a[0]).getBlock()).materialState();
                // mask(state) or, since Chysalis 0.7.1, mask(level, pos, state): the state is the last argument
                case "mask" -> dev.chysalis.ripen.block.TerrainBits.mask((BlockState) a[a.length - 1]);
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == a[0];
                default -> "ripen terrain bits";
            });
            for (var b : blocks) reg.invoke(b, bits);
            BLOCK_BITS = true;
        } catch (Throwable t) {
            Ripen.LOG.info("Ripen: Chysalis without registerBlockBits (needs 0.6.0+): generated terrain is loosened by the first tool click ({})", t.toString());
        }
    }

    /**
     * Trees: chiseled wood (shape from its state) and, with rounded leaves, every leaves block (shape from its
     * neighbours, Chysalis 0.7.1 asks with the position; older versions get the full block). Call once all mods have
     * registered their blocks (server start).
     */
    public static void registerTreeBits(boolean roundLeaves) {
        if (!AVAILABLE) return;
        try {
            ClassLoader cl = ChysalisCompat.class.getClassLoader();
            Class<?> api = Class.forName("dev.chysalis.api.ChysalisApi", true, cl);
            Class<?> iface = Class.forName("dev.chysalis.api.BlockBits", true, cl);
            var reg = java.lang.invoke.MethodHandles.publicLookup().findStatic(api, "registerBlockBits",
                    java.lang.invoke.MethodType.methodType(void.class, net.minecraft.world.level.block.Block.class, iface));
            Object wood = java.lang.reflect.Proxy.newProxyInstance(cl, new Class<?>[]{iface}, (proxy, m, a) -> switch (m.getName()) {
                case "material" -> ((dev.chysalis.ripen.block.WoodBlock) ((BlockState) a[0]).getBlock()).logState(net.minecraft.core.Direction.Axis.Y);
                case "mask" -> dev.chysalis.ripen.block.WoodBlock.mask((BlockState) a[a.length - 1]);
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == a[0];
                default -> "ripen wood bits";
            });
            for (var b : dev.chysalis.ripen.block.RipenBlocks.allWood()) reg.invoke(b, wood);
            if (!roundLeaves) return;
            byte[] full = new byte[4096];
            java.util.Arrays.fill(full, (byte) 1);
            Object leaves = java.lang.reflect.Proxy.newProxyInstance(cl, new Class<?>[]{iface}, (proxy, m, a) -> switch (m.getName()) {
                case "material" -> {
                    BlockState st = (BlockState) a[0];
                    var p = net.minecraft.world.level.block.LeavesBlock.PERSISTENT;
                    yield st.hasProperty(p) ? st.setValue(p, true) : st;
                }
                case "mask" -> a.length == 3
                        ? dev.chysalis.ripen.block.LeafShape.mask((net.minecraft.world.level.BlockGetter) a[0], (BlockPos) a[1])
                        : full;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == a[0];
                default -> "ripen leaf bits";
            });
            int n = 0;
            for (var b : net.minecraft.core.registries.BuiltInRegistries.BLOCK)
                if (b instanceof net.minecraft.world.level.block.LeavesBlock) {
                    reg.invoke(b, leaves);
                    n++;
                }
            Ripen.LOG.info("Ripen: {} chiseled wood and {} leaves blocks registered with Chysalis", dev.chysalis.ripen.block.RipenBlocks.allWood().size(), n);
        } catch (Throwable t) {
            Ripen.LOG.info("Ripen: Chysalis without registerBlockBits: trees are not chiselable in shape ({})", t.toString());
        }
    }

    /** Turns the block into a Chysalis chiseled block of one material with the given mask (x + 16 * (y + 16 * z)). */
    public static boolean promoteMask(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState material, byte[] mask, boolean guarded) {
        if (!AVAILABLE) return false;
        try {
            boolean[] solid = new boolean[4096];
            for (int i = 0; i < 4096; i++) solid[i] = mask[i] != 0;
            @SuppressWarnings("unchecked")
            dev.chysalis.voxel.VoxelGrid<BlockState> grid = (dev.chysalis.voxel.VoxelGrid<BlockState>) Api.grid(material, solid);
            if (guarded) dev.chysalis.api.ChysalisApi.runGuarded(player, pos, () -> dev.chysalis.api.ChysalisApi.writeBits(level, pos, grid));
            else dev.chysalis.api.ChysalisApi.writeBits(level, pos, grid);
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
