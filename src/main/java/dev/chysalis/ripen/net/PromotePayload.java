package dev.chysalis.ripen.net;

import dev.chysalis.ripen.Ripen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> server: the player left-clicked a ripened block with a Chysalis tool. */
public record PromotePayload(BlockPos pos) implements CustomPacketPayload {
    public static final Type<PromotePayload> TYPE = new Type<>(Ripen.id("promote"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PromotePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, PromotePayload::pos, PromotePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
