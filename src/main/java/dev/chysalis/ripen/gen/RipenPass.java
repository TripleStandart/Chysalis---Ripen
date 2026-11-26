package dev.chysalis.ripen.gen;

import dev.chysalis.ripen.Ripen;
import dev.chysalis.ripen.api.RipenApi;
import dev.chysalis.ripen.api.RipenEvents;
import dev.chysalis.ripen.block.RipenBlocks;
import dev.chysalis.ripen.block.RipenedBlock;
import dev.chysalis.ripen.config.RipenConfig;
import dev.chysalis.ripen.core.Planner;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The ripening pass. Runs once per chunk, inside world generation, on the world-gen worker threads.
 *
 * <h2>When</h2>
 * At the start of the chunk's LIGHT step. Vanilla only lets a chunk light once all 8 neighbours have
 * finished their features, and features only write one chunk far, so from here on nothing but Ripen
 * changes this chunk's blocks: vanilla terrain, every world-gen mod's terrain and features, trees and
 * structures are final. Ripen writes only into its own chunk (the neighbours are only read; a ripened
 * block reads as the same height as its material, so it doesn't matter whether a neighbour ripened
 * first) and does it before the chunk is lit, so no relighting is needed later.
 *
 * <h2>Structures</h2>
 * Structure starts can't be reached safely at LIGHT time, so their piece boxes are collected right
 * after the chunk's own features ({@link #recordGuards}) and parked on the chunk until it ripens.
 */
public final class RipenPass {
    private static volatile boolean warned;

    private RipenPass() {}

    // ---------------------------------------------------------------- world generation

    /** After the chunk's features: remember which columns structures need full. */
    public static void recordGuards(WorldGenLevel region, ChunkAccess chunk, StructureManager structures) {
        try {
            RipenConfig cfg = RipenConfig.get();
            if (!cfg.enabled || !cfg.protect_structures) return;
            List<BoundingBox> boxes = guardsFrom(region.registryAccess(), chunk, structures, cfg.structure_margin);
            if (!boxes.isEmpty()) chunk.setAttached(RipenAttachments.GUARDS, boxes);
        } catch (Throwable t) {
            warnOnce("could not read the structures of chunk " + chunk.getPos(), t);
        }
    }

    /** Start of the LIGHT step: ripen a freshly generated chunk. */
    public static void ripenGenerated(ServerLevel level, StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk) {
        if (!(chunk instanceof ProtoChunk) || chunk instanceof ImposterProtoChunk) return;
        long t0 = System.nanoTime();
        try {
            ripenGeneratedChunk(level, cache, chunk);
        } finally {
            Timing.record(System.nanoTime() - t0);
            try {
                RipenEvents.CHUNK_FINISHED.invoker().onChunkFinished(level, chunk);
            } catch (Throwable t) {
                warnOnce("a CHUNK_FINISHED listener failed for chunk " + chunk.getPos(), t);
            }
        }
    }

    private static void ripenGeneratedChunk(ServerLevel level, StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk) {
        try {
            if (!RipenConfig.get().ripens(level.dimension())) return;
            ChunkPos cp = chunk.getPos();
            int cx = cp.getMinBlockX() >> 4, cz = cp.getMinBlockZ() >> 4;
            ChunkAccess[] around = new ChunkAccess[9];
            for (int dz = -1; dz <= 1; dz++)
                for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dz == 0) {
                        around[4] = chunk;
                        continue;
                    }
                    try {
                        GenerationChunkHolder h = cache.get(cx + dx, cz + dz);
                        around[(dz + 1) * 3 + dx + 1] = h == null ? null : h.getLatestChunk();
                    } catch (RuntimeException e) {
                        // outside the cache: the border on that side counts as high (no ripening there)
                    }
                }
            List<BoundingBox> guards = new ArrayList<>(chunk.getAttachedOrElse(RipenAttachments.GUARDS, List.of()));
            guards.addAll(RipenApi.extraGuards(level, chunk));
            RipenConfig cfg = RipenConfig.get();
            if (chiseled(cfg)) {
                ChiselPass.Result r = ChiselPass.plan(ColumnSource.of(around, cp), cp, guards, cfg, level.getSeed(), level.dimension());
                ChiselPass.publish(level.dimension(), cp, r.tops()); // before writing anything (see ChiselPass)
                for (BlockPos above : r.clearAbove()) {
                    BlockState plant = chunk.getBlockState(above);
                    if (plant.getBlock() instanceof net.minecraft.world.level.block.DoublePlantBlock) // tall grass: both halves
                        chunk.setBlockState(above.above(), ChiselPass.cleared(chunk.getBlockState(above.above())), 0);
                    chunk.setBlockState(above, ChiselPass.cleared(plant), 0);
                }
                List<BlockPos> done = new ArrayList<>(r.writes().size());
                TerrainWriter.Sink sink = new TerrainWriter.Sink() {
                    public void set(BlockPos pos, BlockState state) {
                        chunk.setBlockState(pos, state, 0);
                    }

                    public void recipe(BlockPos pos, BlockState mat, int kind, int[] controls, int top) {
                        dev.chysalis.ripen.compat.Recipes.place(chunk, pos, mat, kind, controls, top);
                    }
                };
                for (ChiselPass.Write w : r.writes()) if (TerrainWriter.write(w, cfg, sink)) done.add(w.pos());
                if (!done.isEmpty()) RipenEvents.CHUNK_RIPENED.invoker().onChunkRipened(level, chunk, done);
                return;
            }
            List<Change> changes = plan(ColumnSource.of(around, cp), cp, guards, cfg);
            List<BlockPos> ripened = new ArrayList<>(changes.size());
            for (Change c : changes) {
                chunk.setBlockState(c.pos, c.state, 0);
                if (c.clearAbove) chunk.setBlockState(c.pos.above(), Blocks.AIR.defaultBlockState(), 0);
                if (c.state.getBlock() instanceof RipenedBlock) ripened.add(c.pos);
            }
            if (!ripened.isEmpty()) RipenEvents.CHUNK_RIPENED.invoker().onChunkRipened(level, chunk, ripened);
        } catch (Throwable t) {
            warnOnce("could not ripen chunk " + chunk.getPos() + " (left as generated)", t);
        } finally {
            try {
                chunk.removeAttached(RipenAttachments.GUARDS);
            } catch (Throwable ignored) {
            }
        }
    }

    // ---------------------------------------------------------------- live level (commands)

    /**
     * Ripens (or re-ripens) a loaded chunk of a live level. Same rules as world generation; already
     * ripened cells whose surroundings changed are re-shaped or turned back into their material.
     * Neighbouring chunks that are not loaded count as high.
     */
    public static int ripenLoaded(ServerLevel level, LevelChunk chunk) {
        return ripenLoaded(level, chunk, Integer.MAX_VALUE);
    }

    /** As {@link #ripenLoaded(ServerLevel, LevelChunk)}, looking for ground only at or below {@code maxY}. */
    public static int ripenLoaded(ServerLevel level, LevelChunk chunk, int maxY) {
        RipenConfig cfg = RipenConfig.get();
        List<BoundingBox> guards = new ArrayList<>();
        if (cfg.protect_structures)
            guards.addAll(guardsFrom(level.registryAccess(), chunk, level.structureManager(), cfg.structure_margin));
        guards.addAll(RipenApi.extraGuards(level, chunk));
        if (chiseled(cfg)) {
            ChiselPass.Result r = ChiselPass.plan(ColumnSource.of(level, maxY), chunk.getPos(), guards, cfg, level.getSeed(), null);
            for (BlockPos above : r.clearAbove()) {
                BlockState plant = level.getBlockState(above);
                if (plant.getBlock() instanceof net.minecraft.world.level.block.DoublePlantBlock)
                    level.setBlock(above.above(), ChiselPass.cleared(level.getBlockState(above.above())), Block.UPDATE_CLIENTS);
                level.setBlock(above, ChiselPass.cleared(plant), Block.UPDATE_CLIENTS);
            }
            List<BlockPos> done = new ArrayList<>();
            TerrainWriter.Sink sink = new TerrainWriter.Sink() {
                public void set(BlockPos pos, BlockState state) {
                    level.setBlock(pos, state, Block.UPDATE_CLIENTS);
                }

                public void recipe(BlockPos pos, BlockState mat, int kind, int[] controls, int top) {
                    dev.chysalis.ripen.compat.Recipes.place(level, pos, mat, kind, controls, top);
                }
            };
            for (ChiselPass.Write w : r.writes()) if (TerrainWriter.write(w, cfg, sink)) done.add(w.pos());
            if (!done.isEmpty()) RipenEvents.CHUNK_RIPENED.invoker().onChunkRipened(level, chunk, done);
            return done.size();
        }
        List<Change> changes = plan(ColumnSource.of(level, maxY), chunk.getPos(), guards, cfg);
        List<BlockPos> ripened = new ArrayList<>();
        for (Change c : changes) {
            level.setBlock(c.pos, c.state, Block.UPDATE_CLIENTS);
            if (c.clearAbove) level.setBlock(c.pos.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (c.state.getBlock() instanceof RipenedBlock) ripened.add(c.pos);
        }
        if (!ripened.isEmpty()) RipenEvents.CHUNK_RIPENED.invoker().onChunkRipened(level, chunk, ripened);
        return changes.size();
    }

    /** True if the chiseled algorithm runs (chosen and Chysalis 0.5+ present); else Carved and Smooth. */
    public static boolean chiseled(RipenConfig cfg) {
        if (!RipenConfig.CHISELED.equals(cfg.algorithm)) return false;
        // the shape catalogue needs no Chysalis (only working the blocks with tools does)
        if (dev.chysalis.ripen.compat.Recipes.AVAILABLE || TerrainWriter.shapes(cfg)) return true;
        if (!fallbackWarned) {
            fallbackWarned = true;
            Ripen.LOG.warn("Ripen: the \"chiseled\" algorithm needs Chysalis 0.5.0 or newer; using \"Carved and Smooth\" instead");
        }
        return false;
    }

    private static volatile boolean fallbackWarned;

    /** Turns every ripened block of a loaded chunk back into its material. */
    public static int restore(ServerLevel level, LevelChunk chunk) {
        int n = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        var sections = chunk.getSections();
        for (int si = 0; si < sections.length; si++) {
            var section = sections[si];
            if (section == null || section.hasOnlyAir()
                    || !section.maybeHas(s -> s.getBlock() instanceof RipenedBlock || s.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock
                    || Scanner.isChiseled(s))) continue;
            int y0 = chunk.getSectionYFromSectionIndex(si) << 4;
            for (int y = 0; y < 16; y++)
                for (int z = 0; z < 16; z++)
                    for (int x = 0; x < 16; x++) {
                        BlockState s = section.getBlockState(x, y, z);
                        if (s.getBlock() instanceof RipenedBlock r) {
                            level.setBlock(pos.set(x0 + x, y0 + y, z0 + z), r.materialState(), Block.UPDATE_CLIENTS);
                            n++;
                        } else if ((s.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock || Scanner.isChiseled(s))
                                && ChiselPass.restore(level, pos.set(x0 + x, y0 + y, z0 + z))) {
                            n++;
                        }
                    }
        }
        return n;
    }

    // ---------------------------------------------------------------- shared

    record Change(BlockPos pos, BlockState state, boolean clearAbove) {}

    /** Scans the window around the chunk, asks the planner, and lists the blocks to change. */
    static List<Change> plan(ColumnSource src, ChunkPos cp, List<BoundingBox> guards, RipenConfig cfg) {
        int run = cfg.slopeLength();
        int p = Planner.pad(run), w = Planner.width(run);
        int x0 = cp.getMinBlockX() - p, z0 = cp.getMinBlockZ() - p;
        int[] eff = new int[w * w];
        boolean[] eligible = new boolean[w * w];
        Scanner.Column col = new Scanner.Column();
        // the chunk's own columns, kept for writing
        int[] groundY = new int[256];
        boolean[] clear = new boolean[256];
        Block[] material = new Block[256];
        BlockState[] current = new BlockState[256];
        for (int wz = 0; wz < w; wz++)
            for (int wx = 0; wx < w; wx++) {
                int x = x0 + wx, z = z0 + wz;
                Scanner.scan(src, x, z, cfg, col);
                int i = wz * w + wx;
                eff[i] = col.eff;
                boolean ok = col.eligible && !guarded(guards, x, col.y, z);
                eligible[i] = ok;
                int lx = wx - p, lz = wz - p;
                if (lx >= 0 && lx < 16 && lz >= 0 && lz < 16) {
                    int j = lx + 16 * lz;
                    groundY[j] = col.y;
                    clear[j] = col.clearAbove;
                    material[j] = ok ? col.material : null;
                    if (ok) current[j] = src.get(x, col.y, z);
                }
            }
        int[] codes = Planner.plan(eff, eligible, run, cfg.round_cliff_edges);
        List<Change> out = new ArrayList<>();
        for (int j = 0; j < 256; j++) {
            if (material[j] == null) continue;
            BlockPos pos = new BlockPos(cp.getMinBlockX() + (j & 15), groundY[j], cp.getMinBlockZ() + (j >> 4));
            BlockState want = codes[j] == 0 ? material[j].defaultBlockState()
                    : RipenBlocks.stateFor(material[j], Planner.shape(codes[j]), Planner.facing(codes[j]));
            if (want == null) continue;
            BlockState now = current[j];
            boolean nowRipened = now.getBlock() instanceof RipenedBlock;
            if (codes[j] == 0 && !nowRipened) continue;          // plain ground that stays plain
            if (want == now) continue;                           // already right
            out.add(new Change(pos, want, codes[j] != 0 && clear[j]));
        }
        return out;
    }

    private static boolean guarded(List<BoundingBox> guards, int x, int y, int z) {
        for (BoundingBox b : guards) if (b.isInside(x, y, z) || b.isInside(x, y + 1, z)) return true;
        return false;
    }

    /**
     * Boxes of every structure piece near the chunk, grown by the margin. {@code #ripen:ripens_around}
     * structures get no margin (only the ground right under their pieces stays full),
     * {@code #ripen:ripens_under} structures no guard at all.
     */
    static List<BoundingBox> guardsFrom(RegistryAccess access, ChunkAccess chunk, StructureManager structures, int margin) {
        List<BoundingBox> out = new ArrayList<>();
        Map<Structure, LongSet> refs = chunk.getAllReferences();
        if (refs.isEmpty()) return out;
        Registry<Structure> registry = access.lookupOrThrow(Registries.STRUCTURE);
        ChunkPos cp = chunk.getPos();
        int minX = cp.getMinBlockX() - margin, minZ = cp.getMinBlockZ() - margin;
        int maxX = cp.getMaxBlockX() + margin, maxZ = cp.getMaxBlockZ() + margin;
        for (Map.Entry<Structure, LongSet> e : refs.entrySet()) {
            var holder = registry.wrapAsHolder(e.getKey());
            if (holder.is(RipenTags.RIPENS_UNDER)) continue;
            int m = holder.is(RipenTags.RIPENS_AROUND) ? 0 : margin;
            structures.fillStartsForStructure(e.getKey(), e.getValue(), start -> {
                for (StructurePiece piece : start.getPieces()) {
                    BoundingBox b = piece.getBoundingBox();
                    if (!b.intersects(minX, minZ, maxX, maxZ)) continue;
                    out.add(m == 0 ? b : b.inflatedBy(m));
                }
            });
        }
        return out;
    }

    private static void warnOnce(String what, Throwable t) {
        if (warned) {
            Ripen.LOG.debug("Ripen: {}", what, t);
            return;
        }
        warned = true;
        Ripen.LOG.error("Ripen: {} - further errors are logged at debug level", what, t);
    }
}
