package dev.chysalis.ripen.client;

import dev.chysalis.ripen.Ripen;
import dev.chysalis.ripen.block.RipenedBlock;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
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
 * Terrain-mesh model of every ripened block. The blockstate file points at the material's own block
 * model (right particles, and a safe fallback: if meshing fails the block simply shows as a full block);
 * this wrapper replaces its quads with the sloped mesh built from the material's own faces.
 */
public final class RipenModel extends WrapperBlockStateModel {
    private static volatile boolean warned;

    private RipenModel(BlockStateModel wrapped) {
        super(wrapped);
    }

    public static void register() {
        ModelLoadingPlugin.register(ctx -> {
            MaterialFaces.clear(); // runs on every resource reload
            TerrainMesher.clear();
            GrassSides.clear();
            Tints.register();
            ctx.modifyBlockModelAfterBake().register(ModelModifier.WRAP_PHASE,
                    (model, context) -> {
                        BlockState st = context.state();
                        if (st.getBlock() instanceof RipenedBlock || st.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock)
                            return new RipenModel(model);
                        if (st.getBlock() instanceof dev.chysalis.ripen.block.TrunkBlock) return new RipenModel(model);
                        if (st.getBlock() instanceof dev.chysalis.ripen.block.WoodBlock) return new RipenModel(model);
                        if (st.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock) return new LeafModel(model);
                        BlockStateModel m = model;
                        if (st.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)
                                && !st.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY))
                            m = new GrassModel(m);
                        // ground materials: rough borders to other materials (decided per block when meshing)
                        if (dev.chysalis.ripen.block.RipenBlocks.terrain(st.getBlock()) != null && st == st.getBlock().defaultBlockState()
                                || st.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) && m != model)
                            m = new EdgeBlend.Model(m);
                        if (PlantModel.wanted(st)) m = new PlantModel(m);
                        return m;
                    });
        });
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter view, BlockPos pos, BlockState state,
                          RandomSource random, Predicate<Direction> cullTest) {
        try {
            if (state.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock) TerrainMesher.emit(emitter, view, pos, state, cullTest);
            else if (state.getBlock() instanceof dev.chysalis.ripen.block.TrunkBlock) TrunkMesher.emit(emitter, view, pos, state, cullTest);
            else if (state.getBlock() instanceof dev.chysalis.ripen.block.WoodBlock) WoodMesher.emit(emitter, view, pos, state, cullTest);
            else RipenMesher.emit(emitter, view, pos, state, cullTest);
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                Ripen.LOG.error("Ripen: could not mesh the ripened block at {}; drawing it as a full block", pos, t);
            }
            super.emitQuads(emitter, view, pos, state, random, cullTest);
        }
    }
}
