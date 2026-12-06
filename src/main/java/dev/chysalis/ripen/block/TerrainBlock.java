package dev.chysalis.ripen.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
public class TerrainBlock extends Block implements net.minecraft.world.level.block.BucketPickup,
        net.minecraft.world.level.block.LiquidBlockContainer {
    public static final int STEPS = 4;
    public static final IntegerProperty NW = IntegerProperty.create("nw", 0, STEPS);
    public static final IntegerProperty NE = IntegerProperty.create("ne", 0, STEPS);
    public static final IntegerProperty SW = IntegerProperty.create("sw", 0, STEPS);
    public static final IntegerProperty SE = IntegerProperty.create("se", 0, STEPS);

    /** Water or lava held in the empty part of the block (fluid-logging, like waterlogged slabs). */
    public static final net.minecraft.world.level.block.state.properties.EnumProperty<TerrainFluid> FLUID =
            net.minecraft.world.level.block.state.properties.EnumProperty.create("fluid", TerrainFluid.class);

    private static final VoxelShape[] SHAPES = new VoxelShape[625];
    private static final VoxelShape[] HANGING = new VoxelShape[625];

    private final Block material;

    public TerrainBlock(Block material, Properties properties) {
        super(properties);
        this.material = material;
        BlockState d = stateDefinition.any().setValue(NW, 2).setValue(NE, 2).setValue(SW, 2).setValue(SE, 2);
        if (d.hasProperty(FLUID)) d = d.setValue(FLUID, TerrainFluid.NONE);
        registerDefaultState(d);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NW, NE, SW, SE);
        if (!hanging()) builder.add(FLUID); // ceilings stay dry (fewer block states)
    }

    /** True for the ceiling variant (cave roofs): the shape hangs from the top of the block. */
    public boolean hanging() {
        return false;
    }

    // ---- fluid-logging ------------------------------------------------------------------------------

    @Override
    protected net.minecraft.world.level.material.FluidState getFluidState(BlockState state) {
        if (!state.hasProperty(FLUID)) return super.getFluidState(state);
        return switch (state.getValue(FLUID)) {
            case WATER -> net.minecraft.world.level.material.Fluids.WATER.getSource(false);
            case LAVA -> net.minecraft.world.level.material.Fluids.LAVA.getSource(false);
            default -> super.getFluidState(state);
        };
    }

    @Override
    protected BlockState updateShape(BlockState state, net.minecraft.world.level.LevelReader level,
                                     net.minecraft.world.level.ScheduledTickAccess ticks, BlockPos pos, net.minecraft.core.Direction dir,
                                     BlockPos neighborPos, BlockState neighbor, net.minecraft.util.RandomSource random) {
        TerrainFluid f = fluid(state);
        if (f != TerrainFluid.NONE) {
            var fluid = f.fluid();
            ticks.scheduleTick(pos, fluid, fluid.getTickDelay(level));
        }
        return super.updateShape(state, level, ticks, pos, dir, neighborPos, neighbor, random);
    }

    @Override
    public boolean canPlaceLiquid(net.minecraft.world.entity.LivingEntity owner, BlockGetter level,
                                  BlockPos pos, BlockState state, net.minecraft.world.level.material.Fluid fluid) {
        return state.hasProperty(FLUID) && state.getValue(FLUID) == TerrainFluid.NONE && TerrainFluid.of(fluid) != TerrainFluid.NONE;
    }

    @Override
    public boolean placeLiquid(net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockState state,
                               net.minecraft.world.level.material.FluidState fluidState) {
        TerrainFluid f = TerrainFluid.of(fluidState.getType());
        if (!state.hasProperty(FLUID) || state.getValue(FLUID) != TerrainFluid.NONE || f == TerrainFluid.NONE) return false;
        if (!level.isClientSide()) {
            level.setBlock(pos, state.setValue(FLUID, f), Block.UPDATE_ALL);
            level.scheduleTick(pos, fluidState.getType(), fluidState.getType().getTickDelay(level));
        }
        return true;
    }

    @Override
    public net.minecraft.world.item.ItemStack pickupBlock(net.minecraft.world.entity.LivingEntity owner,
                                                          net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockState state) {
        TerrainFluid f = fluid(state);
        if (f == TerrainFluid.NONE) return net.minecraft.world.item.ItemStack.EMPTY;
        level.setBlock(pos, state.setValue(FLUID, TerrainFluid.NONE), Block.UPDATE_ALL);
        return new net.minecraft.world.item.ItemStack(f == TerrainFluid.WATER
                ? net.minecraft.world.item.Items.WATER_BUCKET : net.minecraft.world.item.Items.LAVA_BUCKET);
    }

    @Override
    public java.util.Optional<net.minecraft.sounds.SoundEvent> getPickupSound() {
        return net.minecraft.world.level.material.Fluids.WATER.getPickupSound();
    }

    /** The state with a fluid in its empty part (NONE: dry); unchanged for blocks that can't hold one. */
    public static BlockState withFluid(BlockState s, TerrainFluid f) {
        return s.hasProperty(FLUID) ? s.setValue(FLUID, f) : s;
    }

    /** The fluid a state holds (NONE for ceilings and dry blocks). */
    public static TerrainFluid fluid(BlockState s) {
        return s.hasProperty(FLUID) ? s.getValue(FLUID) : TerrainFluid.NONE;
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

    /**
     * 4x4 columns, each as high as the surface at its centre (at least one bit, so the block is never empty).
     * Hanging (ceiling) blocks: the same columns hanging down from the top of the block.
     */
    public static VoxelShape shape(BlockState s) {
        int i = index(s);
        boolean hang = s.getBlock() instanceof TerrainBlock t && t.hanging();
        VoxelShape[] cache = hang ? HANGING : SHAPES;
        VoxelShape v = cache[i];
        if (v == null) {
            int[] c = corners(s);
            v = Shapes.empty();
            for (int z = 0; z < 4; z++)
                for (int x = 0; x < 4; x++) {
                    int h = Math.min(16, Math.round(height(c, (x + 0.5f) / 4f, (z + 0.5f) / 4f)));
                    if (h > 0) v = Shapes.or(v, hang ? Block.box(x * 4, 16 - h, z * 4, x * 4 + 4, 16, z * 4 + 4)
                            : Block.box(x * 4, 0, z * 4, x * 4 + 4, h, z * 4 + 4));
                }
            v = v.isEmpty() ? (hang ? Block.box(0, 15, 0, 16, 16, 16) : Block.box(0, 0, 0, 16, 1, 16)) : v.optimize();
            cache[i] = v;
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
        // Nothing hides a neighbour's face: the drawn surface follows the slope across blocks (TerrainMesher.ext) and
        // can be lower than the stored corners, so faces hidden by the stored shape showed as holes (0.5.2 snow).
        return Shapes.empty();
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    /** Grass and dirt terrain grow and lose grass like vanilla grass blocks (see {@link #randomTick}). */
    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return material != null && !hanging() && (material == Blocks.GRASS_BLOCK || material == Blocks.DIRT);
    }

    /**
     * Grass terrain under a solid block turns into dirt terrain; otherwise, in light, it spreads to dirt
     * nearby (vanilla dirt -> grass block, dirt terrain -> grass terrain of the same shape). Dirt terrain turns
     * green when grass (vanilla or terrain) is next to it, so vanilla grass spreads onto slopes too.
     * Chysalis 0.7+ grows grass bits on chiseled dirt next to any of these by itself.
     */
    @Override
    protected void randomTick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos,
                              net.minecraft.util.RandomSource random) {
        boolean covered = covered(level, pos);
        if (material == Blocks.GRASS_BLOCK) {
            if (covered) {
                swap(level, pos, state, Blocks.DIRT);
                return;
            }
            if (level.getMaxLocalRawBrightness(pos.above()) < 9) return;
            for (int i = 0; i < 4; i++) {
                BlockPos p = pos.offset(random.nextInt(3) - 1, random.nextInt(5) - 3, random.nextInt(3) - 1);
                BlockState t = level.getBlockState(p);
                if (covered(level, p) || level.getMaxLocalRawBrightness(p.above()) < 4) continue;
                if (t.is(Blocks.DIRT)) {
                    level.setBlockAndUpdate(p, Blocks.GRASS_BLOCK.defaultBlockState());
                } else if (t.getBlock() instanceof TerrainBlock tb && tb.material() == Blocks.DIRT && !tb.hanging()) {
                    tb.swap(level, p, t, Blocks.GRASS_BLOCK);
                }
            }
        } else if (material == Blocks.DIRT && !covered && level.getMaxLocalRawBrightness(pos.above()) >= 9) {
            for (int i = 0; i < 4; i++) {
                BlockPos p = pos.offset(random.nextInt(3) - 1, random.nextInt(5) - 1, random.nextInt(3) - 1);
                BlockState t = level.getBlockState(p);
                if (t.is(Blocks.GRASS_BLOCK) || t.getBlock() instanceof TerrainBlock tb && tb.material() == Blocks.GRASS_BLOCK) {
                    swap(level, pos, state, Blocks.GRASS_BLOCK);
                    return;
                }
            }
        }
    }

    /** A solid block (or one whose bottom face is sturdy) right above: grass can't live under it. */
    private static boolean covered(net.minecraft.world.level.LevelReader level, BlockPos pos) {
        BlockState above = level.getBlockState(pos.above());
        return above.isSolidRender() || above.isFaceSturdy(level, pos.above(), net.minecraft.core.Direction.DOWN)
                && !above.is(net.minecraft.tags.BlockTags.SNOW) && above.getFluidState().isEmpty() && !above.isAir()
                && above.getCollisionShape(level, pos.above()).max(net.minecraft.core.Direction.Axis.Y) >= 1;
    }

    /** The same corners (and fluid) in the terrain block of another material. */
    void swap(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, Block to) {
        TerrainBlock t = RipenBlocks.terrain(to);
        if (t == null) return;
        BlockState n = t.defaultBlockState().setValue(NW, state.getValue(NW)).setValue(NE, state.getValue(NE))
                .setValue(SW, state.getValue(SW)).setValue(SE, state.getValue(SE));
        if (state.hasProperty(FLUID) && n.hasProperty(FLUID)) n = n.setValue(FLUID, state.getValue(FLUID));
        level.setBlock(pos, n, Block.UPDATE_ALL);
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
