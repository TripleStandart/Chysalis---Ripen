package dev.chysalis.ripen.gen;

import dev.chysalis.ripen.block.RipenBlocks;
import dev.chysalis.ripen.block.TerrainBlock;
import dev.chysalis.ripen.compat.Recipes;
import dev.chysalis.ripen.config.RipenConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Turns a planned {@link ChiselPass.Write} into blocks. Default storage "shapes": the shape catalogue
 * ({@link TerrainBlock}: corners in the block state, no block entity). Storage "precise", or a material
 * without a catalogue block: a Chysalis recipe block (exact Catmull-Rom surface, one block entity each).
 */
public final class TerrainWriter {
    private TerrainWriter() {}

    /** Where blocks go (world-generation chunk or live level). */
    public interface Sink {
        void set(BlockPos pos, BlockState state);

        void recipe(BlockPos pos, BlockState material, int kind, int[] controls, int top);
    }

    public static boolean shapes(RipenConfig cfg) {
        return !RipenConfig.STORAGE_PRECISE.equals(cfg.storage);
    }

    /** @return false if nothing was written (the block stays as generated) */
    public static boolean write(ChiselPass.Write w, RipenConfig cfg, Sink sink) {
        BlockState s = resolve(w, cfg);
        if (s == null) return false;
        if (s == RECIPE) sink.recipe(w.pos(), w.material(), w.kind(), w.controls(), w.top());
        else sink.set(w.pos(), s);
        return true;
    }

    /** True if {@link #write} would place something for w. */
    public static boolean places(ChiselPass.Write w, RipenConfig cfg) {
        return resolve(w, cfg) != null;
    }

    /** Marker: a Chysalis recipe block goes here. */
    private static final BlockState RECIPE = Blocks.STRUCTURE_VOID.defaultBlockState();

    /** The block for w, {@link #RECIPE}, or null (nothing to write). */
    private static BlockState resolve(ChiselPass.Write w, RipenConfig cfg) {
        if (w.air()) return w.fluid().block();
        if (w.controls() == null) return w.material();
        TerrainBlock t = RipenBlocks.terrain(w.material().getBlock());
        if (t != null && (shapes(cfg) || !Recipes.AVAILABLE)) {
            BlockState s = stateFor(t, w.controls());
            if (s == null) {
                if (w.kind() == Recipes.KIND_FILL) return null; // nothing grows here
                return w.fluid().block();
            }
            return TerrainBlock.withFluid(s, w.fluid());
        }
        // "shapes" storage never places block entities (they made world generation crawl); "precise" uses recipes
        // (Chysalis blocks can't hold water: under water the block stays as it is)
        if (shapes(cfg) || !Recipes.AVAILABLE || w.fluid() != dev.chysalis.ripen.block.TerrainFluid.NONE) return null;
        return RECIPE;
    }

    /**
     * Catalogue state for controls relative to the block's bottom: the block's own corners (controls 5, 6, 9, 10)
     * rounded to quarter blocks. All corners full: the material itself; all empty: null (air).
     */
    public static BlockState stateFor(TerrainBlock t, int[] c) {
        int nw = TerrainBlock.step(c[5]), ne = TerrainBlock.step(c[6]), sw = TerrainBlock.step(c[9]), se = TerrainBlock.step(c[10]);
        int full = TerrainBlock.STEPS;
        if (nw == full && ne == full && sw == full && se == full) return t.materialState();
        if (nw == 0 && ne == 0 && sw == 0 && se == 0) return null;
        return t.withCorners(nw, ne, sw, se);
    }
}
