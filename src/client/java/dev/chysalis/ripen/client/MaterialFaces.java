package dev.chysalis.ripen.client;

import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The faces of a material's own block model, captured once per material (and resource reload) as a
 * Fabric mesh. Each quad keeps everything the renderer needs (sprite UVs, tint index, render layer,
 * emissive / AO flags), so grass keeps its tinted top and side overlay, glass-like materials their layer.
 */
final class MaterialFaces {
    private static final Map<BlockState, Mesh> CACHE = new ConcurrentHashMap<>();

    private MaterialFaces() {}

    static void clear() {
        CACHE.clear();
    }

    static Mesh of(BlockState material, BlockAndTintGetter view, BlockPos pos) {
        Mesh m = CACHE.get(material);
        if (m != null) return m;
        BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(material);
        if (model instanceof LeafModel l) model = l.inner(); // the plain leaf faces (no recursion into the rounded shape)
        if (model instanceof EdgeBlend.Model b) model = b.inner(); // the plain faces, not the blended top
        if (model instanceof GrassModel g) model = g.inner(); // the vanilla faces, not the natural sides
        MutableMesh mesh = Renderer.get().mutableMesh();
        // Fixed seed: one variant per material (random top rotations would not line up with the slope anyway).
        model.emitQuads(mesh.emitter(), view, pos, material, RandomSource.create(42L), d -> false);
        m = mesh.immutableCopy();
        CACHE.put(material, m);
        return m;
    }
}
