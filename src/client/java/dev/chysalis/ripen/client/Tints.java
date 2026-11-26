package dev.chysalis.ripen.client;

import dev.chysalis.ripen.Ripen;
import dev.chysalis.ripen.block.RipenBlocks;
import dev.chysalis.ripen.block.RipenedBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;

/**
 * Biome tints (grass, foliage ...) are looked up by the block that is drawn, so every ripened block gets
 * its material's tint sources. Done at each model reload, before the block model set is built.
 */
final class Tints {
    private Tints() {}

    static void register() {
        try {
            BlockColors colors = Minecraft.getInstance().getBlockColors();
            for (RipenedBlock b : RipenBlocks.all()) {
                var sources = colors.getTintSources(b.materialState());
                if (sources != null && !sources.isEmpty()) colors.register(sources, b);
            }
            for (var b : RipenBlocks.allTerrain()) {
                var sources = colors.getTintSources(b.materialState());
                if (sources != null && !sources.isEmpty()) colors.register(sources, b);
            }
        } catch (Throwable t) {
            Ripen.LOG.error("Ripen: could not copy biome tints to ripened blocks (they will look grey)", t);
        }
    }
}
