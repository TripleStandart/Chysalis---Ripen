package dev.chysalis.ripen.api;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.List;

/** Events for add-ons that build on ripened ground (trees, structures ...). */
public final class RipenEvents {
    private RipenEvents() {}

    /**
     * A chunk was ripened. During world generation this runs on a world-gen worker thread, before the
     * chunk is lit, with {@code chunk} a ProtoChunk: write only into this chunk (use
     * {@code chunk.setBlockState}), never load other chunks. From {@code /ripen area} it runs on the
     * server thread with a live chunk.
     */
    public static final Event<ChunkRipened> CHUNK_RIPENED = EventFactory.createArrayBacked(ChunkRipened.class,
            listeners -> (level, chunk, ripened) -> {
                for (ChunkRipened l : listeners) l.onChunkRipened(level, chunk, ripened);
            });

    /**
     * Every newly generated chunk, once its blocks are final (all neighbours have their features) and
     * after Ripen's pass, right before vanilla lights it. Fires in every dimension, also where Ripen is
     * switched off. This is the hook for add-ons that place things on the finished, ripened surface:
     * trees that root into slopes, structures standing on chiseled ground with Unfurl pieces (doors,
     * beds ...) and Chysalis chiseled blocks.
     *
     * <p>Runs on a world-gen worker thread with {@code chunk} a ProtoChunk. Rules: write only into this
     * chunk ({@code chunk.setBlockState}, {@code chunk.setBlockEntity} for block entities such as Unfurl
     * pieces or chiseled blocks), read neighbours only through what you were given, never load chunks.
     * Light is computed right after, so placed blocks are lit correctly. Things larger than a chunk must be
     * planned so each chunk places its own part (decide from the world seed and position, like vanilla
     * structure pieces), or placed through vanilla structures in {@code #ripen:ripens_around}.
     */
    public static final Event<ChunkFinished> CHUNK_FINISHED = EventFactory.createArrayBacked(ChunkFinished.class,
            listeners -> (level, chunk) -> {
                for (ChunkFinished l : listeners) l.onChunkFinished(level, chunk);
            });

    @FunctionalInterface
    public interface ChunkFinished {
        void onChunkFinished(ServerLevel level, ChunkAccess chunk);
    }

    @FunctionalInterface
    public interface ChunkRipened {
        /** @param ripened positions that became (or changed) ripened blocks */
        void onChunkRipened(ServerLevel level, ChunkAccess chunk, List<BlockPos> ripened);
    }
}
