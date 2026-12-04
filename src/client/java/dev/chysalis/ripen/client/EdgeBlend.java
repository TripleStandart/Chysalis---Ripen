package dev.chysalis.ripen.client;

import dev.chysalis.ripen.block.RipenBlocks;
import dev.chysalis.ripen.block.TerrainBlock;
import dev.chysalis.ripen.config.RipenConfig;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Predicate;

/**
 * Rough borders between ground materials ({@code edge_blend = rough}): the top of a block next to another ground
 * material is drawn as 4x4 quarter-block cells, and cells near that edge take the other material's top at random
 * (more often the closer they are). Both blocks do it, so the border becomes a ragged, interlocking line instead of a
 * straight block edge. Only the drawing changes: the blocks stay what they are and drop as usual.
 */
final class EdgeBlend {
    private EdgeBlend() {}

    static final int N = 4;
    private static final float[] CHANCE = {0.55f, 0.28f, 0.1f, 0f};
    private static final Direction[] DIRS = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    static boolean enabled() {
        return "rough".equals(RipenConfig.defaults().edge_blend);
    }

    /** The ground material a block shows on top (terrain blocks: their material), or null if it isn't ground. */
    static Block material(BlockState s) {
        if (s.getBlock() instanceof TerrainBlock t) return t.hanging() ? null : t.material();
        return RipenBlocks.terrain(s.getBlock()) != null ? s.getBlock() : null;
    }

    /**
     * Materials of the 4 neighbours (N, S, W, E) where they differ from own, else null; null overall if none differ.
     * A neighbour that is air counts by the shaped terrain block below it (the slope goes on lower down).
     */
    static Block[] differing(BlockAndTintGetter view, BlockPos pos, Block own) {
        Block[] out = null;
        for (int k = 0; k < 4; k++) {
            BlockPos np = pos.relative(DIRS[k]);
            BlockState n = view.getBlockState(np);
            if (n.isAir()) { // a slope going on lower down: only shaped terrain reaches up to this edge
                BlockState b = view.getBlockState(np.below());
                if (b.getBlock() instanceof TerrainBlock) n = b;
            }
            Block m = material(n);
            if (m == null || m == own) continue;
            if (out == null) out = new Block[4];
            out[k] = m;
        }
        return out;
    }

    /** Material of cell (i, j) of the 4x4 top grid. */
    static Block cell(BlockPos pos, int i, int j, Block own, Block[] nbr) {
        for (int k = 0; k < 4; k++) {
            if (nbr[k] == null) continue;
            int dist = switch (k) {
                case 0 -> j;
                case 1 -> N - 1 - j;
                case 2 -> i;
                default -> N - 1 - i;
            };
            if (hash(pos, i, j, k) < CHANCE[dist]) return nbr[k];
        }
        return own;
    }

    private static float hash(BlockPos pos, int i, int j, int k) {
        long h = pos.asLong() * 0x9E3779B97F4A7C15L + (i * 31L + j) * 0xC2B2AE3D27D4EB4FL + k * 0x165667B19E3779F9L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h >>> 40) / (float) (1L << 24);
    }

    /** Faces of a cell's material. */
    static Mesh faces(Block m, Block own, Mesh ownFaces, BlockAndTintGetter view, BlockPos pos) {
        return m == own ? ownFaces : MaterialFaces.of(m.defaultBlockState(), view, pos);
    }

    /** Wraps the model of a full vanilla ground block (stone, sand, grass ...): its top becomes blended cells. */
    static final class Model extends WrapperBlockStateModel {
        private static volatile boolean warned;

        Model(BlockStateModel wrapped) {
            super(wrapped);
        }

        BlockStateModel inner() {
            return wrapped;
        }

        @Override
        public void emitQuads(QuadEmitter emitter, BlockAndTintGetter view, BlockPos pos, BlockState state,
                              RandomSource random, Predicate<Direction> cullTest) {
            Block[] nbr = null;
            try {
                if (enabled() && !cullTest.test(Direction.UP)) nbr = differing(view, pos, state.getBlock());
            } catch (Throwable t) {
                nbr = null;
            }
            if (nbr == null) {
                super.emitQuads(emitter, view, pos, state, random, cullTest);
                return;
            }
            try {
                emitter.pushTransform(q -> q.nominalFace() != Direction.UP);
                try {
                    super.emitQuads(emitter, view, pos, state, random, cullTest);
                } finally {
                    emitter.popTransform();
                }
                Block own = state.getBlock();
                Mesh ownFaces = MaterialFaces.of(state, view, pos);
                for (int j = 0; j < N; j++)
                    for (int i = 0; i < N; i++) {
                        Mesh f = faces(cell(pos, i, j, own, nbr), own, ownFaces, view, pos);
                        float x0 = i / (float) N, x1 = (i + 1) / (float) N, z0 = j / (float) N, z1 = (j + 1) / (float) N;
                        Faces.polygon(emitter, f, Direction.UP, new float[]{x0, 1, z0, x0, 1, z1, x1, 1, z1, x1, 1, z0}, null);
                    }
            } catch (Throwable t) {
                if (!warned) {
                    warned = true;
                    dev.chysalis.ripen.Ripen.LOG.error("Ripen: rough material edges failed at {}; straight edges from now on there", pos, t);
                }
            }
        }
    }
}
