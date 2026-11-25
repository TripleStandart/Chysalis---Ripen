package dev.chysalis.ripen.block;

import dev.chysalis.ripen.core.Corners;
import dev.chysalis.ripen.core.Geometry;
import dev.chysalis.ripen.core.Shape;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Collision / outline / occlusion shapes: the cell as 4x4 columns of 1/4 block, each as high as the
 * surface at its centre. Walking up is like a gentle staircase (every step is at most 4/16, well under
 * the 0.6 step height), and only 36 shapes exist, shared by every material.
 */
public final class RipenShapes {
    private static final int GRID = 4;
    private static final VoxelShape[] SHAPES = new VoxelShape[Shape.VALUES.length * 4];

    static {
        for (Shape s : Shape.VALUES)
            for (int f = 0; f < 4; f++) SHAPES[s.ordinal() * 4 + f] = build(Corners.of(s, f));
    }

    private RipenShapes() {}

    public static VoxelShape get(BlockState state) {
        return SHAPES[state.getValue(RipenedBlock.SHAPE).ordinal() * 4 + RipenedBlock.facingIndex(state.getValue(RipenedBlock.FACING))];
    }

    private static VoxelShape build(Corners c) {
        int[] h = Geometry.columns(c, GRID);
        int step = 16 / GRID;
        VoxelShape out = Shapes.empty();
        for (int z = 0; z < GRID; z++)
            for (int x = 0; x < GRID; x++)
                out = Shapes.or(out, Block.box(x * step, 0, z * step, (x + 1) * step, h[x + GRID * z], (z + 1) * step));
        return out.optimize();
    }
}
