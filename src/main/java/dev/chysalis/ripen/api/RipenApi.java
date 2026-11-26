package dev.chysalis.ripen.api;

import dev.chysalis.ripen.Ripen;
import dev.chysalis.ripen.block.RipenBlocks;
import dev.chysalis.ripen.block.RipenedBlock;
import dev.chysalis.ripen.core.Corners;
import dev.chysalis.ripen.core.Shape;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Public API for add-ons (API level 1). Everything outside {@code dev.chysalis.ripen.api} is internal.
 *
 * <ul>
 *   <li>Reading ripened ground: {@link #isRipened}, {@link #material}, {@link #shape}, {@link #surfaceY}.</li>
 *   <li>Making it: {@link #ripenedState}, {@link #restore}.</li>
 *   <li>Steering world generation: {@link #registerGuard} (keep ground full), the structure tag
 *       {@code #ripen:ripens_around} (slopes right up to a structure's walls, flat floor under it),
 *       {@code #ripen:ripens_under} (no guard at all), {@link RipenEvents#CHUNK_RIPENED} and
 *       {@link RipenEvents#CHUNK_FINISHED} (build on the finished surface).</li>
 *   <li>Blocks with collision on top of the ground (doors, Unfurl pieces, chiseled blocks, anything with a
 *       block entity) always keep the block under them full, and neighbours never slope towards them, so
 *       placing them before or after ripening both work.</li>
 * </ul>
 */
public final class RipenApi {
    public static final int VERSION = 1;

    private static final List<GuardProvider> GUARDS = new CopyOnWriteArrayList<>();

    private RipenApi() {}

    /** Keeps ground full: boxes returned for a chunk are treated like structure pieces. */
    @FunctionalInterface
    public interface GuardProvider {
        /**
         * Called once per chunk right before it ripens. During world generation this is a world-gen worker
         * thread and {@code chunk} is a ProtoChunk: read only from it (don't load other chunks).
         */
        List<BoundingBox> guards(ServerLevel level, ChunkAccess chunk);
    }

    public static void registerGuard(GuardProvider provider) {
        GUARDS.add(provider);
    }

    public static List<BoundingBox> extraGuards(ServerLevel level, ChunkAccess chunk) {
        if (GUARDS.isEmpty()) return List.of();
        List<BoundingBox> out = new ArrayList<>();
        for (GuardProvider p : GUARDS) {
            try {
                List<BoundingBox> b = p.guards(level, chunk);
                if (b != null) out.addAll(b);
            } catch (Throwable t) {
                Ripen.LOG.error("Ripen: a guard provider failed for chunk {}", chunk.getPos(), t);
            }
        }
        return out;
    }

    /** Ripened ground: a Carved and Smooth block or a catalogue terrain block (chiseled algorithm). */
    public static boolean isRipened(BlockState state) {
        return state.getBlock() instanceof RipenedBlock || state.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock;
    }

    /** The material of a ripened block (its default state), or the state itself. */
    public static BlockState material(BlockState state) {
        if (state.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock t) return t.materialState();
        return state.getBlock() instanceof RipenedBlock r ? r.materialState() : state;
    }

    /** Shape id ({@code slope}, {@code corner_in}, ...) or null. */
    public static String shape(BlockState state) {
        return state.getBlock() instanceof RipenedBlock ? state.getValue(RipenedBlock.SHAPE).getSerializedName() : null;
    }

    /** Corner heights (1/16 block) of a ripened block in order NW, NE, SW, SE, or null. */
    public static int[] cornerHeights(BlockState state) {
        if (state.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock) return dev.chysalis.ripen.block.TerrainBlock.corners(state);
        if (!(state.getBlock() instanceof RipenedBlock)) return null;
        Corners c = RipenedBlock.corners(state);
        return new int[]{c.nw(), c.ne(), c.sw(), c.se()};
    }

    /**
     * World y of the top surface of the block at {@code pos} at a point inside it (fx, fz in 0..1):
     * {@code pos.getY() + 1} for full blocks, lower on ripened ones. For placing trunks, posts or
     * structure feet on slopes.
     */
    public static double surfaceY(BlockGetter level, BlockPos pos, double fx, double fz) {
        BlockState s = level.getBlockState(pos);
        if (s.getBlock() instanceof RipenedBlock) {
            return pos.getY() + RipenedBlock.corners(s).heightAt((float) fx, (float) fz) / 16.0;
        }
        if (s.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock)
            return pos.getY() + dev.chysalis.ripen.block.TerrainBlock.height(dev.chysalis.ripen.block.TerrainBlock.corners(s), (float) fx, (float) fz) / 16.0;
        return pos.getY() + 1.0;
    }

    /**
     * Ripened state of a material, or null if it doesn't ripen.
     *
     * @param shape  {@code slope}, {@code corner_in}, {@code corner_out}, {@code gentle_low}, {@code gentle_high},
     *               {@code shallow_1} .. {@code shallow_4}
     * @param facing downhill direction: 0 north, 1 east, 2 south, 3 west
     */
    public static BlockState ripenedState(Block material, String shape, int facing) {
        Shape s = Shape.byId(shape);
        return s == null ? null : RipenBlocks.stateFor(material, s, facing);
    }

    /** Turns a ripened block back into its full material (server side). */
    public static boolean restore(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock) return dev.chysalis.ripen.gen.ChiselPass.restore(level, pos);
        if (!(s.getBlock() instanceof RipenedBlock r)) return false;
        return level.setBlock(pos, r.materialState(), Block.UPDATE_ALL);
    }
}
