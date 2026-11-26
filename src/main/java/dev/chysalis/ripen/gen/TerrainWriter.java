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
        if (w.air()) {
            sink.set(w.pos(), Blocks.AIR.defaultBlockState());
            return true;
        }
        if (w.controls() == null) {
            sink.set(w.pos(), w.material());
            return true;
        }
        TerrainBlock t = RipenBlocks.terrain(w.material().getBlock());
        if (t != null && (shapes(cfg) || !Recipes.AVAILABLE)) {
            BlockState s = stateFor(t, w.controls());
            if (s == null) s = Blocks.AIR.defaultBlockState();
            if (s.isAir() && w.kind() == Recipes.KIND_FILL) return false; // nothing grows here
            sink.set(w.pos(), s);
            return true;
        }
        // "shapes" storage never places block entities (they made world generation crawl); "precise" uses recipes
        if (shapes(cfg) || !Recipes.AVAILABLE) return false;
        sink.recipe(w.pos(), w.material(), w.kind(), w.controls(), w.top());
        return true;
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
