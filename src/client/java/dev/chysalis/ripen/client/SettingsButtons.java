package dev.chysalis.ripen.client;

import dev.chysalis.ripen.compat.Recipes;
import dev.chysalis.ripen.config.RipenConfig;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The world-generation buttons, shared by the "Ripen" tab of the Create World screen (settings of the
 * new world) and the Mod Menu screen (defaults for new worlds). Each button cycles through its values.
 */
final class SettingsButtons {
    private SettingsButtons() {}

    static final int W = 210, H = 20;

    private record Choice<T>(T value, String key) {}

    private static <T> Button cycle(String key, List<Choice<T>> values, java.util.function.Supplier<T> get, Consumer<T> set,
                                    Runnable changed) {
        Function<T, Component> label = v -> {
            String k = values.get(0).key();
            for (Choice<T> c : values) if (c.value().equals(v)) k = c.key();
            return Component.translatable("ripen.setting." + key, Component.translatable("ripen.value." + k));
        };
        Button[] self = new Button[1];
        self[0] = Button.builder(label.apply(get.get()), b -> {
                    T now = get.get();
                    int i = 0;
                    for (int k = 0; k < values.size(); k++) if (values.get(k).value().equals(now)) i = k;
                    T next = values.get((i + 1) % values.size()).value();
                    set.accept(next);
                    self[0].setMessage(label.apply(next));
                    changed.run();
                }).size(W, H)
                .tooltip(Tooltip.create(Component.translatable("ripen.setting." + key + ".tip"))).build();
        return self[0];
    }

    /** World-generation buttons editing {@code cfg} (stage 1 settings). */
    static List<Button> worldGen(RipenConfig cfg, Runnable changed) {
        List<Button> out = new ArrayList<>();
        out.add(cycle("algorithm", List.of(
                        new Choice<>(RipenConfig.CHISELED, Recipes.AVAILABLE ? "chiseled" : "chiseled_missing"),
                        new Choice<>(RipenConfig.CARVED_SMOOTH, "carved_smooth"),
                        new Choice<>(RipenConfig.OFF, "off")),
                () -> cfg.algorithm, v -> cfg.algorithm = v, changed));
        out.add(cycle("storage", List.of(new Choice<>(RipenConfig.STORAGE_SHAPES, "shapes"), new Choice<>(RipenConfig.STORAGE_PRECISE, "precise")),
                () -> cfg.storage, v -> cfg.storage = v, changed));
        out.add(cycle("blocky", List.of(new Choice<>(0f, "none"), new Choice<>(0.03f, "few"), new Choice<>(0.12f, "some"), new Choice<>(0.3f, "many")),
                () -> nearest(cfg.blocky_patches, 0f, 0.03f, 0.12f, 0.3f), v -> cfg.blocky_patches = v, changed));
        out.add(cycle("rock", List.of(new Choice<>(0.05f, "soft"), new Choice<>(0.15f, "normal"), new Choice<>(0.4f, "sharp")),
                () -> nearest(cfg.rock_sharpness, 0.05f, 0.15f, 0.4f), v -> cfg.rock_sharpness = v, changed));
        out.add(cycle("cliff", List.of(new Choice<>(3, "cliff3"), new Choice<>(4, "cliff4"), new Choice<>(6, "cliff6")),
                () -> cfg.cliff_height <= 3 ? 3 : cfg.cliff_height >= 6 ? 6 : 4, v -> cfg.cliff_height = v, changed));
        out.add(cycle("plants", List.of(new Choice<>("auto", "auto"), new Choice<>("remove", "remove"), new Choice<>("keep_full", "keep_full")),
                () -> cfg.plants, v -> cfg.plants = v, changed));
        out.add(cycle("underwater", List.of(new Choice<>(true, "on"), new Choice<>(false, "off")),
                () -> cfg.underwater, v -> {
                    cfg.underwater = v;
                    cfg.lava = v;
                }, changed));
        out.add(cycle("caves", List.of(new Choice<>(true, "on"), new Choice<>(false, "off")),
                () -> cfg.caves, v -> {
                    cfg.caves = v;
                    cfg.cave_roofs = v;
                }, changed));
        out.add(cycle("trees", List.of(new Choice<>("chiseled", "chiseled"), new Choice<>("vanilla", "vanilla")),
                () -> "round_trunks".equals(cfg.trees) ? "chiseled" : cfg.trees, v -> cfg.trees = v, changed));
        out.add(cycle("tree_leaves", List.of(new Choice<>("round", "round"), new Choice<>("vanilla", "vanilla")),
                () -> cfg.tree_leaves, v -> cfg.tree_leaves = v, changed));
        out.add(cycle("structures", List.of(new Choice<>(true, "on"), new Choice<>(false, "off")),
                () -> cfg.protect_structures, v -> cfg.protect_structures = v, changed));
        out.add(cycle("dimensions", List.of(new Choice<>(true, "overworld"), new Choice<>(false, "all")),
                () -> cfg.dimensions.size() == 1 && cfg.dimensions.contains("minecraft:overworld"),
                v -> {
                    cfg.dimensions.clear();
                    if (v) cfg.dimensions.add("minecraft:overworld");
                }, changed));
        return out;
    }

    /** Gameplay / display buttons (global settings). */
    static List<Button> gameplay(RipenConfig cfg, Runnable changed) {
        return List.of(
                cycle("grass_sides", List.of(new Choice<>("natural", "natural"), new Choice<>("vanilla", "vanilla")),
                        () -> cfg.grass_sides, v -> {
                            cfg.grass_sides = v;
                            TerrainMesher.clear();
                            var mc = net.minecraft.client.Minecraft.getInstance();
                            if (mc.levelExtractor != null && mc.level != null) mc.levelExtractor.allChanged();
                        }, changed),
                cycle("plant_offsets", List.of(new Choice<>(true, "on"), new Choice<>(false, "off")),
                        () -> cfg.plant_offsets, v -> {
                            cfg.plant_offsets = v;
                            redraw();
                        }, changed),
                cycle("leaf_shapes", List.of(new Choice<>("round", "round"), new Choice<>("vanilla", "vanilla")),
                        () -> cfg.leaf_shapes, v -> {
                            cfg.leaf_shapes = v;
                            redraw();
                        }, changed),
                cycle("edge_blend", List.of(new Choice<>("rough", "rough"), new Choice<>("off", "off")),
                        () -> cfg.edge_blend, v -> {
                            cfg.edge_blend = v;
                            redraw();
                        }, changed),
                cycle("natural_drops", List.of(new Choice<>(true, "on"), new Choice<>(false, "off")),
                        () -> cfg.natural_blocks_drop_full, v -> cfg.natural_blocks_drop_full = v, changed),
                cycle("render_style", List.of(new Choice<>("smooth", "smooth"), new Choice<>("smooth_fine", "smooth_fine"),
                                new Choice<>("fast", "fast"), new Choice<>("terraced", "terraced"), new Choice<>("chunky", "chunky"),
                                new Choice<>("bits", "bits")),
                        () -> cfg.render_style, v -> {
                            cfg.render_style = v;
                            TerrainMesher.clear();
                            var mc = net.minecraft.client.Minecraft.getInstance();
                            if (mc.levelExtractor != null && mc.level != null) mc.levelExtractor.allChanged(); // redraw terrain
                        }, changed));
    }

    private static void redraw() {
        TerrainMesher.clear();
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.levelExtractor != null && mc.level != null) mc.levelExtractor.allChanged();
    }

    private static float nearest(float v, float... options) {
        float best = options[0];
        for (float o : options) if (Math.abs(o - v) < Math.abs(best - v)) best = o;
        return best;
    }
}
