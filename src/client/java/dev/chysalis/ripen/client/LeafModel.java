package dev.chysalis.ripen.client;

import dev.chysalis.ripen.block.LeafShape;
import dev.chysalis.ripen.config.RipenConfig;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Predicate;

/**
 * Rounded, chiseled leaves ({@link LeafShape}, {@code leaf_shapes = round}): leaf blocks inside a crown draw as
 * usual; at the crown's surface they draw their quarter-block cells, faces merged along rows.
 */
final class LeafModel extends WrapperBlockStateModel {
    private static volatile boolean warned;

    LeafModel(BlockStateModel wrapped) {
        super(wrapped);
    }

    BlockStateModel inner() {
        return wrapped;
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter view, BlockPos pos, BlockState state,
                          RandomSource random, Predicate<Direction> cullTest) {
        if (!"round".equals(RipenConfig.defaults().leaf_shapes)) {
            super.emitQuads(emitter, view, pos, state, random, cullTest);
            return;
        }
        try {
            boolean[] c = LeafShape.cells(pos, LeafShape.around(view, pos));
            if (LeafShape.full(c)) {
                super.emitQuads(emitter, view, pos, state, random, cullTest);
                return;
            }
            Mesh faces = MaterialFaces.of(state, view, pos);
            int n = LeafShape.N, e = n + 2, s = 16 / n;
            boolean any = false;
            for (int k = 0; k < n && !any; k++) for (int j = 0; j < n && !any; j++) for (int i = 0; i < n; i++)
                if (c[(i + 1) + e * ((j + 1) + e * (k + 1))]) {
                    any = true;
                    break;
                }
            if (!any) { // a lone leaf keeps a small middle (like its chisel mask)
                for (int k = 1; k <= 2; k++) for (int j = 1; j <= 2; j++) for (int i = 1; i <= 2; i++) c[(i + 1) + e * ((j + 1) + e * (k + 1))] = true;
            }
            for (Direction d : Direction.values()) {
                BlockState nb = view.getBlockState(pos.relative(d));
                boolean nbIsLeaves = LeafShape.isLeaves(nb);
                boolean nbOpaque = nb.canOcclude() && Block.isShapeFullBlock(nb.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
                for (int layer = 0; layer < n; layer++) {
                    // the 4x4 faces of this layer facing d
                    boolean[] need = new boolean[n * n];
                    for (int b = 0; b < n; b++)
                        for (int a = 0; a < n; a++) {
                            int[] cell = cellOf(d, layer, a, b, n);
                            if (!c[(cell[0] + 1) + e * ((cell[1] + 1) + e * (cell[2] + 1))]) continue;
                            int nx = cell[0] + d.getStepX(), ny = cell[1] + d.getStepY(), nz = cell[2] + d.getStepZ();
                            boolean inside = nx >= 0 && nx < n && ny >= 0 && ny < n && nz >= 0 && nz < n;
                            boolean filled = c[(nx + 1) + e * ((ny + 1) + e * (nz + 1))];
                            boolean show = inside ? !filled : nbIsLeaves ? !filled : !nbOpaque;
                            need[a + n * b] = show;
                        }
                    for (int b = 0; b < n; b++) {
                        int a = 0;
                        while (a < n) {
                            if (!need[a + n * b]) {
                                a++;
                                continue;
                            }
                            int a0 = a;
                            while (a < n && need[a + n * b]) a++;
                            emitFace(emitter, faces, d, layer, a0, a, b, n, s);
                        }
                    }
                }
            }
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                dev.chysalis.ripen.Ripen.LOG.error("Ripen: rounded leaves failed at {}; plain leaves from now on there", pos, t);
            }
            super.emitQuads(emitter, view, pos, state, random, cullTest);
        }
    }

    /**
     * Cell (i, j, k) for a face facing d in layer (counted from the face side: 0 = the block's own face) at (a, b) in
     * the face's (u, v) = (z, y) for x faces, (x, z) for y faces, (x, y) for z faces.
     */
    private static int[] cellOf(Direction d, int layer, int a, int b, int n) {
        int depth = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? n - 1 - layer : layer;
        return switch (d.getAxis()) {
            case X -> new int[]{depth, b, a};
            case Y -> new int[]{a, depth, b};
            default -> new int[]{a, b, depth};
        };
    }

    private static void emitFace(QuadEmitter e, Mesh faces, Direction d, int layer, int a0, int a1, int b, int n, int s) {
        int depth = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? n - 1 - layer : layer;
        int plane = (d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? depth + 1 : depth) * s;
        WoodMesher.rect(e, faces, d, plane, a0 * s, b * s, a1 * s, (b + 1) * s);
    }
}
