package dev.chysalis.ripen.gen;

import dev.chysalis.ripen.block.RipenBlocks;
import dev.chysalis.ripen.block.TrunkBlock;
import dev.chysalis.ripen.config.RipenConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;

/**
 * Trees, stage 1 (docs/PLAN_TREES.md): single vertical trunks of natural trees become round {@link TrunkBlock}s that
 * taper from the ground to the crown. 2x2 trunks, branches (sideways logs), structures and log piles stay as they are;
 * where something hangs on the trunk (a branch, cocoa, vines) the trunk stays as wide as the block.
 */
public final class TreePass {
    private TreePass() {}

    public static boolean enabled(RipenConfig cfg) {
        return "round_trunks".equals(cfg.trees);
    }

    /** Trunks starting in the chunk's columns (world generation: writes only into the chunk). */
    public static void plan(ColumnSource src, ChunkPos cp, List<BoundingBox> guards, List<ChiselPass.Write> writes) {
        for (int j = 0; j < 256; j++) column(src, cp.getMinBlockX() + (j & 15), cp.getMinBlockZ() + (j >> 4), guards, writes);
    }

    /** After a tree grew from a sapling: shapes the trunks around pos on the live level. */
    public static void shapeGrown(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        RipenConfig cfg = RipenConfig.get();
        if (!enabled(cfg)) return;
        ColumnSource src = ColumnSource.of(level);
        List<ChiselPass.Write> writes = new ArrayList<>();
        for (int dz = -2; dz <= 2; dz++)
            for (int dx = -2; dx <= 2; dx++) column(src, pos.getX() + dx, pos.getZ() + dz, List.of(), writes);
        for (ChiselPass.Write w : writes)
            level.setBlock(w.pos(), w.material(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static void column(ColumnSource src, int x, int z, List<BoundingBox> guards, List<ChiselPass.Write> writes) {
        int top = src.top(x, z);
        if (top == ColumnSource.UNKNOWN) return;
        int stop = Math.max(src.minY() + 1, top - 64);
        for (int y = top - 1; y >= stop; y--) {
            BlockState s = src.get(x, y, z);
            if (!vertical(s)) continue;
            Block log = s.getBlock();
            if (src.get(x, y - 1, z).getBlock() == log) continue; // not the bottom of the stack yet
            int n = 1;
            while (n < 48 && same(src.get(x, y + n, z), log)) n++;
            trunk(src, x, y, z, n, log, guards, writes);
        }
    }

    private static boolean vertical(BlockState s) {
        if (!s.is(BlockTags.LOGS) || RipenBlocks.trunk(s.getBlock()) == null) return false;
        return !s.hasProperty(BlockStateProperties.AXIS) || s.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y;
    }

    private static boolean same(BlockState s, Block log) {
        return s.getBlock() == log && vertical(s);
    }

    private static void trunk(ColumnSource src, int x, int y0, int z, int n, Block log, List<BoundingBox> guards,
                              List<ChiselPass.Write> writes) {
        if (n < 3) return;
        // standing on real ground
        BlockState under = src.get(x, y0 - 1, z);
        if (under.isAir() || under.is(BlockTags.LOGS) || under.is(BlockTags.LEAVES)) return;
        // a single trunk: no log of the same kind beside it (2x2 jungle / dark oak / spruce trunks stay)
        for (int k = 0; k < Math.min(n, 3); k++)
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos p = new BlockPos(x, y0 + k, z).relative(d);
                if (same(src.get(p.getX(), p.getY(), p.getZ()), log)) return;
            }
        // a natural tree: leaves at its top
        boolean leaves = false;
        int yt = y0 + n - 1;
        for (int dy = -1; dy <= 1 && !leaves; dy++)
            for (int dz = -1; dz <= 1 && !leaves; dz++)
                for (int dx = -1; dx <= 1 && !leaves; dx++)
                    if (src.get(x + dx, yt + dy, z + dz).is(BlockTags.LEAVES)) leaves = true;
        if (!leaves) return;
        for (BoundingBox b : guards) if (b.isInside(x, y0, z) || b.isInside(x, yt, z)) return;
        TrunkBlock t = RipenBlocks.trunk(log);
        boolean thin = log == Blocks.BIRCH_LOG || log == Blocks.CHERRY_LOG;
        int rb = thin ? 6 : 7, rt = thin ? 4 : 5;
        for (int k = 0; k < n; k++) {
            int y = y0 + k;
            int r = Math.round(rb + (rt - rb) * k / (float) Math.max(1, n - 1));
            // something attached beside it (a branch, cocoa, vines, a bee nest): full width, so it still touches
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockState nb = src.get(x + d.getStepX(), y, z + d.getStepZ());
                if (!nb.isAir() && !nb.is(BlockTags.LEAVES) && nb.getFluidState().isEmpty()) r = TrunkBlock.MAX_RADIUS;
            }
            writes.add(new ChiselPass.Write(new BlockPos(x, y, z), t.withRadius(r), 0, null, 0));
        }
    }
}
