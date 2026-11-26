package dev.chysalis.ripen.client;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.core.Direction;

/**
 * Emits polygons textured with a material's own faces (sprite, tint index, layer kept), for the catalogue
 * terrain mesher. Tints stay as tint indices: catalogue blocks carry their material's biome tint sources.
 */
final class Faces {
    private Faces() {}

    /** Texture orientation of the block being emitted (0..7: rotation in bits 0-1, mirror in bit 2). */
    static final ThreadLocal<Integer> ORIENT = ThreadLocal.withInitial(() -> 0);

    /** Applies the orientation to face coordinates (fu, fv in 0..1): tops/bottoms rotate and mirror, sides only mirror. */
    private static float[] orient(Direction d, float fu, float fv) {
        int o = ORIENT.get();
        if (o == 0) return new float[]{fu, fv};
        if ((o & 4) != 0) fu = 1 - fu;
        if (d.getAxis().isHorizontal()) return new float[]{fu, fv}; // sides keep their up direction
        return switch (o & 3) {
            case 1 -> new float[]{1 - fv, fu};
            case 2 -> new float[]{1 - fu, 1 - fv};
            case 3 -> new float[]{fv, 1 - fu};
            default -> new float[]{fu, fv};
        };
    }

    /** Point on the edge of face d at parameter t (0..1), as (u, v) on the top plane. */
    static float[] edgePoint(Direction d, float t) {
        return switch (d) {
            case NORTH -> new float[]{t, 0f};
            case SOUTH -> new float[]{t, 1f};
            case WEST -> new float[]{0f, t};
            default -> new float[]{1f, t}; // EAST
        };
    }

    /** Vertical quad on face d between edge points a and b, from bottoms ba/bb up to tops ta/tb (block units). */
    static void sideQuad(QuadEmitter e, Mesh faces, Direction d, float[] a, float[] b, float ta, float tb, float ba, float bb) {
        boolean swap = d == Direction.NORTH || d == Direction.EAST; // edge parameter runs right-to-left there
        float[] L = swap ? b : a, R = swap ? a : b;
        float tl = swap ? tb : ta, tr = swap ? ta : tb, bl = swap ? bb : ba, br = swap ? ba : bb;
        float[] q = {L[0], tl, L[1], L[0], bl, L[1], R[0], br, R[1], R[0], tr, R[1]};
        polygon(e, faces, d, q, new float[]{tl, tl, tr, tr});
    }

    /**
     * A polygon (3 or 4 vertices, x y z each, winding order of the face) once per material quad facing d.
     * edgeTop: for sides, the height of the top edge above each vertex (texture follows the slope).
     */
    static void polygon(QuadEmitter e, Mesh faces, Direction d, float[] p, float[] edgeTop) {
        int nv = p.length / 3;
        if (nv < 3) return;
        int[] idx = nv == 3 ? new int[]{0, 1, 2, 2} : new int[]{0, 1, 2, 3};
        faces.forEach(mq -> {
            if (mq.nominalFace() != d) return;
            float u0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v0 = Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                u0 = Math.min(u0, mq.u(i));
                u1 = Math.max(u1, mq.u(i));
                v0 = Math.min(v0, mq.v(i));
                v1 = Math.max(v1, mq.v(i));
            }
            e.copyFrom(mq);
            for (int i = 0; i < 4; i++) {
                int k = idx[i];
                float px = p[k * 3], py = p[k * 3 + 1], pz = p[k * 3 + 2];
                float top = edgeTop == null ? 1f : edgeTop[Math.min(k, edgeTop.length - 1)];
                float fu, fv;
                switch (d) {
                    case UP -> { fu = px; fv = pz; }
                    case DOWN -> { fu = px; fv = 1 - pz; }
                    case NORTH -> { fu = 1 - px; fv = top - py; }
                    case SOUTH -> { fu = px; fv = top - py; }
                    case WEST -> { fu = pz; fv = top - py; }
                    default -> { fu = 1 - pz; fv = top - py; }
                }
                float[] f = orient(d, clamp01(fu), clamp01(fv));
                e.pos(i, px, py, pz);
                e.uv(i, u0 + (u1 - u0) * f[0], v0 + (v1 - v0) * f[1]);
            }
            e.nominalFace(d);
            e.cullFace(null);
            e.emit();
        });
    }

    private static float clamp01(float f) {
        return f < 0 ? 0 : f > 1 ? 1 : f;
    }
}
