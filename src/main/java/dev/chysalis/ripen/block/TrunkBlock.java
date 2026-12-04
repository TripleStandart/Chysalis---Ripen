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
 * A round tree trunk (first stage of detailed trees, see docs/PLAN_TREES.md): a vertical log drawn as a 12-sided
 * column of the log's bark, radius 3..8 bits (8 = as wide as the block), so trunks taper towards the top. Block state
 * only (6 states per log), loot / name / tags of the log: mining it gives the log, leaves count it as a log.
 */
public class TrunkBlock extends Block {
    public static final int MIN_RADIUS = 3, MAX_RADIUS = 8;
    public static final IntegerProperty RADIUS = IntegerProperty.create("radius", MIN_RADIUS, MAX_RADIUS);
    private static final VoxelShape[] SHAPES = new VoxelShape[MAX_RADIUS + 1];

    private final Block log;

    public TrunkBlock(Block log, Properties properties) {
        super(properties);
        this.log = log;
        registerDefaultState(stateDefinition.any().setValue(RADIUS, MAX_RADIUS));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(RADIUS);
    }

    public Block log() {
        return log;
    }

    /** The vertical log this trunk stands for. */
    public BlockState logState() {
        BlockState s = log.defaultBlockState();
        var axis = net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
        return s.hasProperty(axis) ? s.setValue(axis, net.minecraft.core.Direction.Axis.Y) : s;
    }

    public BlockState withRadius(int r) {
        return defaultBlockState().setValue(RADIUS, Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, r)));
    }

    public static VoxelShape shape(int r) {
        VoxelShape v = SHAPES[r];
        if (v == null) {
            // an octagon-ish column: a cross of two boxes (close to the round drawing, cheap to collide with)
            double a = r, b = Math.round(r * 0.7);
            v = Shapes.or(Block.box(8 - a, 0, 8 - b, 8 + a, 16, 8 + b), Block.box(8 - b, 0, 8 - a, 8 + b, 16, 8 + a)).optimize();
            SHAPES[r] = v;
        }
        return v;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape(state.getValue(RADIUS));
    }

    /** Things attached to the trunk (cocoa, vines, mushrooms on its side, leaves) hold on as on a log. */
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
