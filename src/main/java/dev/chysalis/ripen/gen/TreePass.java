package dev.chysalis.ripen.gen;

import dev.chysalis.ripen.block.RipenBlocks;
import dev.chysalis.ripen.block.WoodBlock;
import dev.chysalis.ripen.config.RipenConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Trees (docs/PLAN_TREES.md), two independent parts:
 * <ul>
 * <li><b>Wood</b> ({@code trees = chiseled}): every log of a natural tree becomes {@link WoodBlock} in place, so the
 * tree keeps its layout (leaf decay distances, tree feller mods, cocoa). Trunks taper from the ground up, sideways
 * logs and the logs of a tree's upper part become slim branches, and twigs reach from the upper trunk and the
 * branches into the crown (replacing leaves). Proportions per tree type, a standard style for mod trees.</li>
 * <li><b>Crowns</b> ({@code tree_leaves = round}): lone corner leaves go, dents in the crown fill in (with a valid
 * decay distance), so crowns come out rounder.</li>
 * </ul>
 * Every decision is a pure function of the blocks around a position (and of positions), so neighbouring chunks
 * agree without talking to each other; wood and twigs count as the logs and leaves they came from.
 */
public final class TreePass {
    private TreePass() {}

    /** Proportions in bits; twigs: chance per side, length, whether they climb (zig-zag up) or stay level. */
    record Style(int baseW, int topW, int branchW, float twigChance, int twigLen, boolean twigUp, float twigFrom) {}

    static final Style STANDARD = new Style(10, 4, 4, 0.35f, 3, true, 0.45f);
    private static final Map<String, Style> STYLES = Map.ofEntries(
            Map.entry("oak_log", STANDARD),
            Map.entry("birch_log", new Style(6, 2, 2, 0.22f, 2, true, 0.5f)),
            Map.entry("spruce_log", new Style(8, 2, 2, 0.5f, 2, false, 0.15f)),
            Map.entry("jungle_log", new Style(10, 4, 4, 0.3f, 3, true, 0.6f)),
            Map.entry("acacia_log", new Style(8, 4, 4, 0.3f, 2, false, 0.5f)),
            Map.entry("dark_oak_log", new Style(12, 6, 4, 0.35f, 3, true, 0.5f)),
            Map.entry("pale_oak_log", new Style(12, 6, 4, 0.35f, 3, true, 0.5f)),
            Map.entry("cherry_log", new Style(8, 4, 4, 0.4f, 3, true, 0.4f)),
            Map.entry("mangrove_log", new Style(8, 4, 4, 0.3f, 2, true, 0.5f)),
            Map.entry("crimson_stem", new Style(8, 6, 4, 0f, 0, false, 1f)),
            Map.entry("warped_stem", new Style(8, 6, 4, 0f, 0, false, 1f)));
    private static final int MAX_TWIG = 3, SCAN = 48;

    static Style style(Block log) {
        var id = BuiltInRegistries.BLOCK.getKey(log);
        return id.getNamespace().equals("minecraft") ? STYLES.getOrDefault(id.getPath(), STANDARD) : STANDARD;
    }

    public static boolean wood(RipenConfig cfg) {
        return "chiseled".equals(cfg.trees) || "round_trunks".equals(cfg.trees);
    }

    public static boolean crowns(RipenConfig cfg) {
        return "round".equals(cfg.tree_leaves);
    }

    public static boolean enabled(RipenConfig cfg) {
        return wood(cfg) || crowns(cfg);
    }

    // ---- entry points ---------------------------------------------------------------------------------

    /** World generation: the chunk's trees (writes only into the chunk). */
    public static void plan(ColumnSource src, ChunkPos cp, List<BoundingBox> guards, RipenConfig cfg, List<ChiselPass.Write> writes) {
        int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ();
        Map<BlockPos, BlockState> out = new HashMap<>();
        run(src, x0, z0, x0 + 15, z0 + 15, Integer.MIN_VALUE, Integer.MAX_VALUE, guards, cfg, out);
        for (var e : out.entrySet()) writes.add(new ChiselPass.Write(e.getKey(), e.getValue(), 0, null, 0));
    }

    /** After a tree grew from a sapling (or bone meal): the same for the new tree, on the live level. */
    public static void shapeGrown(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        RipenConfig cfg = RipenConfig.get();
        if (!enabled(cfg)) return;
        Map<BlockPos, BlockState> out = new HashMap<>();
        run(ColumnSource.of(level), pos.getX() - 7, pos.getZ() - 7, pos.getX() + 7, pos.getZ() + 7,
                pos.getY() - 1, pos.getY() + 40, List.of(), cfg, out);
        for (var e : out.entrySet()) level.setBlock(e.getKey(), e.getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** Decides every block in [xa..xb] x [ya..yb] x [za..zb] (y unbounded: the columns' top 48 blocks). */
    private static void run(ColumnSource src, int xa, int za, int xb, int zb, int ya, int yb, List<BoundingBox> guards,
                            RipenConfig cfg, Map<BlockPos, BlockState> out) {
        boolean doWood = wood(cfg), doCrowns = crowns(cfg);
        // crowns first, twigs and wood after (they replace leaves)
        for (int z = za; z <= zb; z++)
            for (int x = xa; x <= xb; x++) {
                int top = src.top(x, z);
                if (top == ColumnSource.UNKNOWN) continue;
                int hi = Math.min(top - 1, yb), lo = Math.max(Math.max(src.minY() + 1, top - SCAN), ya);
                for (int y = hi; y >= lo; y--) {
                    BlockState s = src.get(x, y, z);
                    if (doCrowns && s.getBlock() instanceof LeavesBlock && !persistent(s)) {
                        if (!guarded(guards, x, y, z) && loneLeaf(src, x, y, z)) out.put(new BlockPos(x, y, z), ChiselPass.cleared(s));
                    } else if (doCrowns && s.isAir()) {
                        BlockState fill = dentFill(src, x, y, z);
                        if (fill != null && !guarded(guards, x, y, z)) out.put(new BlockPos(x, y, z), fill);
                    }
                }
            }
        if (!doWood) return;
        // logs in the area and up to a twig's length around it (twigs from outside reach in)
        for (int z = za - MAX_TWIG; z <= zb + MAX_TWIG; z++)
            for (int x = xa - MAX_TWIG; x <= xb + MAX_TWIG; x++) {
                int top = src.top(x, z);
                if (top == ColumnSource.UNKNOWN) continue;
                int hi = Math.min(top - 1, yb), lo = Math.max(Math.max(src.minY() + 1, top - SCAN), ya);
                for (int y = hi; y >= lo; y--) {
                    BlockState s = src.get(x, y, z);
                    Block log = logOf(s);
                    if (log == null || RipenBlocks.wood(log) == null || !countsAsLog(log) || guarded(guards, x, y, z)) continue;
                    if (!natural(src, x, y, z, s, log)) continue;
                    boolean inside = x >= xa && x <= xb && z >= za && z <= zb;
                    Style st = style(log);
                    List<List<BlockPos>> twigs = twigs(src, x, y, z, s, log, st);
                    // logs touching only at an edge or corner (acacia bends, fancy oak branches): bridge pieces
                    List<List<BlockPos>> bridges = bridges(src, x, y, z, log);
                    List<List<BlockPos>> links = new ArrayList<>(twigs);
                    links.addAll(bridges);
                    if (inside) out.put(new BlockPos(x, y, z), woodState(src, x, y, z, s, log, st, links));
                    BlockPos self = new BlockPos(x, y, z);
                    for (List<BlockPos> twig : twigs) place(out, twig, self, null, log, 2, xa, za, xb, zb);
                    for (List<BlockPos> b : bridges) {
                        BlockPos end = b.get(b.size() - 1);
                        b = b.subList(0, b.size() - 1); // the other log is the path's end
                        if (canonical(self, end)) place(out, b, self, end, log, st.branchW(), xa, za, xb, zb);
                    }
                }
            }
    }

    // ---- wood -----------------------------------------------------------------------------------------

    private static final Map<Block, Boolean> COUNTS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The wood of this log is a #logs block for the game (always for vanilla; mod logs need the tag mixin). */
    static boolean countsAsLog(Block log) {
        return COUNTS.computeIfAbsent(log, l -> {
            WoodBlock w = RipenBlocks.wood(l);
            boolean ok = w != null && w.defaultBlockState().is(BlockTags.LOGS);
            if (!ok) dev.chysalis.ripen.Ripen.LOG.info("Ripen: {} stays a plain log (its chiseled wood wouldn't count as a log)",
                    BuiltInRegistries.BLOCK.getKey(l));
            return ok;
        });
    }

    /** The log a block stands for: a log, or chiseled wood (not a twig: twigs stand for the leaves they replaced). */
    static Block logOf(BlockState s) {
        if (s.getBlock() instanceof WoodBlock w) return s.getValue(WoodBlock.ADDED) ? null : w.log();
        if (s.getBlock() instanceof dev.chysalis.ripen.block.TrunkBlock t) return t.log();
        return s.is(BlockTags.LOGS) ? s.getBlock() : null;
    }

    private static boolean twig(BlockState s) {
        return s.getBlock() instanceof WoodBlock && s.getValue(WoodBlock.ADDED);
    }

    /** Leaves (or a twig that replaced leaves). */
    private static boolean leafLike(BlockState s) {
        return s.getBlock() instanceof LeavesBlock || twig(s);
    }

    private static Direction.Axis axis(BlockState s) {
        if (s.getBlock() instanceof WoodBlock) {
            if (s.getValue(WoodBlock.UP) || s.getValue(WoodBlock.DOWN)) return Direction.Axis.Y;
            if (s.getValue(WoodBlock.EAST) || s.getValue(WoodBlock.WEST)) return Direction.Axis.X;
            if (s.getValue(WoodBlock.NORTH) || s.getValue(WoodBlock.SOUTH)) return Direction.Axis.Z;
            return Direction.Axis.Y;
        }
        return s.hasProperty(BlockStateProperties.AXIS) ? s.getValue(BlockStateProperties.AXIS) : Direction.Axis.Y;
    }

    private static boolean sameLog(BlockState s, Block log) {
        return logOf(s) == log;
    }

    /** Part of a living tree: leaves near the top of its trunk, or near the log itself (branches). Fallen logs aren't. */
    private static boolean natural(ColumnSource src, int x, int y, int z, BlockState s, Block log) {
        if (leavesNear(src, x, y, z, 2)) return true;
        if (axis(s) != Direction.Axis.Y) return false;
        int t = y;
        while (t - y < SCAN && sameLog(src.get(x, t + 1, z), log) && axis(src.get(x, t + 1, z)) == Direction.Axis.Y) t++;
        // the trunk's top: leaves around it or a branch going on from it
        return leavesNear(src, x, t, z, 2) || leavesNear(src, x, t + 1, z, 2);
    }

    private static boolean leavesNear(ColumnSource src, int x, int y, int z, int r) {
        for (int dy = -r; dy <= r; dy++)
            for (int dz = -r; dz <= r; dz++)
                for (int dx = -r; dx <= r; dx++)
                    if (src.get(x + dx, y + dy, z + dz).getBlock() instanceof LeavesBlock) return true;
        return false;
    }

    private static BlockState woodState(ColumnSource src, int x, int y, int z, BlockState s, Block log, Style st,
                                        List<List<BlockPos>> twigs) {
        WoodBlock w = RipenBlocks.wood(log);
        boolean[] con = new boolean[6];
        for (Direction d : Direction.values())
            con[d.ordinal()] = sameLog(src.get(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ()), log);
        for (List<BlockPos> twig : twigs) {
            BlockPos f = twig.get(0);
            for (Direction d : Direction.values())
                if (f.getX() == x + d.getStepX() && f.getY() == y + d.getStepY() && f.getZ() == z + d.getStepZ()) con[d.ordinal()] = true;
        }
        int width;
        Direction.Axis axis = axis(s);
        if (axis != Direction.Axis.Y) {
            width = st.branchW();
        } else if (twoByTwo(src, x, y, z, log)) {
            width = 16; // 2x2 trunks keep their full width (they read as one thick trunk)
        } else {
            int below = 0, above = 0;
            while (below < SCAN && sameLog(src.get(x, y - below - 1, z), log) && axis(src.get(x, y - below - 1, z)) == Direction.Axis.Y) below++;
            while (above < SCAN && sameLog(src.get(x, y + above + 1, z), log) && axis(src.get(x, y + above + 1, z)) == Direction.Axis.Y) above++;
            boolean grounded = solidGround(src.get(x, y - below - 1, z));
            float t = (below + above) == 0 ? 1f : below / (float) (below + above);
            float base = grounded ? st.baseW() : (st.baseW() + st.topW()) / 2f; // a stem going up from a branch
            width = Math.round((base + (st.topW() - base) * t) / 2f) * 2;
            width = Math.max(width, st.branchW());
        }
        // something hanging on its side (cocoa, vines, a bee nest): as wide as the block, so it still touches
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState n = src.get(x + d.getStepX(), y, z + d.getStepZ());
            if (!con[d.ordinal()] && !n.isAir() && !leafLike(n) && logOf(n) == null && n.getFluidState().isEmpty()) width = 16;
        }
        return w.with(width, con[Direction.NORTH.ordinal()], con[Direction.EAST.ordinal()], con[Direction.SOUTH.ordinal()],
                con[Direction.WEST.ordinal()], con[Direction.UP.ordinal()], con[Direction.DOWN.ordinal()]);
    }

    private static boolean solidGround(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && !(s.getBlock() instanceof LeavesBlock) && logOf(s) == null;
    }

    private static boolean twoByTwo(ColumnSource src, int x, int y, int z, Block log) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState n = src.get(x + d.getStepX(), y, z + d.getStepZ());
            if (sameLog(n, log) && axis(n) == Direction.Axis.Y) return true;
        }
        return false;
    }

    // ---- twigs ----------------------------------------------------------------------------------------

    /** Twigs starting at this log: per side a chance; a path of leaf cells, level or zig-zagging upwards. */
    private static List<List<BlockPos>> twigs(ColumnSource src, int x, int y, int z, BlockState s, Block log, Style st) {
        List<List<BlockPos>> out = new ArrayList<>();
        if (st.twigLen() <= 0) return out;
        Direction.Axis axis = axis(s);
        if (axis == Direction.Axis.Y) {
            // upper part of a trunk only
            int below = 0, above = 0;
            while (below < SCAN && sameLog(src.get(x, y - below - 1, z), log)) below++;
            while (above < SCAN && sameLog(src.get(x, y + above + 1, z), log)) above++;
            float t = (below + above) == 0 ? 1f : below / (float) (below + above);
            if (t < st.twigFrom()) return out;
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (d.getAxis() == axis) continue;
            if (hash(x, y, z, d.ordinal()) >= st.twigChance()) continue;
            List<BlockPos> path = new ArrayList<>();
            int px = x, py = y, pz = z;
            int len = 1 + (int) (hash(x, y, z, 10 + d.ordinal()) * st.twigLen());
            for (int k = 0; k < len; k++) {
                boolean up = st.twigUp() && k % 2 == 1;
                px += up ? 0 : d.getStepX();
                py += up ? 1 : 0;
                pz += up ? 0 : d.getStepZ();
                if (!leafLike(src.get(px, py, pz))) break;
                path.add(new BlockPos(px, py, pz));
            }
            if (!path.isEmpty()) out.add(path);
        }
        return out;
    }

    /** Writes the cells of a path (twig or bridge) that lie in the area; from = the log it starts at, to = its end log. */
    private static void place(Map<BlockPos, BlockState> out, List<BlockPos> path, BlockPos from, BlockPos to, Block log, int width,
                              int xa, int za, int xb, int zb) {
        for (int k = 0; k < path.size(); k++) {
            BlockPos p = path.get(k);
            if (p.getX() < xa || p.getX() > xb || p.getZ() < za || p.getZ() > zb) continue;
            BlockPos prev = k == 0 ? from : path.get(k - 1);
            BlockPos next = k + 1 < path.size() ? path.get(k + 1) : to;
            out.put(p, linkState(log, p, prev, next, width));
        }
    }

    /** One endpoint of a bridge is in charge of writing it (both compute the same path). */
    private static boolean canonical(BlockPos a, BlockPos b) {
        return a.getY() != b.getY() ? a.getY() < b.getY() : a.getX() != b.getX() ? a.getX() < b.getX() : a.getZ() < b.getZ();
    }

    /**
     * Bridges from this log to logs of the same kind it touches only at an edge or corner, where no log already joins
     * them: a path of cells (air or leaves) stepping along x, then z, then y from the lower endpoint to the higher;
     * each path is returned oriented from this log, ending with the other log's position.
     */
    private static List<List<BlockPos>> bridges(ColumnSource src, int x, int y, int z, Block log) {
        List<List<BlockPos>> out = new ArrayList<>();
        BlockPos self = new BlockPos(x, y, z);
        for (int dz = -1; dz <= 1; dz++)
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) < 2) continue;
                    if (!sameLog(src.get(x + dx, y + dy, z + dz), log)) continue;
                    BlockPos other = new BlockPos(x + dx, y + dy, z + dz);
                    if (joined(src, self, other, log)) continue;
                    BlockPos a = canonical(self, other) ? self : other, b = a == self ? other : self;
                    List<BlockPos> path = new ArrayList<>();
                    int px = a.getX(), py = a.getY(), pz = a.getZ();
                    boolean ok = true;
                    for (int axis = 0; axis < 3 && ok; axis++) {
                        int target = axis == 0 ? b.getX() : axis == 1 ? b.getZ() : b.getY();
                        int cur = axis == 0 ? px : axis == 1 ? pz : py;
                        if (cur == target) continue;
                        if (axis == 0) px = target;
                        else if (axis == 1) pz = target;
                        else py = target;
                        BlockPos c = new BlockPos(px, py, pz);
                        if (c.equals(b)) break;
                        BlockState cs = src.get(px, py, pz);
                        if (!(cs.isAir() || leafLike(cs) || twig(cs))) ok = false;
                        else path.add(c);
                    }
                    if (!ok || path.isEmpty()) continue;
                    if (a != self) java.util.Collections.reverse(path);
                    path.add(other);
                    out.add(path);
                }
        return out;
    }

    /** Two diagonal logs already joined through a log face-touching both. */
    private static boolean joined(ColumnSource src, BlockPos p, BlockPos q, Block log) {
        int dx = q.getX() - p.getX(), dy = q.getY() - p.getY(), dz = q.getZ() - p.getZ();
        int[][] steps = {{dx, 0, 0}, {0, dy, 0}, {0, 0, dz}};
        for (int[] st : steps) {
            if (st[0] == 0 && st[1] == 0 && st[2] == 0) continue;
            BlockPos r = p.offset(st[0], st[1], st[2]);
            if (!sameLog(src.get(r.getX(), r.getY(), r.getZ()), log)) continue;
            int rem = Math.abs(q.getX() - r.getX()) + Math.abs(q.getY() - r.getY()) + Math.abs(q.getZ() - r.getZ());
            if (rem == 1) return true; // r touches q by a face
            if (rem == 2 && joined(src, r, q, log)) return true;
        }
        return false;
    }

    private static BlockState linkState(Block log, BlockPos p, BlockPos prev, BlockPos next, int width) {
        boolean[] con = new boolean[6];
        for (BlockPos o : new BlockPos[]{prev, next}) {
            if (o == null) continue;
            for (Direction d : Direction.values())
                if (o.getX() == p.getX() + d.getStepX() && o.getY() == p.getY() + d.getStepY() && o.getZ() == p.getZ() + d.getStepZ())
                    con[d.ordinal()] = true;
        }
        return RipenBlocks.wood(log).with(width, con[Direction.NORTH.ordinal()], con[Direction.EAST.ordinal()], con[Direction.SOUTH.ordinal()],
                con[Direction.WEST.ordinal()], con[Direction.UP.ordinal()], con[Direction.DOWN.ordinal()]).setValue(WoodBlock.ADDED, true);
    }

    // ---- crowns ---------------------------------------------------------------------------------------

    private static boolean persistent(BlockState s) {
        return s.hasProperty(LeavesBlock.PERSISTENT) && s.getValue(LeavesBlock.PERSISTENT);
    }

    private static boolean crownBlock(BlockState s) {
        return s.getBlock() instanceof LeavesBlock || s.getBlock() instanceof WoodBlock || s.is(BlockTags.LOGS);
    }

    /** A leaf sticking out of the crown (few leaves around it, not touching wood). */
    private static boolean loneLeaf(ColumnSource src, int x, int y, int z) {
        int n26 = 0, faces = 0;
        for (int dz = -1; dz <= 1; dz++)
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    BlockState n = src.get(x + dx, y + dy, z + dz);
                    if (!crownBlock(n)) continue;
                    if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 1) {
                        if (logOf(n) != null) return false; // touches wood: keeps the crown attached
                        faces++;
                    }
                    n26++;
                }
        return n26 <= 6 && faces <= 2;
    }

    /** A dent in the crown: air mostly surrounded by leaves. The leaf that fills it (decay distance from its neighbours). */
    private static BlockState dentFill(ColumnSource src, int x, int y, int z) {
        int faces = 0, n26 = 0, best = 99;
        BlockState type = null;
        for (Direction d : Direction.values()) {
            BlockState n = src.get(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ());
            if (n.getBlock() instanceof LeavesBlock && !persistent(n)) faces++;
        }
        if (faces < 3) return null;
        for (int dz = -1; dz <= 1; dz++)
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    BlockState n = src.get(x + dx, y + dy, z + dz);
                    if (!crownBlock(n)) continue;
                    n26++;
                    if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) != 1) continue;
                    int dist = logOf(n) != null ? 0 : n.getBlock() instanceof LeavesBlock && n.hasProperty(LeavesBlock.DISTANCE)
                            ? n.getValue(LeavesBlock.DISTANCE) : 99;
                    if (n.getBlock() instanceof LeavesBlock && type == null) type = n;
                    if (dist < best) best = dist;
                }
        if (n26 < 14 || type == null || best + 1 > 6) return null;
        BlockState fill = type.getBlock().defaultBlockState();
        if (fill.hasProperty(LeavesBlock.DISTANCE)) fill = fill.setValue(LeavesBlock.DISTANCE, best + 1);
        if (fill.hasProperty(LeavesBlock.PERSISTENT)) fill = fill.setValue(LeavesBlock.PERSISTENT, false);
        return fill;
    }

    // ---- shared ---------------------------------------------------------------------------------------

    private static float hash(int x, int y, int z, int salt) {
        long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L ^ salt * 0xD6E8FEB86659FD93L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 40) / (float) (1L << 24);
    }

    private static boolean guarded(List<BoundingBox> guards, int x, int y, int z) {
        for (BoundingBox b : guards) if (b.isInside(x, y, z)) return true;
        return false;
    }
}
