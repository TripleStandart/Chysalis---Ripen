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

        void reset() {
            eff = Planner.UNKNOWN;
            y = 0;
            eligible = false;
            clearAbove = false;
            material = null;
            rocky = false;
            recipe = false;
        }
    }

    public static void scan(ColumnSource src, int x, int z, RipenConfig cfg, Column out) {
        out.reset();
        int top = src.top(x, z);
        if (top == ColumnSource.UNKNOWN) return;
        int stop = Math.max(src.minY(), top - 1 - cfg.scan_depth);
        BlockState above = null; // the block right above the current one, if it was looked through
        for (int y = top - 1; y >= stop; y--) {
            BlockState s = src.get(x, y, z);
            if (s.isAir()) {
                above = null;
                continue;
            }
            if (!s.getFluidState().isEmpty()) {
                out.eff = y; // water / lava surface (or a waterlogged block): never drop towards it
                return;
            }
            if (s.is(RipenTags.SEE_THROUGH) || s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) {
                above = s;
                continue;
            }
            Block material = s.getBlock() instanceof RipenedBlock r ? r.material() : s.getBlock();
            if (isChiseled(s)) {
                // Ripen's own chiseled terrain (re-running on a live world): bits grown on top don't count,
                // a cut top block counts as its material at full height.
                int kind = src.recipeKind(x, y, z);
                if (kind == dev.chysalis.ripen.compat.Recipes.KIND_FILL) {
                    above = null;
                    continue;
                }
                if (kind == dev.chysalis.ripen.compat.Recipes.KIND_CUT) {
                    var mats = src instanceof LevelBacked lb ? dev.chysalis.ripen.compat.Recipes.materials(lb.level(), new BlockPos(x, y, z)) : null;
                    if (mats != null && !mats.isEmpty()) {
                        out.eff = y;
                        out.y = y;
                        out.material = mats.get(0).getBlock();
                        out.rocky = mats.get(0).is(RipenTags.ROCKY);
                        out.eligible = above == null;
                        out.recipe = true;
                        return;
                    }
                }
            }
            out.eff = y;
            if (RipenBlocks.forMaterial(material) == null || s.hasBlockEntity() || s.is(RipenTags.NEVER)) return;
            if (!(s.getBlock() instanceof RipenedBlock) && !s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) return;
            out.y = y;
            out.material = material;
            out.rocky = s.is(RipenTags.ROCKY);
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
        out.eff = stop; // nothing to stand on within reach (deep ravine): low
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
        if (!plant.getFluidState().isEmpty()) return 0;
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
