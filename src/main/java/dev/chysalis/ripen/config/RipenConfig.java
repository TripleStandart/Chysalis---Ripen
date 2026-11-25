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
 * {@code config/ripen.json}. Server side only: world generation runs on the server, and the blocks
 * render the same on every client. Only {@code extra_materials} must match between server and clients
 * (it registers blocks, so Fabric's registry sync refuses mismatched clients).
 */
public final class RipenConfig {
    /** Master switch for new chunks. Already ripened ground stays as it is. */
    public boolean enabled = true;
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
    /** Vanilla materials that should not ripen (block ids). */
    public List<String> disabled_materials = new ArrayList<>();
    /** Modded terrain blocks that should ripen (block ids). Needs a restart; clients need the same list. */
    public List<String> extra_materials = new ArrayList<>();

    private static volatile RipenConfig current = new RipenConfig();
    private transient Set<ResourceKey<Level>> dimensionKeys;

    public static RipenConfig get() {
        return current;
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
        try {
            Files.createDirectories(file().getParent());
            try (Writer w = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
                GSON.toJson(this, w);
            }
            return true;
        } catch (IOException e) {
            Ripen.LOG.error("Ripen: could not write {}", file(), e);
            return false;
        }
    }

    private void fix() {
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
    }

    public int slopeLength() {
        return slope_length;
    }

    public boolean ripens(ResourceKey<Level> dimension) {
        if (!enabled) return false;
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
