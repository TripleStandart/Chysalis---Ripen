package dev.chysalis.ripen.test;

import dev.chysalis.ripen.api.RipenApi;
import dev.chysalis.ripen.block.RipenBlocks;
import dev.chysalis.ripen.block.RipenedBlock;
import dev.chysalis.ripen.block.TerrainBlock;
import dev.chysalis.ripen.gen.RipenPass;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.HashSet;
import java.util.Set;

/**
 * Ripening on a headless server: a 4x4 grass plateau one block above a grass floor must get slopes on
 * its edges, outer corners on its corners, a full middle, and nothing below it may change.
 */
public class RipenGameTest {

    private static void check(GameTestHelper h, boolean ok, String msg) {
        if (!ok) throw h.assertionException(Component.literal(msg));
    }

    private static void ripenAround(GameTestHelper h, BlockPos rel) {
        ServerLevel level = h.getLevel();
        BlockPos abs = h.absolutePos(rel);
        Set<Long> done = new HashSet<>();
        for (int dz = -8; dz <= 8; dz += 8)
            for (int dx = -8; dx <= 8; dx += 8) {
                int cx = (abs.getX() + dx) >> 4, cz = (abs.getZ() + dz) >> 4;
                if (!done.add(((long) cx << 32) ^ (cz & 0xffffffffL))) continue;
                LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
                // search ground only below the test's own space (test areas may have a roof)
                if (c != null) RipenPass.ripenLoaded(level, c, h.absolutePos(new BlockPos(0, 4, 0)).getY());
            }
    }

    /** Runs a test body with one algorithm (the world's config), restoring the setting afterwards. */
    private static void with(String algorithm, Runnable body) {
        dev.chysalis.ripen.config.RipenConfig cfg = dev.chysalis.ripen.config.RipenConfig.get();
        String old = cfg.algorithm;
        cfg.algorithm = algorithm;
        try {
            body.run();
        } finally {
            cfg.algorithm = old;
        }
    }

    private static final String CARVED = dev.chysalis.ripen.config.RipenConfig.CARVED_SMOOTH;
    private static final String CHISELED = dev.chysalis.ripen.config.RipenConfig.CHISELED;

    private static void build(GameTestHelper h) {
        for (int x = 0; x < 8; x++)
            for (int z = 0; z < 8; z++) {
                h.setBlock(new BlockPos(x, 1, z), Blocks.GRASS_BLOCK.defaultBlockState());
                for (int y = 2; y < 6; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
            }
        for (int x = 2; x <= 5; x++)
            for (int z = 2; z <= 5; z++) h.setBlock(new BlockPos(x, 2, z), Blocks.GRASS_BLOCK.defaultBlockState());
    }

    // ---- Carved and Smooth (block-state slopes) ----------------------------------------------------

    @GameTest
    public void plateauRipens(GameTestHelper h) {
        check(h, RipenBlocks.forMaterial(Blocks.GRASS_BLOCK) != null, "grass must have a ripened block");
        build(h);
        with(CARVED, () -> ripenAround(h, new BlockPos(4, 2, 4)));

        BlockState north = h.getBlockState(new BlockPos(3, 2, 2));
        BlockState corner = h.getBlockState(new BlockPos(2, 2, 2));
        BlockState middle = h.getBlockState(new BlockPos(3, 2, 3));
        check(h, north.getBlock() instanceof RipenedBlock, "north edge should ripen, is " + north);
        check(h, "slope".equals(RipenApi.shape(north)), "north edge should be a slope, is " + RipenApi.shape(north));
        // the plateau's -Z edge runs downhill to the north (tests are not rotated)
        check(h, north.getValue(RipenedBlock.FACING) == Direction.NORTH, "slope should face north, is " + north);
        check(h, "corner_out".equals(RipenApi.shape(corner)), "corner should be an outer corner, is " + RipenApi.shape(corner));
        check(h, middle.is(Blocks.GRASS_BLOCK), "middle should stay full, is " + middle);
        check(h, h.getBlockState(new BlockPos(3, 1, 3)).is(Blocks.GRASS_BLOCK), "ground below must not change");
        check(h, RipenApi.material(north).is(Blocks.GRASS_BLOCK), "material should be grass");
        double top = RipenApi.surfaceY(h.getLevel(), h.absolutePos(new BlockPos(3, 2, 2)), 0.5, 0.5) - h.absolutePos(new BlockPos(3, 2, 2)).getY();
        check(h, Math.abs(top - 0.5) < 1e-3, "slope should be half high in the middle, is " + top);
        h.succeed();
    }

    @GameTest
    public void ripeningTwiceChangesNothing(GameTestHelper h) {
        build(h);
        with(CARVED, () -> ripenAround(h, new BlockPos(4, 2, 4)));
        BlockState a = h.getBlockState(new BlockPos(3, 2, 2));
        with(CARVED, () -> ripenAround(h, new BlockPos(4, 2, 4)));
        check(h, h.getBlockState(new BlockPos(3, 2, 2)) == a, "second pass must not change the result");
        h.succeed();
    }

    @GameTest
    public void restoreGivesFullBlocksBack(GameTestHelper h) {
        build(h);
        with(CARVED, () -> ripenAround(h, new BlockPos(4, 2, 4)));
        check(h, RipenApi.restore(h.getLevel(), h.absolutePos(new BlockPos(3, 2, 2))), "restore should work");
        check(h, h.getBlockState(new BlockPos(3, 2, 2)).is(Blocks.GRASS_BLOCK), "restored block should be grass");
        h.succeed();
    }

    // ---- Chiseled, shape catalogue (default; needs no Chysalis) ---------------------------------------

    @GameTest
    public void plateauBecomesCatalogueTerrain(GameTestHelper h) {
        check(h, RipenBlocks.terrain(Blocks.GRASS_BLOCK) != null, "grass must have a catalogue block");
        build(h);
        with(CHISELED, () -> ripenAround(h, new BlockPos(4, 2, 4)));
        BlockState north = h.getBlockState(new BlockPos(3, 2, 2));
        check(h, north.getBlock() instanceof TerrainBlock, "north edge should be catalogue terrain, is " + north);
        check(h, ((TerrainBlock) north.getBlock()).material() == Blocks.GRASS_BLOCK, "material should be grass");
        int[] c = TerrainBlock.corners(north);
        check(h, c[0] < c[2] && c[1] < c[3], "north edge should slope down to the north, corners " + java.util.Arrays.toString(c));
        check(h, !h.getLevel().getBlockState(h.absolutePos(new BlockPos(3, 2, 2))).hasBlockEntity(), "no block entity");
        // a small plateau gets rounded as a whole: the middle may be shaped too, but stays higher than the edge
        double mid = RipenApi.surfaceY(h.getLevel(), h.absolutePos(new BlockPos(3, 2, 3)), 0.5, 0.5);
        double edge = RipenApi.surfaceY(h.getLevel(), h.absolutePos(new BlockPos(3, 2, 2)), 0.5, 0.5);
        check(h, !h.getBlockState(new BlockPos(3, 2, 3)).isAir() && mid > edge, "middle should stay higher than the edge");
        check(h, h.getBlockState(new BlockPos(3, 1, 3)).is(Blocks.GRASS_BLOCK), "ground below the plateau must not change");
        double top = RipenApi.surfaceY(h.getLevel(), h.absolutePos(new BlockPos(3, 2, 2)), 0.5, 0.5) - h.absolutePos(new BlockPos(3, 2, 2)).getY();
        check(h, top > 0.2 && top < 1.0, "surface in the middle of the edge should be part way up, is " + top);
        h.succeed();
    }

    @GameTest
    public void catalogueTwiceChangesNothingAndRestores(GameTestHelper h) {
        build(h);
        with(CHISELED, () -> ripenAround(h, new BlockPos(4, 2, 4)));
        BlockState a = h.getBlockState(new BlockPos(3, 2, 2));
        with(CHISELED, () -> ripenAround(h, new BlockPos(4, 2, 4)));
        check(h, h.getBlockState(new BlockPos(3, 2, 2)) == a, "second pass must not change the result");
        check(h, RipenApi.restore(h.getLevel(), h.absolutePos(new BlockPos(3, 2, 2))), "restore should work");
        check(h, h.getBlockState(new BlockPos(3, 2, 2)).is(Blocks.GRASS_BLOCK), "restored block should be grass");
        h.succeed();
    }

    @GameTest
    public void smallPlantsAreClearedWhereGroundIsReshaped(GameTestHelper h) {
        build(h);
        h.setBlock(new BlockPos(3, 3, 2), Blocks.POPPY.defaultBlockState());
        h.setBlock(new BlockPos(4, 3, 2), Blocks.OAK_SAPLING.defaultBlockState());
        with(CHISELED, () -> ripenAround(h, new BlockPos(4, 2, 4)));
        check(h, h.getBlockState(new BlockPos(3, 3, 2)).isAir(), "small flower is cleared (no Propagate)");
        check(h, !h.getBlockState(new BlockPos(3, 2, 2)).is(Blocks.GRASS_BLOCK), "block under it is reshaped");
        check(h, h.getBlockState(new BlockPos(4, 3, 2)).is(Blocks.OAK_SAPLING), "sapling stays");
        check(h, h.getBlockState(new BlockPos(4, 2, 2)).is(Blocks.GRASS_BLOCK), "block under a sapling stays full");
        h.succeed();
    }

    // ---- water, plants, caves (0.5.0) ---------------------------------------------------------------

    /** A sand basin with a 2x2 sand mound under two blocks of water, closed in by glass. */
    private static void basin(GameTestHelper h) {
        for (int x = 0; x < 8; x++)
            for (int z = 0; z < 8; z++) {
                h.setBlock(new BlockPos(x, 1, z), Blocks.SAND.defaultBlockState());
                boolean wall = x == 0 || x == 7 || z == 0 || z == 7;
                for (int y = 2; y < 6; y++)
                    h.setBlock(new BlockPos(x, y, z), wall && y < 4 ? Blocks.GLASS.defaultBlockState()
                            : y < 4 ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState());
            }
        for (int x = 3; x <= 4; x++)
            for (int z = 3; z <= 4; z++) h.setBlock(new BlockPos(x, 2, z), Blocks.SAND.defaultBlockState());
    }

    @GameTest
    public void groundUnderWaterIsShapedAndHoldsWater(GameTestHelper h) {
        basin(h);
        with(CHISELED, () -> ripenAround(h, new BlockPos(4, 2, 4)));
        BlockState mound = h.getBlockState(new BlockPos(3, 2, 3));
        check(h, mound.getBlock() instanceof TerrainBlock, "the mound under water should be shaped, is " + mound);
        check(h, TerrainBlock.fluid(mound) == dev.chysalis.ripen.block.TerrainFluid.WATER, "shaped block under water holds water, is " + mound);
        for (int x = 1; x <= 6; x++)
            for (int z = 1; z <= 6; z++)
                for (int y = 2; y <= 3; y++)
                    check(h, !h.getBlockState(new BlockPos(x, y, z)).isAir(), "no dry pocket under the water at " + x + "," + y + "," + z);
        h.succeed();
    }

    @GameTest
    public void seagrassMovesOntoGrownGround(GameTestHelper h) {
        basin(h);
        h.setBlock(new BlockPos(2, 2, 3), Blocks.SEAGRASS.defaultBlockState());
        with(CHISELED, () -> ripenAround(h, new BlockPos(4, 2, 4)));
        BlockState low = h.getBlockState(new BlockPos(2, 2, 3));
        if (low.getBlock() instanceof TerrainBlock) {
            check(h, h.getBlockState(new BlockPos(2, 3, 3)).is(Blocks.SEAGRASS), "seagrass should sit on the grown block");
        } else {
            check(h, low.is(Blocks.SEAGRASS), "seagrass stays where nothing grew, is " + low);
        }
        h.succeed();
    }

    @GameTest
    public void nothingFloatsOverAKeptPlant(GameTestHelper h) {
        build(h);
        h.setBlock(new BlockPos(1, 2, 3), Blocks.OAK_SAPLING.defaultBlockState()); // stays (keeps its column full)
        with(CHISELED, () -> ripenAround(h, new BlockPos(4, 2, 4)));
        check(h, h.getBlockState(new BlockPos(1, 2, 3)).is(Blocks.OAK_SAPLING), "sapling stays");
        check(h, h.getBlockState(new BlockPos(1, 3, 3)).isAir(), "no block grows above the sapling");
        h.succeed();
    }

    @GameTest
    public void caveFloorStepIsRounded(GameTestHelper h) {
        // solid stone up to y 11 with a room at y 2..4, its floor stepping down from x 3 to x 4
        for (int x = 0; x < 8; x++)
            for (int z = 0; z < 8; z++)
                for (int y = 1; y <= 11; y++) {
                    boolean room = x >= 1 && x <= 6 && z >= 1 && z <= 6 && y >= 2 && y <= 4 && !(x <= 3 && y == 2);
                    h.setBlock(new BlockPos(x, y, z), room ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState());
                }
        with(CHISELED, () -> {
            ServerLevel level = h.getLevel();
            BlockPos abs = h.absolutePos(new BlockPos(4, 2, 4));
            LevelChunk c = level.getChunkSource().getChunkNow(abs.getX() >> 4, abs.getZ() >> 4);
            RipenPass.ripenLoaded(level, c, h.absolutePos(new BlockPos(0, 11, 0)).getY());
        });
        BlockState step = h.getBlockState(new BlockPos(3, 2, 3));
        // the raised floor's edge (x 3) is rounded down towards the lower floor (x 4), unless it is in another chunk
        boolean sameChunk = (h.absolutePos(new BlockPos(3, 2, 3)).getX() >> 4) == (h.absolutePos(new BlockPos(4, 2, 4)).getX() >> 4)
                && (h.absolutePos(new BlockPos(3, 2, 3)).getZ() >> 4) == (h.absolutePos(new BlockPos(4, 2, 4)).getZ() >> 4);
        if (sameChunk) check(h, step.getBlock() instanceof TerrainBlock, "the floor step should be rounded, is " + step);
        check(h, h.getBlockState(new BlockPos(3, 1, 3)).is(Blocks.STONE), "rock below the floor stays");
        h.succeed();
    }
}
