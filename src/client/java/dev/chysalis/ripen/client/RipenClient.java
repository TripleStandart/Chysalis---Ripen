package dev.chysalis.ripen.client;

import dev.chysalis.ripen.Ripen;
import dev.chysalis.ripen.block.RipenedBlock;
import dev.chysalis.ripen.compat.ChysalisCompat;
import dev.chysalis.ripen.net.Promote;
import dev.chysalis.ripen.net.PromotePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public final class RipenClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        RipenModel.register();

        // Left click with a Chysalis tool on ripened ground: loosen it into bits first. Registered in an
        // early phase so it runs before Chysalis' own left-click handling (which would refuse the block).
        Identifier early = Ripen.id("before_chysalis");
        ClientPreAttackCallback.EVENT.addPhaseOrdering(early, Event.DEFAULT_PHASE);
        ClientPreAttackCallback.EVENT.register(early, (client, player, clickCount) -> {
            if (!ChysalisCompat.AVAILABLE || client.level == null) return false;
            if (!(client.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) return false;
            BlockState st = client.level.getBlockState(bhr.getBlockPos());
            if (!(st.getBlock() instanceof RipenedBlock) || !Promote.isChysalisTool(player.getMainHandItem())) return false;
            if (clickCount > 0 && ClientPlayNetworking.canSend(PromotePayload.TYPE)) {
                ClientPlayNetworking.send(new PromotePayload(bhr.getBlockPos()));
                player.displayClientMessage(Component.translatable("ripen.message.loosened"), true);
            }
            return true;
        });
    }
}
