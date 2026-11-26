package dev.chysalis.ripen.gen;

import dev.chysalis.ripen.block.RipenBlocks;
import dev.chysalis.ripen.block.RipenedBlock;
import dev.chysalis.ripen.compat.Mods;
import dev.chysalis.ripen.config.RipenConfig;
import dev.chysalis.ripen.core.Planner;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Finds what you would stand on in one column: from the heightmap top downwards, through air, leaves
 * and anything without collision (plants, thin snow, torches), to the first block with collision or a
 * fluid. Usually 1-3 block reads per column.
 */
public final class Scanner {
    private Scanner() {}

    /** Result of one column. */
    public static final class Column {
        /** Planner height: y of the standing block / fluid surface, or {@link Planner#UNKNOWN}. */
        public int eff;
        /** y of the ground block (valid if {@link #eligible}). */
        public int y;
        /** The column's top is ripenable ground with room above. */
        public boolean eligible;
        /** The plant above must be removed when the block ripens. */
        public boolean clearAbove;
        /** The ground's material (the block itself, or the material of an already ripened block). */
        public Block material;
        /** The ground is rock (#ripen:rocky): more sharp edges in the chiseled algorithm. */
        public boolean rocky;
        /** The ground block is already Ripen chiseled terrain (re-run). */
        public boolean recipe;
        /** Top of the column in bits (1/16 block): what you stand on, slabs and snow layers included. */
        public int top16;
        /** The top block is a slab or snow layer standing for {@link #material} (it gets replaced). */
        public boolean partial;
        /** Water or lava above the ground (chiseled algorithm with underwater / lava on), else NONE. */
        public dev.chysalis.ripen.block.TerrainFluid fluid;
        /** y of the topmost fluid block (valid if {@link #fluid} is not NONE). */
        public int fluidTop;
        /** The topmost fluid block is a source (a lake or sea surface, not a stream running down a hill). */
        public boolean fluidSource;

        void reset() {
            eff = Planner.UNKNOWN;
            y = 0;
            eligible = false;
            clearAbove = false;
            material = null;
            rocky = false;
            recipe = false;
            top16 = dev.chysalis.ripen.core.SurfacePlanner.UNKNOWN;
            partial = false;
            fluid = dev.chysalis.ripen.block.TerrainFluid.NONE;
            fluidTop = 0;
            fluidSource = false;
        }
    }

    public static void scan(ColumnSource src, int x, int z, RipenConfig cfg, Column out) {
        scan(src, x, z, cfg, out, false);
    }

    /** @param chiseledMode count any natural block, slabs and snow layers (chiseled algorithm) */
    public static void scan(ColumnSource src, int x, int z, RipenConfig cfg, Column out, boolean chiseledMode) {
        out.reset();
        int top = src.top(x, z);
        if (top == ColumnSource.UNKNOWN) return;
        int stop = Math.max(src.minY(), top - 1 - cfg.scan_depth);
        BlockState above = null; // the block right above the current one, if it was looked through
        boolean standing = false; // something (log, mushroom block) stands on this column's ground
        int standingY = 0;
        for (int y = top - 1; y >= stop; y--) {
            BlockState s = src.get(x, y, z);
            if (s.isAir()) {
                above = null;
                continue;
            }
            if (s.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock tb && !tb.hanging()) {
                // catalogue terrain (already ripened): its surface counts, it doesn't ripen again
                int[] c = dev.chysalis.ripen.block.TerrainBlock.corners(s);
                out.eff = y;
                out.y = y;
                out.top16 = y * 16 + Math.round((c[0] + c[1] + c[2] + c[3]) / 4f);
                out.material = tb.material();
                out.recipe = true;
                return;
            }
            if (!s.getFluidState().isEmpty()) {
                // chiseled algorithm: look through water / lava (and seagrass, kelp) down to the bed
                var f = chiseledMode ? dev.chysalis.ripen.block.TerrainFluid.of(s.getFluidState().getType())
                        : dev.chysalis.ripen.block.TerrainFluid.NONE;
                boolean through = f == dev.chysalis.ripen.block.TerrainFluid.WATER ? cfg.underwater
                        : f == dev.chysalis.ripen.block.TerrainFluid.LAVA && cfg.lava;
                boolean liquid = s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock
                        || s.is(net.minecraft.world.level.block.Blocks.BUBBLE_COLUMN);
                boolean plant = !liquid && s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
                if (through && (liquid || plant) && (out.fluid == dev.chysalis.ripen.block.TerrainFluid.NONE || out.fluid == f)) {
                    if (out.fluid == dev.chysalis.ripen.block.TerrainFluid.NONE) {
                        out.fluid = f;
                        out.fluidTop = y;
                        out.fluidSource = s.getFluidState().isSource();
                        stop = Math.max(src.minY(), y - 1 - cfg.scan_depth); // the bed may be deep below the surface
                    }
                    above = liquid ? null : s;
                    continue;
                }
                if (out.fluid != dev.chysalis.ripen.block.TerrainFluid.NONE) { // something waterlogged on the bed: keep it
                    out.eff = y;
                    out.top16 = (y + 1) * 16;
                    return;
                }
                out.eff = y; // water / lava surface (or a waterlogged block): never drop towards it
                out.top16 = (y + 1) * 16;
                return;
            }
            if (chiseledMode) {
                // snow layers and bottom slabs are part of the ground, at their real height
                Block partial = partialMaterial(s);
                if (partial != null) {
                    int bits = s.getBlock() instanceof net.minecraft.world.level.block.SnowLayerBlock
                            ? 2 * s.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) : 8;
                    out.eff = y;
                    out.y = y;
                    out.top16 = y * 16 + bits;
                    out.material = partial;
                    out.partial = true;
                    out.rocky = partial.defaultBlockState().is(RipenTags.ROCKY);
                    out.eligible = !standing && (above == null || plantRule(above, cfg) > 0);
                    out.clearAbove = above != null && plantRule(above, cfg) == 2;
                    return;
                }
            }
            if (s.is(RipenTags.SEE_THROUGH) || s.getBlock() instanceof net.minecraft.world.level.block.SpeleothemBlock
                    || s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) {
                above = s;
                continue;
            }
            Block material = s.getBlock() instanceof RipenedBlock r ? r.material() : s.getBlock();
            if (isChiseled(s)) {
                // Ripen's own chiseled terrain (re-running on a live world): bits grown on top don't count,
                // a cut block counts as the ground it was cut from (its original top is in the recipe).
                int kind = src.recipeKind(x, y, z);
                if (kind == dev.chysalis.ripen.compat.Recipes.KIND_FILL) {
                    above = null;
                    continue;
                }
                if (kind == dev.chysalis.ripen.compat.Recipes.KIND_CUT) {
                    out.eff = y;
                    out.top16 = src.recipeTop(x, y, z);
                    if (out.top16 == Integer.MIN_VALUE) out.top16 = (y + 1) * 16;
                    out.y = y;
                    out.recipe = true;
                    return;
                }
            }
            if (s.is(RipenTags.STANDS_ON_GROUND) && !s.hasBlockEntity()) {
                // a log, mushroom block or pumpkin standing on the ground: the column counts at the ground's height
                // (neighbours meet the ground under it), and the ground under it stays full
                if (!standing) standingY = y;
                standing = true;
                above = s;
                continue;
            }
            out.eff = y;
            out.top16 = (y + 1) * 16;
            if (s.hasBlockEntity() || s.is(RipenTags.NEVER)) return;
            // ground floating on water or lava (ice sheets, a thin crust): left alone
            if (chiseledMode && !src.get(x, y - 1, z).getFluidState().isEmpty()) return;
            boolean known = RipenBlocks.forMaterial(material) != null;
            if (!known && !(chiseledMode && natural(s))) return;
            // shape catalogue storage: only materials with a catalogue block (no block entities during world generation)
            if (chiseledMode && dev.chysalis.ripen.gen.TerrainWriter.shapes(cfg)
                    && dev.chysalis.ripen.block.RipenBlocks.terrain(material) == null) return;
            if (!(s.getBlock() instanceof RipenedBlock) && !s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) return;
            out.y = y;
            out.material = material;
            out.rocky = s.is(RipenTags.ROCKY);
            if (standing) return; // stays full under the log / mushroom (not eligible)
            if (above == null) {
                out.eligible = true;
            } else {
                switch (plantRule(above, cfg)) {
                    case 1 -> out.eligible = true;
                    case 2 -> {
                        out.eligible = true;
                        out.clearAbove = true;
                    }
                    default -> { }
                }
            }
            return;
        }
        if (standing) { // a tall trunk: its ground is out of reach, the column counts as high as the trunk (a wall)
            out.eff = standingY;
            out.top16 = (standingY + 1) * 16;
            return;
        }
        if (out.fluid != dev.chysalis.ripen.block.TerrainFluid.NONE) { // a bed out of reach: the surface counts, as before
            out.eff = out.fluidTop;
            out.top16 = (out.fluidTop + 1) * 16;
            return;
        }
        out.eff = stop; // nothing to stand on within reach (deep ravine): low
        out.top16 = (stop + 1) * 16;
    }

    /**
     * Any plain full block counts as natural ground in the chiseled algorithm (modded rock and soil too):
     * structures are guarded separately, logs, leaves and block entities never count.
     */
    static boolean natural(BlockState s) {
        return !s.is(net.minecraft.tags.BlockTags.LOGS) && !s.is(net.minecraft.tags.BlockTags.LEAVES)
                && s.canOcclude() && s.getFluidState().isEmpty();
    }

    /** Material a slab or snow layer stands for (bottom slabs and snow layers only), or null. */
    static Block partialMaterial(BlockState s) {
        if (s.getBlock() instanceof net.minecraft.world.level.block.SnowLayerBlock) return net.minecraft.world.level.block.Blocks.SNOW_BLOCK;
        if (s.getBlock() instanceof net.minecraft.world.level.block.SlabBlock
                && s.getValue(net.minecraft.world.level.block.SlabBlock.TYPE) == net.minecraft.world.level.block.state.properties.SlabType.BOTTOM
                && s.getFluidState().isEmpty()) {
            return SLAB_BASE.computeIfAbsent(s.getBlock(), Scanner::slabBase);
        }
        return null;
    }

    private static final java.util.Map<Block, Block> SLAB_BASE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Block NO_BASE = net.minecraft.world.level.block.Blocks.AIR;

    /** red_sandstone_slab -> red_sandstone, brick_slab -> bricks, oak_slab -> oak_planks ... (AIR if none). */
    private static Block slabBase(Block slab) {
        var reg = net.minecraft.core.registries.BuiltInRegistries.BLOCK;
        var id = reg.getKey(slab);
        String path = id.getPath();
        if (!path.endsWith("_slab")) return NO_BASE;
        String base = path.substring(0, path.length() - 5);
        for (String cand : new String[]{base, base + "s", base + "_planks", base + "_block"}) {
            var b = reg.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath(id.getNamespace(), cand));
            if (b.isPresent() && b.get() != NO_BASE && b.get().defaultBlockState().canOcclude()) return b.get();
        }
        return NO_BASE;
    }

    private static final net.minecraft.resources.Identifier CHISELED_ID = net.minecraft.resources.Identifier.fromNamespaceAndPath("chysalis", "chiseled");

    static boolean isChiseled(BlockState s) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).equals(CHISELED_ID);
    }

    /** A source backed by a live level (gives access to block entities on the server thread). */
    public interface LevelBacked {
        net.minecraft.world.level.Level level();
    }

    /** 0 = keep the block full, 1 = ripen and keep the plant, 2 = ripen and remove the plant. */
    private static int plantRule(BlockState plant, RipenConfig cfg) {
        if (!plant.getFluidState().isEmpty() && !cfg.underwater) return 0;
        if ("keep_full".equals(cfg.plants)) return 0;
        // kelp, seagrass, corals: they keep standing on the shaped bed (its support counts as a full block)
        if (!plant.getFluidState().isEmpty() && plant.is(RipenTags.RESTS_UNDERWATER)) return 1;
        boolean clear = plant.is(RipenTags.CLEAR_ON_SLOPE);
        return switch (cfg.plants) {
            case "remove" -> clear ? 2 : 0;
            case "keep_full" -> 0;
            default -> {
                if (Mods.PROPAGATE && plant.is(RipenTags.RESTS_ON_SLOPE)) yield 1;
                yield clear ? 2 : 0;
            }
        };
    }
}
