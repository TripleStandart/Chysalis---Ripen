package dev.chysalis.ripen.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.chysalis.ripen.Ripen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Ripen settings. Two copies exist:
 * <ul>
 *   <li>{@code config/ripen.json}: defaults for new worlds, plus the gameplay setting
 *       {@code natural_blocks_drop_full} and {@code extra_materials} (both global, not per world).</li>
 *   <li>{@code <world>/ripen.json}: the world-generation settings of one world, written when the world
 *       first starts with Ripen (from the "Ripen" tab of the Create World screen, or the defaults).
 *       {@link #get()} returns this while a world is running.</li>
 * </ul>
 * Only {@code extra_materials} must match between server and clients (it registers blocks).
 */
public final class RipenConfig {
    public static final String CHISELED = "chiseled", CARVED_SMOOTH = "carved_smooth", OFF = "off";
    public static final String STORAGE_SHAPES = "shapes", STORAGE_PRECISE = "precise";
    public static final java.util.List<String> RENDER_STYLES = java.util.List.of("fast", "smooth", "smooth_fine", "terraced", "chunky", "bits");

    /** Master switch for new chunks. Already ripened ground stays as it is. */
    public boolean enabled = true;
    /**
     * World-generation algorithm: "chiseled" (default: real chiseled blocks at bit resolution, needs
     * Chysalis 0.5+), "carved_smooth" ("Carved and Smooth": the first algorithm, block-state slopes and
     * corners) or "off".
     */
    public String algorithm = CHISELED;
    /** Chiseled: share of gentle steps that stay blocky (0..1), for variety. */
    public float blocky_patches = 0.03f;
    /** Chiseled: extra chance (0..1) that steps on rock stay sharp (rocky, terraced look). */
    public float rock_sharpness = 0.15f;
    /** Chiseled: height difference (blocks) from which ground stays a sharp wall (mountain walls, cliffs). */
    public int cliff_height = 4;
    /** Chiseled: how many blocks the surface may be cut down or grown up to smooth the ground. */
    public int max_depth = 2;
    /**
     * Chiseled: how generated blocks are stored. "shapes" (default): the shape catalogue, corner heights in the
     * block state (quarter-block steps, no block entity: as cheap as plain blocks to save, load, send and draw).
     * "precise": every block an exact Chysalis recipe block (bit-exact curves, one block entity per block, much
     * slower). Materials without a catalogue block always use recipes (needs Chysalis 0.5+).
     */
    public String storage = STORAGE_SHAPES;
    /**
     * Client (global): how Ripen's chiseled terrain is drawn. "smooth" (a smooth surface from a 4x4 grid, default,
     * fast), "smooth_fine" (8x8 grid, rounder), "terraced" (4x4 steps of a quarter block, cheap), "bits" (Chysalis'
     * own voxel mesh, every single bit; slowest). Needs Chysalis 0.5.1+ except "bits".
     */
    // catalogue blocks: "fast" (corners joined into 1-2 triangles), "smooth" (2x2 curved grid, default),
    // "smooth_fine" (4x4), "terraced" (quarter-block steps), "chunky" (half-block steps, potato friendly);
    // "bits" (every bit column, like Chysalis' own blocks; most polygons).
    public String render_style = "smooth";
    /**
     * Client (global): sides of grass blocks (vanilla grass and Ripen's grass terrain). "natural" (default): grass
     * scattered evenly over the side, thinning out down walls (dirt at the bottom of high walls); "vanilla": the
     * usual green band on every block.
     */
    public String grass_sides = "natural";
    /**
     * Client (global): plants, dripstone, corals and other small things standing on (or hanging from) Ripen's shaped
     * blocks are drawn moved down (or up) onto the shaped surface instead of floating at the block's top.
     * Where Propagate already moves a thing, Ripen leaves it to Propagate.
     */
    public boolean plant_offsets = true;
    /**
     * Client (global): where two ground materials meet (stone and sand, grass and gravel ...), "rough" draws the top
     * of the border blocks as a ragged line of quarter-block cells of both materials; "off": straight block edges.
     * Only the look changes: every block stays one material and drops as before.
     */
    public String edge_blend = "rough";
    /**
     * Global: "round" draws leaves as rounded crowns of quarter-block cells (and Chysalis tools chisel them in that
     * shape); "vanilla": plain cubes. Leaves stay vanilla blocks either way (decay, drops, tree fellers).
     */
    public String leaf_shapes = "round";
    /**
     * Gameplay (global): mining a chiseled block that world generation placed and nobody has edited gives
     * its material's normal drop (stone gives cobblestone, a full block) instead of a chiseled block.
     * Player-made chiseled blocks and structure blocks are never affected.
     */
    public boolean natural_blocks_drop_full = true;
    /** Dimensions that ripen. Empty = all. */
    public List<String> dimensions = new ArrayList<>(List.of("minecraft:overworld"));
    /** Blocks of run per block of height on straight slopes: 1 (45 degrees), 2 (1:2) or 4 (1:4). */
    public int slope_length = 2;
    /** Also round the top edge of drops of two blocks or more (cliff lips). */
    public boolean round_cliff_edges = true;
    /**
     * Small plants on a block that would ripen: "auto" (with Propagate installed they stay and sit on the
     * slope; without it short grass and the like are removed and other plants keep the block full),
     * "remove" (always remove what is in #ripen:clear_on_slope), "keep_full" (never touch blocks under plants).
     */
    public String plants = "auto";
    /** Keep the ground full under and around structures (#ripen:ripens_around: no margin, #ripen:ripens_under: no guard). */
    public boolean protect_structures = true;
    /** Blocks of full ground kept around every structure piece (not for #ripen:ripens_around). */
    public int structure_margin = 2;
    /** How far below the highest block a column is searched for its ground (through leaves and plants). */
    public int scan_depth = 32;
    /**
     * Chiseled algorithm: also shape the ground under water (sea, lake and river beds, shores). Cut and grown
     * blocks below the water surface hold water (fluid-logged catalogue blocks).
     */
    public boolean underwater = true;
    /** Chiseled algorithm: the same for lava lakes and their shores (lava-logged blocks, they glow like lava). */
    public boolean lava = true;
    /** Chiseled algorithm: round off cave floors (one block up or down at most, catalogue storage only). */
    public boolean caves = true;
    /** Chiseled algorithm: rough, rounded cave roofs (hanging catalogue blocks of the rock). */
    public boolean cave_roofs = true;
    /** Extra unevenness of cave roofs in bits (0..8). */
    public int cave_roughness = 4;
    /**
     * Tree wood (docs/PLAN_TREES.md): "chiseled" (default) turns the logs of natural trees into slim chiseled wood
     * (square trunks tapering upwards, slim branches, twigs into the crown), also for trees grown from saplings;
     * "vanilla" keeps the logs. ("round_trunks" of 0.5.2 counts as chiseled.)
     */
    public String trees = "chiseled";
    /**
     * Tree crowns, independent of {@link #trees}: "round" (default) rounds the leaf crowns of natural trees off
     * (lone corner leaves go, dents fill in); "vanilla" keeps the leaves as generated.
     */
    public String tree_leaves = "round";
    /**
     * Planned (no effect yet): how detailed trees come down. "whole_blocks" (mining a tree block gives the full
     * block), "fell" (mining the lowest log fells the whole tree), "axe_strips" (an axe removes all chisels).
     */
    public String tree_felling = "whole_blocks";
    /** Planned (no effect yet): a felled tree's chisels land on the ground around it as fallen bits. */
    public boolean tree_fallen_bits = false;
    /** Vanilla materials that should not ripen (block ids). */
    public List<String> disabled_materials = new ArrayList<>();
    /** Modded terrain blocks that should ripen (block ids). Needs a restart; clients need the same list. */
    public List<String> extra_materials = new ArrayList<>();

    private static volatile RipenConfig current = new RipenConfig();
    /** Settings of the running world, or null (no world running). */
    private static volatile RipenConfig world;
    /** Settings chosen in the Create World screen for the world about to be created (client), or null. */
    public static volatile RipenConfig pendingNewWorld;
    private transient Set<ResourceKey<Level>> dimensionKeys;

    /** Settings in effect: the running world's, else the defaults. */
    public static RipenConfig get() {
        RipenConfig w = world;
        return w != null ? w : current;
    }

    /** {@code config/ripen.json} (defaults for new worlds and the global settings). */
    public static RipenConfig defaults() {
        return current;
    }

    public RipenConfig copy() {
        return GSON.fromJson(GSON.toJson(this), RipenConfig.class);
    }

    /** Loads (or creates) the running world's settings; called when a server starts. */
    public static RipenConfig loadWorld(Path file) {
        RipenConfig c = null;
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                c = GSON.fromJson(r, RipenConfig.class);
            } catch (Exception e) {
                Ripen.LOG.error("Ripen: could not read {} ({}); using the defaults", file, e.toString());
            }
        }
        boolean created = c == null;
        if (created) {
            RipenConfig pending = pendingNewWorld;
            pendingNewWorld = null;
            c = (pending != null ? pending : current).copy();
        }
        c.fix();
        // global settings always come from config/ripen.json
        c.natural_blocks_drop_full = current.natural_blocks_drop_full;
        c.render_style = current.render_style;
        c.grass_sides = current.grass_sides;
        c.plant_offsets = current.plant_offsets;
        c.edge_blend = current.edge_blend;
        c.leaf_shapes = current.leaf_shapes;
        c.extra_materials = current.extra_materials;
        if (created) c.saveTo(file);
        world = c;
        Ripen.LOG.info("Ripen: world generation \"{}\" for this world ({})", c.algorithm, file);
        return c;
    }

    public static void unloadWorld() {
        world = null;
    }

    /** Writes this world's settings back (after a change with /ripen). */
    public static void saveWorld(Path file) {
        RipenConfig w = world;
        if (w != null) w.saveTo(file);
    }

    public static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("ripen.json");
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** Reads the file (writing the defaults if it is missing). Bad values are corrected and logged. */
    public static RipenConfig load() {
        Path f = file();
        RipenConfig c = new RipenConfig();
        if (Files.exists(f)) {
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                RipenConfig read = GSON.fromJson(r, RipenConfig.class);
                if (read != null) c = read;
            } catch (Exception e) {
                Ripen.LOG.error("Ripen: could not read {} ({}); using defaults", f, e.toString());
            }
        }
        c.fix();
        if (!Files.exists(f)) c.save();
        current = c;
        return c;
    }

    public boolean save() {
        return saveTo(file());
    }

    public boolean saveTo(Path f) {
        try {
            Files.createDirectories(f.getParent());
            try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8)) {
                GSON.toJson(this, w);
            }
            return true;
        } catch (IOException e) {
            Ripen.LOG.error("Ripen: could not write {}", f, e);
            return false;
        }
    }

    public void fix() {
        algorithm = algorithm == null ? CHISELED : algorithm.toLowerCase(Locale.ROOT);
        if (!algorithm.equals(CHISELED) && !algorithm.equals(CARVED_SMOOTH) && !algorithm.equals(OFF)) {
            Ripen.LOG.warn("Ripen: algorithm must be chiseled, carved_smooth or off (was {}); using chiseled", algorithm);
            algorithm = CHISELED;
        }
        blocky_patches = Math.max(0f, Math.min(1f, blocky_patches));
        cliff_height = Math.max(2, Math.min(16, cliff_height));
        max_depth = Math.max(1, Math.min(4, max_depth));
        render_style = render_style == null ? "smooth" : render_style.toLowerCase(Locale.ROOT);
        if (!RENDER_STYLES.contains(render_style)) render_style = "smooth";
        grass_sides = "vanilla".equalsIgnoreCase(grass_sides) ? "vanilla" : "natural";
        storage = storage == null ? STORAGE_SHAPES : storage.toLowerCase(Locale.ROOT);
        if (!storage.equals(STORAGE_SHAPES) && !storage.equals(STORAGE_PRECISE)) storage = STORAGE_SHAPES;
        rock_sharpness = Math.max(0f, Math.min(1f, rock_sharpness));
        if (dimensions == null) dimensions = new ArrayList<>();
        if (disabled_materials == null) disabled_materials = new ArrayList<>();
        if (extra_materials == null) extra_materials = new ArrayList<>();
        if (slope_length != 1 && slope_length != 2 && slope_length != 4) {
            Ripen.LOG.warn("Ripen: slope_length must be 1, 2 or 4 (was {}); using 2", slope_length);
            slope_length = 2;
        }
        plants = plants == null ? "auto" : plants.toLowerCase(Locale.ROOT);
        if (!plants.equals("auto") && !plants.equals("remove") && !plants.equals("keep_full")) {
            Ripen.LOG.warn("Ripen: plants must be auto, remove or keep_full (was {}); using auto", plants);
            plants = "auto";
        }
        structure_margin = Math.max(0, Math.min(8, structure_margin));
        scan_depth = Math.max(4, Math.min(128, scan_depth));
        cave_roughness = Math.max(0, Math.min(8, cave_roughness));
        if (trees == null || "round_trunks".equals(trees)) trees = "chiseled";
        if (tree_leaves == null) tree_leaves = "round";
        if (leaf_shapes == null) leaf_shapes = "round";
        if (edge_blend == null) edge_blend = "rough";
        if (tree_felling == null) tree_felling = "whole_blocks";
    }

    public int slopeLength() {
        return slope_length;
    }

    public boolean ripens(ResourceKey<Level> dimension) {
        if (!enabled || OFF.equals(algorithm)) return false;
        if (dimensions.isEmpty()) return true;
        Set<ResourceKey<Level>> keys = dimensionKeys;
        if (keys == null) {
            keys = new HashSet<>();
            for (String s : dimensions) {
                Identifier id = Identifier.tryParse(s);
                if (id != null) keys.add(ResourceKey.create(Registries.DIMENSION, id));
            }
            dimensionKeys = keys;
        }
        return keys.contains(dimension);
    }
}
