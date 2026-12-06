package dev.chysalis.ripen.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Chiseled tree wood (trees stage 2, docs/PLAN_TREES.md): a square trunk or branch piece of a log, as block state
 * only. A centred square core {@code 2 * width} bits wide and arms to the connected neighbours: up / down as wide as
 * the core (trunks taper block by block), sideways at most 4 bits (slim branches and twigs).
 * <p>
 * Mining it gives the log (loot, name, tags of the log; tree feller mods see a log). Chysalis tools read it as log
 * bits in exactly this shape ({@code BlockBits}), so chiseling keeps the look.
 */
public class WoodBlock extends Block {
    public static final IntegerProperty WIDTH = IntegerProperty.create("width", 1, 8); // x2 bits
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH, EAST = BlockStateProperties.EAST,
            SOUTH = BlockStateProperties.SOUTH, WEST = BlockStateProperties.WEST, UP = BlockStateProperties.UP,
            DOWN = BlockStateProperties.DOWN;
    /**
     * Placed where there was no log (a twig into the crown, a bridge between diagonal logs): stands for the leaves or
     * air it replaced when trees are looked at again (neighbouring chunks decide the same way).
     */
    public static final BooleanProperty ADDED = BooleanProperty.create("added");
    /** Sideways arms are at most this many bits wide. */
    public static final int ARM_MAX = 4;
    private static final VoxelShape[] SHAPES = new VoxelShape[8 * 64];
    private static final byte[][] MASKS = new byte[8 * 64][];

    private final Block log;

    public WoodBlock(Block log, Properties properties) {
        super(properties);
        this.log = log;
        BlockState d = stateDefinition.any().setValue(WIDTH, 8).setValue(ADDED, false);
        for (Direction dir : Direction.values()) d = d.setValue(prop(dir), false);
        registerDefaultState(d);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(WIDTH, NORTH, EAST, SOUTH, WEST, UP, DOWN, ADDED);
    }

    public Block log() {
        return log;
    }

    /** The log with the given axis (for its textures). */
    public BlockState logState(Direction.Axis axis) {
        BlockState s = log.defaultBlockState();
        return s.hasProperty(BlockStateProperties.AXIS) ? s.setValue(BlockStateProperties.AXIS, axis) : s;
    }

    public static BooleanProperty prop(Direction d) {
        return switch (d) {
            case NORTH -> NORTH;
            case SOUTH -> SOUTH;
            case EAST -> EAST;
            case WEST -> WEST;
            case UP -> UP;
            default -> DOWN;
        };
    }

    /** Core width in bits. */
    public static int width(BlockState s) {
        return s.getValue(WIDTH) * 2;
    }

    /** Width in bits of the arm towards d (0 if not connected). */
    public static int arm(BlockState s, Direction d) {
        if (!(s.getBlock() instanceof WoodBlock) || !s.getValue(prop(d))) return 0;
        int w = width(s);
        return d.getAxis() == Direction.Axis.Y ? w : Math.min(w, ARM_MAX);
    }

    public BlockState with(int widthBits, boolean n, boolean e, boolean s, boolean w, boolean up, boolean down) {
        return defaultBlockState().setValue(WIDTH, Math.max(1, Math.min(8, (widthBits + 1) / 2)))
                .setValue(NORTH, n).setValue(EAST, e).setValue(SOUTH, s).setValue(WEST, w).setValue(UP, up).setValue(DOWN, down);
    }

    private static int index(BlockState s) {
        int i = s.getValue(WIDTH) - 1;
        for (Direction d : Direction.values()) i = i * 2 + (s.getValue(prop(d)) ? 1 : 0);
        return i;
    }

    /**
     * The boxes (bits, minX, minY, minZ, maxX, maxY, maxZ) of a state: core, then one arm per connected side.
     */
    public static int[][] boxes(BlockState s) {
        int w = width(s), c0 = 8 - w / 2, c1 = 8 + w / 2;
        java.util.List<int[]> out = new java.util.ArrayList<>();
        out.add(new int[]{c0, c0, c0, c1, c1, c1});
        for (Direction d : Direction.values()) {
            int a = arm(s, d);
            if (a == 0) continue;
            int a0 = 8 - a / 2, a1 = 8 + a / 2;
            out.add(switch (d) {
                case UP -> new int[]{c0, c1, c0, c1, 16, c1};
                case DOWN -> new int[]{c0, 0, c0, c1, c0, c1};
                case NORTH -> new int[]{a0, a0, 0, a1, a1, c0};
                case SOUTH -> new int[]{a0, a0, c1, a1, a1, 16};
                case WEST -> new int[]{0, a0, a0, c0, a1, a1};
                default -> new int[]{c1, a0, a0, 16, a1, a1}; // EAST
            });
        }
        return out.toArray(new int[0][]);
    }

    public static VoxelShape shape(BlockState s) {
        int i = index(s);
        VoxelShape v = SHAPES[i];
        if (v == null) {
            v = Shapes.empty();
            for (int[] b : boxes(s)) if (b[3] > b[0] && b[4] > b[1] && b[5] > b[2])
                v = Shapes.or(v, Block.box(b[0], b[1], b[2], b[3], b[4], b[5]));
            v = v.optimize();
            SHAPES[i] = v;
        }
        return v;
    }

    /** 4096 voxels (x + 16 * (y + 16 * z)) for Chysalis. */
    public static byte[] mask(BlockState s) {
        int i = index(s);
        byte[] m = MASKS[i];
        if (m == null) {
            m = new byte[4096];
            for (int[] b : boxes(s))
                for (int z = b[2]; z < b[5]; z++)
                    for (int y = b[1]; y < b[4]; y++)
                        for (int x = b[0]; x < b[3]; x++) m[x + 16 * (y + 16 * z)] = 1;
            MASKS[i] = m;
        }
        return m;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape(state);
    }

    /** Leaves, cocoa, vines and mushrooms hold on to it as to a log. */
    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.block();
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state) {
        return Shapes.empty();
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    public Item asItem() {
        return log.asItem();
    }
}
