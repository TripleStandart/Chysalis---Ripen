package dev.chysalis.ripen.client;

import dev.chysalis.ripen.block.WoodBlock;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Predicate;

/**
 * Chiseled tree wood ({@link WoodBlock}): the square core and arms as boxes with the log's bark and end grain
 * (arms along x / z use the log's sideways textures). Where an arm meets a narrower neighbour, the step is drawn as a
 * frame around the neighbour's arm; faces between equally wide pieces aren't drawn.
 */
final class WoodMesher {
    private WoodMesher() {}

    static void emit(QuadEmitter e, BlockAndTintGetter view, BlockPos pos, BlockState state, Predicate<Direction> cull) {
        WoodBlock b = (WoodBlock) state.getBlock();
        Mesh fy = MaterialFaces.of(b.logState(Direction.Axis.Y), view, pos);
        Mesh fx = MaterialFaces.of(b.logState(Direction.Axis.X), view, pos);
        Mesh fz = MaterialFaces.of(b.logState(Direction.Axis.Z), view, pos);
        int w = WoodBlock.width(state), c0 = 8 - w / 2, c1 = 8 + w / 2;
        // core
        int[] core = {c0, c0, c0, c1, c1, c1};
        for (Direction d : Direction.values()) {
            int a = WoodBlock.arm(state, d);
            if (a >= w) continue; // an arm as wide as the core goes on from this face
            face(e, view, pos, fy, d, core, cull, state, null);
        }
        // arms
        for (Direction d : Direction.values()) {
            int a = WoodBlock.arm(state, d);
            if (a == 0) continue;
            int a0 = 8 - a / 2, a1 = 8 + a / 2;
            int[] box = switch (d) {
                case UP -> new int[]{c0, c1, c0, c1, 16, c1};
                case DOWN -> new int[]{c0, 0, c0, c1, c0, c1};
                case NORTH -> new int[]{a0, a0, 0, a1, a1, c0};
                case SOUTH -> new int[]{a0, a0, c1, a1, a1, 16};
                case WEST -> new int[]{0, a0, a0, c0, a1, a1};
                default -> new int[]{c1, a0, a0, 16, a1, a1};
            };
            Mesh f = d.getAxis() == Direction.Axis.Y ? fy : d.getAxis() == Direction.Axis.X ? fx : fz;
            for (Direction s : Direction.values()) {
                if (s == d.getOpposite()) continue; // against the core
                face(e, view, pos, f, s, box, cull, state, s == d ? d : null);
            }
        }
    }

    /** One face of a box; at the block boundary it is culled by a full neighbour, and the end of an arm (arm != null) only shows outside the neighbour's arm. */
    private static void face(QuadEmitter e, BlockAndTintGetter view, BlockPos pos, Mesh f, Direction d, int[] box,
                             Predicate<Direction> cull, BlockState state, Direction arm) {
        int plane = switch (d) {
            case DOWN -> box[1];
            case UP -> box[4];
            case NORTH -> box[2];
            case SOUTH -> box[5];
            case WEST -> box[0];
            default -> box[3];
        };
        boolean boundary = plane == 0 || plane == 16;
        // face rectangle in the plane's (u, v)
        int u0, v0, u1, v1;
        switch (d.getAxis()) {
            case X -> { u0 = box[2]; u1 = box[5]; v0 = box[1]; v1 = box[4]; }
            case Y -> { u0 = box[0]; u1 = box[3]; v0 = box[2]; v1 = box[5]; }
            default -> { u0 = box[0]; u1 = box[3]; v0 = box[1]; v1 = box[4]; }
        }
        if (u1 <= u0 || v1 <= v0) return;
        if (boundary) {
            BlockState n = view.getBlockState(pos.relative(d));
            if (n.getBlock() instanceof WoodBlock) {
                int na = WoodBlock.arm(n, d.getOpposite());
                if (na == 0 && WoodBlock.width(n) == 16 && d.getAxis() != Direction.Axis.Y) na = 16;
                if (na > 0) {
                    // the neighbour's arm covers the middle square of side na (centred on the block's axis line)
                    int i0, i1, j0, j1;
                    if (d.getAxis() == Direction.Axis.Y) {
                        i0 = j0 = 8 - na / 2;
                        i1 = j1 = 8 + na / 2;
                    } else {
                        i0 = j0 = 8 - Math.min(na, 16) / 2;
                        i1 = j1 = 8 + Math.min(na, 16) / 2;
                        if (WoodBlock.arm(n, d.getOpposite()) == 0) { // a full-width neighbour without an arm: its whole side
                            i0 = j0 = 0;
                            i1 = j1 = 16;
                        }
                    }
                    frame(e, f, d, plane, u0, v0, u1, v1, Math.max(u0, i0), Math.max(v0, j0), Math.min(u1, i1), Math.min(v1, j1));
                    return;
                }
            }
            if (arm == null && cull.test(d)) return;
            if (arm != null && n.canOcclude() && Block.isShapeFullBlock(n.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO))) return;
        }
        rect(e, f, d, plane, u0, v0, u1, v1);
    }

    /** The rectangle minus an inner rectangle (nothing if the inner one covers it). */
    private static void frame(QuadEmitter e, Mesh f, Direction d, int plane, int u0, int v0, int u1, int v1, int i0, int j0, int i1, int j1) {
        if (i1 <= i0 || j1 <= j0) {
            rect(e, f, d, plane, u0, v0, u1, v1);
            return;
        }
        if (i0 <= u0 && j0 <= v0 && i1 >= u1 && j1 >= v1) return;
        rect(e, f, d, plane, u0, v0, u1, j0);  // below
        rect(e, f, d, plane, u0, j1, u1, v1);  // above
        rect(e, f, d, plane, u0, j0, i0, j1);  // left
        rect(e, f, d, plane, i1, j0, u1, j1);  // right
    }

    /** An axis-aligned face in the plane (bits), vanilla vertex order for its direction. */
    static void rect(QuadEmitter e, Mesh f, Direction d, int plane, int u0, int v0, int u1, int v1) {
        if (u1 <= u0 || v1 <= v0) return;
        float p = plane / 16f, a0 = u0 / 16f, a1 = u1 / 16f, b0 = v0 / 16f, b1 = v1 / 16f;
        float[] q = switch (d) {
            case DOWN -> new float[]{a0, p, b1, a0, p, b0, a1, p, b0, a1, p, b1};
            case UP -> new float[]{a0, p, b0, a0, p, b1, a1, p, b1, a1, p, b0};
            case NORTH -> new float[]{a1, b1, p, a1, b0, p, a0, b0, p, a0, b1, p};
            case SOUTH -> new float[]{a0, b1, p, a0, b0, p, a1, b0, p, a1, b1, p};
            case WEST -> new float[]{p, b1, a0, p, b0, a0, p, b0, a1, p, b1, a1};
            default -> new float[]{p, b1, a1, p, b0, a1, p, b0, a0, p, b1, a0}; // EAST
        };
        Faces.polygon(e, f, d, q, null);
    }
}
