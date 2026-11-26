package dev.chysalis.ripen.client;

import dev.chysalis.ripen.Ripen;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Predicate;

/**
 * Vanilla grass blocks (not snowy) with natural sides ({@link GrassSides}): the block's own top and bottom,
 * and each exposed side drawn at its level instead of the green band. Off with {@code grass_sides=vanilla}.
 */
final class GrassModel extends WrapperBlockStateModel {
    private static volatile boolean warned;

    GrassModel(BlockStateModel wrapped) {
        super(wrapped);
    }

    /** The vanilla model (MaterialFaces captures its faces, not ours). */
    BlockStateModel inner() {
        return wrapped;
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter view, BlockPos pos, BlockState state,
                          RandomSource random, Predicate<Direction> cullTest) {
        if (!GrassSides.enabled()) {
            super.emitQuads(emitter, view, pos, state, random, cullTest);
            return;
        }
        try {
            emitter.pushTransform(q -> q.nominalFace() == null || !q.nominalFace().getAxis().isHorizontal());
            try {
                super.emitQuads(emitter, view, pos, state, random, cullTest);
            } finally {
                emitter.popTransform();
            }
            var faces = MaterialFaces.of(state, view, pos);
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (cullTest.test(d)) continue;
                GrassSides.side(emitter, faces, d, Faces.edgePoint(d, 0f), Faces.edgePoint(d, 1f), 1f, 1f, 0f, 0f,
                        GrassSides.level(view, pos, d), GrassSides.variant(pos, d));
            }
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                Ripen.LOG.error("Ripen: natural grass sides failed at {}; vanilla sides from now on there", pos, t);
            }
            super.emitQuads(emitter, view, pos, state, random, cullTest);
        }
    }
}
