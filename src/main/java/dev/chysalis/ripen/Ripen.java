package dev.chysalis.ripen;

import dev.chysalis.ripen.block.RipenBlocks;
import dev.chysalis.ripen.command.RipenCommands;
import dev.chysalis.ripen.config.RipenConfig;
import dev.chysalis.ripen.gen.RipenAttachments;
import dev.chysalis.ripen.net.Promote;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Ripen (Chysalis add-on): softens freshly generated terrain with Chysalis shapes.
 *
 * <p>Vanilla and every other world-gen mod build the land first (noise, biomes, carvers, features,
 * structures). Only when a chunk and all its neighbours are finished does Ripen look at the surface and
 * turn the edges of one-block steps into slopes and corners. Ripened ground is a plain block state per
 * material (no block entity), so it costs no more to store, load, send or draw than vanilla terrain.
 * It becomes real Chysalis bits the first time a player works it with a Chysalis tool.
 */
public final class Ripen implements ModInitializer {
    public static final String MOD_ID = "ripen";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    private static boolean treeBitsDone;

    @Override
    public void onInitialize() {
        RipenConfig.load();
        RipenBlocks.init();
        RipenAttachments.init();
        Promote.init();
        RipenCommands.init();
        dev.chysalis.ripen.compat.Recipes.init();
        dev.chysalis.ripen.compat.ChysalisCompat.registerTerrainBits(dev.chysalis.ripen.block.RipenBlocks.allTerrain());
        dev.chysalis.ripen.gen.NaturalDrops.init();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            RipenConfig.loadWorld(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("ripen.json"));
            if (!treeBitsDone) {
                treeBitsDone = true; // all mods' blocks exist now
                dev.chysalis.ripen.compat.ChysalisCompat.registerTreeBits("round".equals(RipenConfig.defaults().leaf_shapes));
            }
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            RipenConfig.unloadWorld();
            dev.chysalis.ripen.gen.ChiselPass.clear();
        });
        LOG.info("Ripen loaded - {} terrain materials, default algorithm \"{}\", chiseled terrain {}", RipenBlocks.count(),
                RipenConfig.defaults().algorithm, dev.chysalis.ripen.compat.Recipes.AVAILABLE ? "available" : "needs Chysalis 0.5+");
    }
}
