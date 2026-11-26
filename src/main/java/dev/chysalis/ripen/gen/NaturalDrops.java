package dev.chysalis.ripen.gen;

import dev.chysalis.ripen.compat.Recipes;
import dev.chysalis.ripen.config.RipenConfig;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * "Natural blocks drop full blocks" (Mod Menu / config, on by default): mining a chiseled block that
 * world generation placed and nobody has edited since gives what its material would give (stone:
 * cobblestone, grass: dirt ...), so a new world plays like vanilla at the start. Chiseled blocks made by
 * players, and blocks of structures, are never Ripen recipe blocks and keep their normal drops.
 */
public final class NaturalDrops {
    private NaturalDrops() {}

    public static void init() {
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            if (!(level instanceof ServerLevel server) || player.isCreative()) return true;
            if (state.getBlock() instanceof dev.chysalis.ripen.block.TerrainBlock t) {
                // catalogue terrain drops its material through its loot table; with the setting off it drops bits
                if (RipenConfig.defaults().natural_blocks_drop_full || !dev.chysalis.ripen.compat.ChysalisCompat.AVAILABLE) return true;
                if (!dev.chysalis.ripen.compat.ChysalisCompat.promoteMask((net.minecraft.server.level.ServerPlayer) player, server, pos,
                        t.materialState(), dev.chysalis.ripen.block.TerrainBits.mask(dev.chysalis.ripen.block.TerrainBlock.index(state)), false)) return true;
                server.destroyBlock(pos, true, player);
                return false;
            }
            if (!RipenConfig.defaults().natural_blocks_drop_full || !Recipes.isNatural(level, pos)) return true;
            List<BlockState> mats = Recipes.materials(level, pos);
            if (mats == null || mats.isEmpty()) return true;
            BlockState main = mats.get(0);
            ItemStack tool = player.getMainHandItem();
            if (player.hasCorrectToolForDrops(main)) {
                Block.dropResources(main, server, pos, null, player, tool);
                // other materials of the block (pebbles, ore bits: later stages) would be handed out as bits here
            }
            tool.mineBlock(server, main, pos, player);
            server.destroyBlock(pos, false, player);
            return false; // handled
        });
    }
}
