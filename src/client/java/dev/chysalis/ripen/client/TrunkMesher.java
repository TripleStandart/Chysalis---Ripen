package dev.chysalis.ripen.client;

import dev.chysalis.ripen.block.TrunkBlock;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Predicate;

/**
 * Round trunks ({@link TrunkBlock}): a 12-sided column of the log's bark faces, end grain on top where nothing
 * of the trunk continues above (and underneath where nothing holds it). 12-14 quads per block.
 */
final class TrunkMesher {
    private TrunkMesher() {}

    private static final int SIDES = 12;

    static void emit(QuadEmitter e, BlockAndTintGetter view, BlockPos pos, BlockState state, Predicate<Direction> cull) {
        TrunkBlock block = (TrunkBlock) state.getBlock();
        BlockState log = block.logState();
        Mesh faces = MaterialFaces.of(log, view, pos);
        float r = state.getValue(TrunkBlock.RADIUS) / 16f;
        // the column leans slightly in each block so a trunk isn't a perfect pipe (same angle offset for the whole trunk)
        float rot = (float) (Math.PI / SIDES);
        float[] px = new float[SIDES], pz = new float[SIDES];
        for (int k = 0; k < SIDES; k++) {
            double a = rot + k * 2 * Math.PI / SIDES;
            px[k] = 0.5f + (float) (Math.cos(a) * r);
            pz[k] = 0.5f + (float) (Math.sin(a) * r);
        }
        // sides: counter-clockwise seen from above is the outward winding for Faces.sideQuad's edge order per face
        for (int k = 0; k < SIDES; k++) {
            int k2 = (k + 1) % SIDES;
            double mid = rot + (k + 0.5) * 2 * Math.PI / SIDES;
            float nx = (float) Math.cos(mid), nz = (float) Math.sin(mid);
            Direction d = Math.abs(nx) > Math.abs(nz) ? (nx > 0 ? Direction.EAST : Direction.WEST) : (nz > 0 ? Direction.SOUTH : Direction.NORTH);
            float[] a = {px[k], pz[k]}, b = {px[k2], pz[k2]};
            // Faces.sideQuad expects a/b in the face's edge-parameter order (left to right seen from outside)
            boolean swap = d.getAxis() == Direction.Axis.Z ? b[0] < a[0] : b[1] < a[1]; // a first along the face's edge
            if (swap) {
                float[] t = a;
                a = b;
                b = t;
            }
            Faces.sideQuad(e, faces, d, a, b, 1f, 1f, 0f, 0f);
        }
        boolean above = view.getBlockState(pos.above()).getBlock() instanceof TrunkBlock;
        boolean below = view.getBlockState(pos.below()).getBlock() instanceof TrunkBlock
                || !view.getBlockState(pos.below()).isAir();
        if (!above && !cull.test(Direction.UP)) cap(e, faces, px, pz, 1f, Direction.UP);
        if (!below) cap(e, faces, px, pz, 0f, Direction.DOWN);
    }

    private static void cap(QuadEmitter e, Mesh faces, float[] px, float[] pz, float y, Direction d) {
        for (int k = 0; k < SIDES; k++) {
            int k2 = (k + 1) % SIDES;
            // fan around the middle; winding: clockwise seen from above for UP (vanilla order), reversed for DOWN
            float[] p = d == Direction.UP
                    ? new float[]{0.5f, y, 0.5f, px[k2], y, pz[k2], px[k], y, pz[k]}
                    : new float[]{0.5f, y, 0.5f, px[k], y, pz[k], px[k2], y, pz[k2]};
            Faces.polygon(e, faces, d, p, null);
        }
    }
}
