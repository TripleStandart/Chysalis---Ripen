package dev.chysalis.ripen.gen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.state.BlockState;

/** Read access to blocks around a chunk: a 3x3 block of chunks (world generation) or a live level. */
public interface ColumnSource {
    /** Marker from {@link #top}: the column can't be read. */
    int UNKNOWN = Integer.MIN_VALUE;

    /** One above the highest non-air block of the column, or {@link #UNKNOWN}. */
    int top(int x, int z);

    BlockState get(int x, int y, int z);

    int minY();

    /** The section holding (x, sectionY * 16, z), or null if unknown (only used to skip solid or empty sections). */
    default net.minecraft.world.level.chunk.LevelChunkSection section(int x, int sectionY, int z) {
        return null;
    }

    /** Original column top (bits) stored in an unedited Ripen cut block, or Integer.MIN_VALUE. */
    default int recipeTop(int x, int y, int z) {
        return Integer.MIN_VALUE;
    }

    /** Kind of an unedited Ripen terrain recipe block at the position ({@code Recipes.KIND_*}), 0 otherwise. */
    default int recipeKind(int x, int y, int z) {
        return 0;
    }

    /** The chunk and its 8 neighbours during generation (index (dz + 1) * 3 + dx + 1; null = missing). */
    static ColumnSource of(ChunkAccess[] around, ChunkPos center) {
        return new ColumnSource() {
            private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            private final int cx = center.getMinBlockX() >> 4, cz = center.getMinBlockZ() >> 4;

            private ChunkAccess chunk(int x, int z) {
                int dx = (x >> 4) - cx, dz = (z >> 4) - cz;
                if (dx < -1 || dx > 1 || dz < -1 || dz > 1) return null;
                return around[(dz + 1) * 3 + dx + 1];
            }

            @Override
            public int top(int x, int z) {
                ChunkAccess c = chunk(x, z);
                return c == null ? UNKNOWN : c.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1;
            }

            @Override
            public BlockState get(int x, int y, int z) {
                ChunkAccess c = chunk(x, z);
                return c == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : c.getBlockState(pos.set(x, y, z));
            }

            @Override
            public int minY() {
                return around[4].getMinY();
            }

            @Override
            public net.minecraft.world.level.chunk.LevelChunkSection section(int x, int sectionY, int z) {
                ChunkAccess c = chunk(x, z);
                if (c == null) return null;
                int i = c.getSectionIndexFromSectionY(sectionY);
                return i < 0 || i >= c.getSections().length ? null : c.getSection(i);
            }

            @Override
            public int recipeKind(int x, int y, int z) {
                ChunkAccess c = chunk(x, z);
                return c == null ? 0 : dev.chysalis.ripen.compat.Recipes.kind(c, pos.set(x, y, z));
            }

            @Override
            public int recipeTop(int x, int y, int z) {
                ChunkAccess c = chunk(x, z);
                return c == null ? Integer.MIN_VALUE : dev.chysalis.ripen.compat.Recipes.originalTop(c, pos.set(x, y, z));
            }
        };
    }

    /** A live level (commands); only chunks that are loaded count. */
    static ColumnSource of(Level level) {
        return of(level, Integer.MAX_VALUE);
    }

    /** A live level, searching columns only from {@code maxY} down (ignores roofs, e.g. test enclosures). */
    static ColumnSource of(Level level, int maxY) {
        abstract class LevelSource implements ColumnSource, Scanner.LevelBacked {}
        return new LevelSource() {
            @Override
            public Level level() {
                return level;
            }

            private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

            @Override
            public int top(int x, int z) {
                LevelChunk c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (c == null) return UNKNOWN;
                int top = c.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1;
                return maxY == Integer.MAX_VALUE ? top : Math.min(top, maxY + 1);
            }

            @Override
            public BlockState get(int x, int y, int z) {
                return level.getBlockState(pos.set(x, y, z));
            }

            @Override
            public int minY() {
                return level.getMinY();
            }

            @Override
            public int recipeKind(int x, int y, int z) {
                return dev.chysalis.ripen.compat.Recipes.kind(level, pos.set(x, y, z));
            }

            @Override
            public int recipeTop(int x, int y, int z) {
                return dev.chysalis.ripen.compat.Recipes.originalTop(level, pos.set(x, y, z));
            }
        };
    }
}
