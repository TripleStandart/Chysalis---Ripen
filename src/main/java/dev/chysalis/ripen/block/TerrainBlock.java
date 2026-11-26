package dev.chysalis.ripen.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Generated chiseled terrain stored in the block state: the shape catalogue. The four corner heights of the
 * block's surface, each 0..4 quarter blocks, are four block-state properties (625 shapes per material). The
 * surface between them is the bilinear patch through the corners, so neighbouring blocks always meet exactly
 * (shared corners, straight edges).
 *
 * <p>No block entity, no NBT: a chunk full of it is saved, loaded and sent like plain stone (palette
 * compression), collision is a precomputed shape per state, and the client caches one mesh per state.
 * Chysalis 0.6.0+ tools read it as bits of the material (see {@link TerrainBits}); the first edit turns it
 * into a normal chiseled block. Copies the material's properties, loot, name and tags, like {@link RipenedBlock}.
 */
public class TerrainBlock extends Block {
    public static final int STEPS = 4;
    public static final IntegerProperty NW = IntegerProperty.create("nw", 0, STEPS);
    public static final IntegerProperty NE = IntegerProperty.create("ne", 0, STEPS);
    public static final IntegerProperty SW = IntegerProperty.create("sw", 0, STEPS);
    public static final IntegerProperty SE = IntegerProperty.create("se", 0, STEPS);

    private static final VoxelShape[] SHAPES = new VoxelShape[625];

    private final Block material;

    public TerrainBlock(Block material, Properties properties) {
        super(properties);
        this.material = material;
        registerDefaultState(stateDefinition.any().setValue(NW, 2).setValue(NE, 2).setValue(SW, 2).setValue(SE, 2));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NW, NE, SW, SE);
    }

    public Block material() {
        return material;
    }

    public BlockState materialState() {
        return material.defaultBlockState();
    }

    /** Corner heights in bits (0..16): north-west, north-east, south-west, south-east. */
    public static int[] corners(BlockState s) {
        int q = 16 / STEPS;
        return new int[]{s.getValue(NW) * q, s.getValue(NE) * q, s.getValue(SW) * q, s.getValue(SE) * q};
    }

    /** 0..624, a dense index of the corner combination. */
    public static int index(BlockState s) {
        return index(s.getValue(NW), s.getValue(NE), s.getValue(SW), s.getValue(SE));
    }

    public static int index(int nw, int ne, int sw, int se) {
        return nw + 5 * (ne + 5 * (sw + 5 * se));
    }

    /** Corners (quarter steps) of a dense index. */
    public static int[] cornersOf(int index) {
        return new int[]{index % 5, index / 5 % 5, index / 25 % 5, index / 125 % 5};
    }

    /** Bilinear surface height in bits at (u, v) in 0..1 (x, z) from corners in bits. */
    public static float height(int[] c, float u, float v) {
        float n = c[0] + (c[1] - c[0]) * u, s = c[2] + (c[3] - c[2]) * u;
        return n + (s - n) * v;
    }

    /**
     * Quantises a height in bits (relative to the block's bottom) to a corner step 0..4, rounding halves down
     * (a 2-bit snow layer stays 0, not a quarter block: no snow or slabs raised above what was there).
     */
    public static int step(int bits) {
        int q = 16 / STEPS;
        return Math.max(0, Math.min(STEPS, Math.floorDiv(bits + q / 2 - 1, q)));
    }

    public BlockState withCorners(int nw, int ne, int sw, int se) {
        return defaultBlockState().setValue(NW, nw).setValue(NE, ne).setValue(SW, sw).setValue(SE, se);
    }

    /** 4x4 columns, each as high as the surface at its centre (at least one bit, so the block is never empty). */
    public static VoxelShape shape(BlockState s) {
        int i = index(s);
        VoxelShape v = SHAPES[i];
        if (v == null) {
            int[] c = corners(s);
            v = Shapes.empty();
            for (int z = 0; z < 4; z++)
                for (int x = 0; x < 4; x++) {
                    int h = Math.round(height(c, (x + 0.5f) / 4f, (z + 0.5f) / 4f));
                    if (h > 0) v = Shapes.or(v, Block.box(x * 4, 0, z * 4, x * 4 + 4, Math.min(16, h), z * 4 + 4));
                }
            v = v.isEmpty() ? Block.box(0, 0, 0, 16, 1, 16) : v.optimize();
            SHAPES[i] = v;
        }
        return v;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape(state);
    }

    /**
     * Support counts as a full block: mobs spawn on slopes, The Veiled and other mods find standing spots,
     * snow, torches and plants hold on top (collision and the outline keep the real shape).
     */
    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.block();
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state) {
        return shape(state);
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return false;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    public Item asItem() {
        return material.asItem();
    }
}
