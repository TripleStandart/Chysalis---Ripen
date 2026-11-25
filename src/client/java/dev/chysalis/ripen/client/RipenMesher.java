package dev.chysalis.ripen.client;

import dev.chysalis.ripen.block.RipenedBlock;
import dev.chysalis.ripen.core.Corners;
import dev.chysalis.ripen.core.Geometry;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Predicate;

/**
 * Builds the sloped mesh of a ripened block from its material's faces: about 6 quads per block (top,
 * up to 4 sides, bottom), the same order of cost as a vanilla block.
 *
 * <p>Texturing: the top is projected straight down (continuous with flat neighbours), the bottom
 * straight up. Sides are mapped so the texture's top row follows the sloped top edge: grass keeps its
 * green fringe all along the slope, and full-height sides line up exactly with the neighbouring blocks.
 * Sides are dropped where a full neighbour hides them, the bottom too.
 */
final class RipenMesher {
    private RipenMesher() {}

    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    static void emit(QuadEmitter emitter, BlockAndTintGetter view, BlockPos pos, BlockState state, Predicate<Direction> cullTest) {
        RipenedBlock block = (RipenedBlock) state.getBlock();
        Mesh faces = MaterialFaces.of(block.materialState(), view, pos);
        Corners c = RipenedBlock.corners(state);

        for (float[] poly : Geometry.top(c)) face(emitter, faces, Direction.UP, poly, null, null);
        for (int f = 0; f < 4; f++) {
            Direction d = SIDES[f];
            float[] poly = Geometry.side(c, f);
            if (poly == null || cullTest.test(d)) continue;
            face(emitter, faces, d, poly, Geometry.fullSide(c, f) ? d : null, c);
        }
        if (!cullTest.test(Direction.DOWN)) face(emitter, faces, Direction.DOWN, Geometry.bottom(), Direction.DOWN, null);
    }

    /** Emits the polygon once per material quad facing {@code d} (e.g. grass side + its tinted overlay). */
    private static void face(QuadEmitter emitter, Mesh faces, Direction d, float[] poly, Direction cull, Corners sideOf) {
        faces.forEach(q -> {
            if (q.nominalFace() != d) return;
            float u0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v0 = Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                u0 = Math.min(u0, q.u(i));
                u1 = Math.max(u1, q.u(i));
                v0 = Math.min(v0, q.v(i));
                v1 = Math.max(v1, q.v(i));
            }
            emitter.copyFrom(q);
            for (int i = 0; i < 4; i++) {
                float x = poly[i * 3], y = poly[i * 3 + 1], z = poly[i * 3 + 2];
                float fu, fv;
                switch (d) {
                    case UP -> { fu = x; fv = z; }
                    case DOWN -> { fu = x; fv = 1 - z; }
                    case NORTH -> { fu = 1 - x; fv = edgeTop(poly, i) - y; }
                    case SOUTH -> { fu = x; fv = edgeTop(poly, i) - y; }
                    case WEST -> { fu = z; fv = edgeTop(poly, i) - y; }
                    default -> { fu = 1 - z; fv = edgeTop(poly, i) - y; } // EAST
                }
                emitter.pos(i, x, y, z);
                emitter.uv(i, u0 + (u1 - u0) * fu, v0 + (v1 - v0) * clamp(fv));
            }
            emitter.nominalFace(d);
            emitter.cullFace(cull);
            emitter.emit();
        });
    }

    /**
     * Height of the top edge above vertex i of a side polygon. Side polygons are (top, bottom, bottom,
     * top) in vanilla order: vertices 0 and 1 share one end, 2 and 3 the other.
     */
    private static float edgeTop(float[] poly, int i) {
        return i < 2 ? poly[1] : poly[10];
    }

    private static float clamp(float f) {
        return f < 0 ? 0 : f > 1 ? 1 : f;
    }
}
