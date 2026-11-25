package dev.chysalis.ripen.net;

import dev.chysalis.ripen.block.RipenedBlock;
import dev.chysalis.ripen.compat.ChysalisCompat;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Ripened ground becomes Chysalis bits when a player works it: the first click with any Chysalis tool
 * (chisel, shaper, bits, bag, stamp ...) "loosens" the block into a chiseled block of the same shape,
 * the next click is a normal Chysalis action. Left clicks come from the client
 * ({@link PromotePayload}, sent before Chysalis' own input handling), right clicks through
 * {@link UseBlockCallback}.
 */
public final class Promote {
    private Promote() {}

    public static void init() {
        PayloadTypeRegistry.serverboundPlay().register(PromotePayload.TYPE, PromotePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(PromotePayload.TYPE, (payload, context) -> promote(context.player(), payload.pos()));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!ChysalisCompat.AVAILABLE || !isChysalisTool(player.getItemInHand(hand))) return InteractionResult.PASS;
            BlockState st = level.getBlockState(hit.getBlockPos());
            if (!(st.getBlock() instanceof RipenedBlock)) return InteractionResult.PASS;
            if (player instanceof ServerPlayer sp) promote(sp, hit.getBlockPos());
            return InteractionResult.SUCCESS;
        });
    }

    public static boolean isChysalisTool(ItemStack stack) {
        return !stack.isEmpty() && "chysalis".equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace());
    }

    /** Server: checks reach and permission, then hands the block to Chysalis. */
    public static void promote(ServerPlayer player, BlockPos pos) {
        if (!(player.level() instanceof ServerLevel level)) return;
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 8 * 8) return;
        if (!level.mayInteract(player, pos) || !player.mayBuild()) return;
        BlockState st = level.getBlockState(pos);
        if (!(st.getBlock() instanceof RipenedBlock r)) return;
        if (ChysalisCompat.promote(player, level, pos, r.materialState(), RipenedBlock.corners(st)))
            player.sendSystemMessage(Component.translatable("ripen.message.loosened"), true);
    }
}
