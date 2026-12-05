package io.github.immakingtools.sereneseasonsmultifix;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record LodChunksPayload(long[] chunks) implements CustomPacketPayload {

    public static final Type<LodChunksPayload> TYPE = new Type<>(SSMultifixMod.id("lod_chunks"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LodChunksPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public LodChunksPayload decode(RegistryFriendlyByteBuf buf) {
                    return new LodChunksPayload(buf.readLongArray());
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, LodChunksPayload payload) {
                    buf.writeLongArray(payload.chunks());
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
