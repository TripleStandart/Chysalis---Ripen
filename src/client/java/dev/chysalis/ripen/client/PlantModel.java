package dev.chysalis.ripen.client;

import dev.chysalis.ripen.Ripen;
import dev.chysalis.ripen.block.TerrainBlock;
import dev.chysalis.ripen.config.RipenConfig;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.invoke.MethodHandle;
import java.util.function.Predicate;

/**
 * Small things (plants, dripstone, corals, sea pickles, carpets) on Ripen's shaped blocks: drawn moved down onto the
 * shaped surface under their middle (or up to a shaped cave roof they hang from), so they don't float above a slope.
 * Only the drawing moves; the block stays where it is. Stacks of the same block (tall grass, dripstone columns, kelp)
 * move together. Where Propagate moves the thing itself, Ripen does nothing.
 */
final class PlantModel extends WrapperBlockStateModel {
    private static volatile boolean warned;

    PlantModel(BlockStateModel wrapped) {
        super(wrapped);
    }

    /** Blocks whose drawing may follow the shaped surface (decided once per state at model load). */
    static boolean wanted(BlockState st) {
        try {
            Block b = st.getBlock();
            if (st.isAir() || b instanceof net.minecraft.world.level.block.LiquidBlock || st.hasBlockEntity()) return false;
            if (b instanceof TerrainBlock || b instanceof dev.chysalis.ripen.block.RipenedBlock) return false;
            if (Block.isShapeFullBlock(st.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO))) return false;
            return b instanceof net.minecraft.world.level.block.VegetationBlock
                    || b instanceof net.minecraft.world.level.block.SpeleothemBlock
                    || b instanceof net.minecraft.world.level.block.BaseCoralPlantTypeBlock
                    || b instanceof net.minecraft.world.level.block.SeaPickleBlock
                    || b instanceof net.minecraft.world.level.block.CarpetBlock
                    || b instanceof net.minecraft.world.level.block.GrowingPlantBlock
                    || b instanceof net.minecraft.world.level.block.SnowLayerBlock;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter view, BlockPos pos, BlockState state,
                          RandomSource random, Predicate<Direction> cullTest) {
        float dy = 0f;
        try {
            if (RipenConfig.defaults().plant_offsets && !propagateMoves(view, pos, state)) dy = offset(view, pos, state);
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                Ripen.LOG.error("Ripen: could not place the drawing of {} at {} on the shaped ground", state, pos, t);
            }
        }
        if (Math.abs(dy) < 1e-4f) {
            super.emitQuads(emitter, view, pos, state, random, cullTest);
            return;
        }
        float fdy = dy;
        emitter.pushTransform(q -> {
            q.translate(0f, fdy, 0f);
            return true;
        });
        try {
            super.emitQuads(emitter, view, pos, state, random, d -> false); // moved: no face lines up with a neighbour
        } finally {
            emitter.popTransform();
        }
    }

    /** Vertical offset in blocks: negative onto a shaped floor below, positive up to a shaped roof above. */
    static float offset(BlockAndTintGetter view, BlockPos pos, BlockState state) {
        Block b = state.getBlock();
        // the bottom of a stack of this block (tall plants, dripstone, kelp)
        BlockPos.MutableBlockPos p = pos.mutable();
        for (int i = 0; i < 16 && view.getBlockState(p.below()).getBlock() == b; i++) p.move(Direction.DOWN);
        BlockPos below = p.below();
        BlockState bs = view.getBlockState(below);
        if (bs.getBlock() instanceof TerrainBlock t && !t.hanging()) {
            float h = surface(view, below, bs);
            return (h - 16f) / 16f;
        }
        // hanging things: the top of the stack under a shaped roof
        p.set(pos);
        for (int i = 0; i < 16 && view.getBlockState(p.above()).getBlock() == b; i++) p.move(Direction.UP);
        BlockPos above = p.above();
        BlockState as = view.getBlockState(above);
        if (as.getBlock() instanceof TerrainBlock t && t.hanging()) {
            float h = surface(view, above, as);
            return (16f - h) / 16f;
        }
        return 0f;
    }

    /** Height (bits) of the drawn surface in the middle of a terrain block. */
    private static float surface(BlockAndTintGetter view, BlockPos pos, BlockState st) {
        int[] c = TerrainMesher.ext(view, pos, st);
        return Math.max(0f, Math.min(16f, TerrainBlock.height(c, 0.5f, 0.5f)));
    }

    // ---- Propagate: it moves #propagate:supports things itself --------------------------------------

    private static volatile MethodHandle propagateOffset;
    private static volatile boolean propagateLooked;

    private static boolean propagateMoves(BlockAndTintGetter view, BlockPos pos, BlockState state) {
        if (!dev.chysalis.ripen.compat.Mods.PROPAGATE) return false;
        if (!propagateLooked) {
            propagateLooked = true;
            try {
                Class<?> c = Class.forName("dev.chysalis.propagate.client.ClientOffsets");
                propagateOffset = java.lang.invoke.MethodHandles.publicLookup().findStatic(c, "forModel",
                        java.lang.invoke.MethodType.methodType(net.minecraft.world.phys.Vec3.class,
                                net.minecraft.world.level.BlockGetter.class, BlockPos.class, BlockState.class));
            } catch (Throwable t) {
                propagateOffset = null;
            }
        }
        MethodHandle h = propagateOffset;
        if (h == null) return false;
        try {
            Object o = h.invoke((net.minecraft.world.level.BlockGetter) view, pos, state);
            return o != null;
        } catch (Throwable t) {
            return false;
        }
    }
}
