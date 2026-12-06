package dev.chysalis.ripen.block;

import dev.chysalis.ripen.Ripen;
import dev.chysalis.ripen.config.RipenConfig;
import dev.chysalis.ripen.core.Shape;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One {@link RipenedBlock} per terrain material, registered at start-up. Vanilla materials are
 * {@code ripen:<path>} (e.g. {@code ripen:grass_block}), modded ones {@code ripen:<namespace>/<path>}.
 */
public final class RipenBlocks {
    /** Natural ground that ripens by default. Ids that don't exist in this version are skipped. */
    public static final List<String> VANILLA = List.of(
            "grass_block", "dirt", "coarse_dirt", "rooted_dirt", "podzol", "mycelium", "mud",
            "moss_block", "pale_moss_block",
            "sand", "red_sand", "gravel", "clay", "snow_block",
            "stone", "deepslate", "andesite", "diorite", "granite", "tuff", "calcite", "dripstone_block",
            "sandstone", "red_sandstone",
            "terracotta", "white_terracotta", "orange_terracotta", "magenta_terracotta", "light_blue_terracotta",
            "yellow_terracotta", "lime_terracotta", "pink_terracotta", "gray_terracotta", "light_gray_terracotta",
            "cyan_terracotta", "purple_terracotta", "blue_terracotta", "brown_terracotta", "green_terracotta",
            "red_terracotta", "black_terracotta",
            "netherrack", "soul_soil", "end_stone",
            "packed_ice", "blackstone", "basalt", "smooth_basalt", "crimson_nylium", "warped_nylium");

    private static final Map<Block, RipenedBlock> BY_MATERIAL = new ConcurrentHashMap<>();
    private static final Map<Block, TerrainBlock> TERRAIN = new ConcurrentHashMap<>();
    private static final Map<Block, CeilingBlock> CEILING = new ConcurrentHashMap<>();
    private static final Map<Block, TrunkBlock> TRUNK = new ConcurrentHashMap<>();
    private static final Map<Block, WoodBlock> WOOD = new ConcurrentHashMap<>();
    /** Vanilla logs / stems with a chiseled wood block; mod logs get one as they register (see {@link #moddedLog}). */
    public static final List<String> WOOD_LOGS = List.of("oak_log", "spruce_log", "birch_log", "jungle_log", "acacia_log",
            "dark_oak_log", "mangrove_log", "cherry_log", "pale_oak_log", "crimson_stem", "warped_stem");
    /** Vanilla logs with a round trunk block (single trunks of natural trees). Keep in step with tools/gen_resources.py. */
    public static final List<String> TRUNK_LOGS = List.of("oak_log", "spruce_log", "birch_log", "jungle_log", "acacia_log",
            "dark_oak_log", "mangrove_log", "cherry_log", "pale_oak_log");
    /** Materials that get a ceiling (cave roof) block: rock that forms cave roofs. */
    public static final Set<String> CEILING_MATERIALS = Set.of("minecraft:stone", "minecraft:deepslate", "minecraft:andesite",
            "minecraft:diorite", "minecraft:granite", "minecraft:tuff", "minecraft:calcite", "minecraft:dripstone_block",
            "minecraft:sandstone", "minecraft:red_sandstone", "minecraft:netherrack", "minecraft:blackstone",
            "minecraft:basalt", "minecraft:end_stone", "minecraft:dirt", "minecraft:packed_ice");
    private static final Set<Identifier> WANTED_MODDED = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private RipenBlocks() {}

    public static void init() {
        RipenConfig cfg = RipenConfig.get();
        Set<String> disabled = new HashSet<>();
        for (String s : cfg.disabled_materials) {
            Identifier id = Identifier.tryParse(s);
            if (id != null) disabled.add(id.toString());
        }
        for (String path : VANILLA) {
            Identifier id = Identifier.withDefaultNamespace(path);
            if (disabled.contains(id.toString())) continue;
            BuiltInRegistries.BLOCK.getOptional(id).ifPresent(b -> register(id, b));
        }
        for (String path : TRUNK_LOGS) {
            Identifier id = Identifier.withDefaultNamespace(path);
            BuiltInRegistries.BLOCK.getOptional(id).ifPresent(log -> {
                ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Ripen.id("trunk/" + path));
                BlockBehaviour.Properties props = BlockBehaviour.Properties.ofFullCopy(log).setId(key)
                        .overrideLootTable(log.getLootTable()).overrideDescription(log.getDescriptionId()).noOcclusion()
                        // the log's map colour depends on its axis, which trunks don't have
                        .mapColor(log.defaultBlockState().getMapColor(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO));
                TRUNK.put(log, Registry.register(BuiltInRegistries.BLOCK, key, new TrunkBlock(log, props)));
            });
        }
        for (String path : WOOD_LOGS) {
            Identifier id = Identifier.withDefaultNamespace(path);
            BuiltInRegistries.BLOCK.getOptional(id).ifPresent(log -> registerWood(id, log));
        }
        // mod trees (Biomes O' Plenty and others): their logs get a chiseled wood block too, as they register
        for (Block b : java.util.List.copyOf(java.util.stream.StreamSupport.stream(BuiltInRegistries.BLOCK.spliterator(), false).toList())) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(b);
            if (moddedLog(id, b)) registerWood(id, b);
        }
        RegistryEntryAddedCallback.event(BuiltInRegistries.BLOCK).register((rawId, id, block) -> {
            if (moddedLog(id, block)) registerWood(id, block);
        });
        for (String s : cfg.extra_materials) {
            Identifier id = Identifier.tryParse(s);
            if (id == null || id.getNamespace().equals(Ripen.MOD_ID)) continue;
            var existing = BuiltInRegistries.BLOCK.getOptional(id);
            if (existing.isPresent()) register(id, existing.get());
            else WANTED_MODDED.add(id);
        }
        // Mods that load after Ripen: register their ripened block as soon as theirs appears.
        if (!WANTED_MODDED.isEmpty()) {
            RegistryEntryAddedCallback.event(BuiltInRegistries.BLOCK).register((rawId, id, block) -> {
                if (WANTED_MODDED.remove(id)) register(id, block);
            });
        }
    }

    /** A mod's tree log: "..._log" / "..._stem", a pillar block, not stripped. */
    static boolean moddedLog(Identifier id, Block b) {
        if (id.getNamespace().equals("minecraft") || id.getNamespace().equals(Ripen.MOD_ID)) return false;
        String p = id.getPath();
        if (!(p.endsWith("_log") || p.endsWith("_stem")) || p.contains("stripped")) return false;
        try {
            BlockState d = b.defaultBlockState();
            return d.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS) && !d.hasBlockEntity();
        } catch (Throwable t) {
            return false;
        }
    }

    private static void registerWood(Identifier logId, Block log) {
        if (WOOD.containsKey(log)) return;
        try {
            String path = logId.getNamespace().equals("minecraft") ? logId.getPath() : logId.getNamespace() + "/" + logId.getPath();
            ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Ripen.id("wood/" + path));
            BlockBehaviour.Properties props = BlockBehaviour.Properties.ofFullCopy(log).setId(key)
                    .overrideLootTable(log.getLootTable()).overrideDescription(log.getDescriptionId()).noOcclusion()
                    .mapColor(log.defaultBlockState().getMapColor(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO));
            WoodBlock w = Registry.register(BuiltInRegistries.BLOCK, key, new WoodBlock(log, props));
            WOOD.put(log, w);
            String p = logId.getPath();
            if (!p.contains("crimson") && !p.contains("warped") && !p.contains("nether"))
                net.fabricmc.fabric.api.registry.FlammableBlockRegistry.getDefaultInstance().add(w, 5, 5);
        } catch (Throwable t) {
            Ripen.LOG.warn("Ripen: no chiseled wood for {}: {}", logId, t.toString());
        }
    }

    /** The chiseled wood block of a log, or null. */
    public static WoodBlock wood(Block log) {
        return WOOD.get(log);
    }

    public static Collection<WoodBlock> allWood() {
        return Collections.unmodifiableCollection(WOOD.values());
    }

    private static void register(Identifier materialId, Block material) {
        if (material == Blocks.AIR || material instanceof RipenedBlock || material instanceof TerrainBlock || BY_MATERIAL.containsKey(material)) return;
        if (material.defaultBlockState().hasBlockEntity()) {
            Ripen.LOG.warn("Ripen: {} has a block entity and can't ripen", materialId);
            return;
        }
        String path = materialId.getNamespace().equals("minecraft")
                ? materialId.getPath() : materialId.getNamespace() + "/" + materialId.getPath();
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Ripen.id(path));
        BlockBehaviour.Properties props = BlockBehaviour.Properties.ofFullCopy(material)
                .setId(key)
                .overrideLootTable(material.getLootTable())
                .overrideDescription(material.getDescriptionId());
        RipenedBlock block = Registry.register(BuiltInRegistries.BLOCK, key, new RipenedBlock(material, props));
        BY_MATERIAL.put(material, block);
        // the shape catalogue block of the same material (chiseled algorithm, "shapes" storage)
        ResourceKey<Block> tkey = ResourceKey.create(Registries.BLOCK, Ripen.id("terrain/" + path));
        TERRAIN.put(material, Registry.register(BuiltInRegistries.BLOCK, tkey, new TerrainBlock(material, terrainProps(material, tkey))));
        // the ceiling variant (cave roofs), rock only (keeps the number of block states down)
        if (!CEILING_MATERIALS.contains(materialId.toString())) return;
        ResourceKey<Block> ckey = ResourceKey.create(Registries.BLOCK, Ripen.id("ceiling/" + path));
        CEILING.put(material, Registry.register(BuiltInRegistries.BLOCK, ckey, new CeilingBlock(material, terrainProps(material, ckey))));
    }

    private static BlockBehaviour.Properties terrainProps(Block material, ResourceKey<Block> key) {
        int light = material.defaultBlockState().getLightEmission();
        return BlockBehaviour.Properties.ofFullCopy(material)
                .setId(key)
                .overrideLootTable(material.getLootTable())
                .overrideDescription(material.getDescriptionId())
                .lightLevel(s -> s.hasProperty(TerrainBlock.FLUID) && s.getValue(TerrainBlock.FLUID) == TerrainFluid.LAVA ? 15 : light);
    }

    /** The round trunk block of a log, or null. */
    public static TrunkBlock trunk(Block log) {
        return TRUNK.get(log);
    }

    public static Collection<TrunkBlock> allTrunks() {
        return Collections.unmodifiableCollection(TRUNK.values());
    }

    /** The ceiling (hanging) terrain block of a material, or null. */
    public static CeilingBlock ceiling(Block material) {
        return CEILING.get(material);
    }

    /** The catalogue terrain block of a material, or null. */
    public static TerrainBlock terrain(Block material) {
        return TERRAIN.get(material);
    }

    /** Floor and ceiling terrain blocks. */
    public static Collection<TerrainBlock> allTerrain() {
        List<TerrainBlock> all = new ArrayList<>(TERRAIN.values());
        all.addAll(CEILING.values());
        return Collections.unmodifiableList(all);
    }

    /** The ripened block of a material, or null if the material doesn't ripen. */
    public static RipenedBlock forMaterial(Block material) {
        return BY_MATERIAL.get(material);
    }

    public static Collection<RipenedBlock> all() {
        return Collections.unmodifiableCollection(BY_MATERIAL.values());
    }

    public static int count() {
        return BY_MATERIAL.size();
    }

    /** The state for a material, shape and downhill facing ({@link dev.chysalis.ripen.core.Facing}), or null. */
    public static BlockState stateFor(Block material, Shape shape, int facing) {
        RipenedBlock b = forMaterial(material);
        if (b == null) return null;
        return b.defaultBlockState().setValue(RipenedBlock.SHAPE, RipenShape.of(shape))
                .setValue(RipenedBlock.FACING, RipenedBlock.direction(facing));
    }
}
