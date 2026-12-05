package io.github.immakingtools.sereneseasonsmultifix;

import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

@EventBusSubscriber(modid = SSMultifixMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class NetRegistration {

    private NetRegistration() {}

    @SubscribeEvent
    public static void register(final RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(LodChunksPayload.TYPE, LodChunksPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player().level() instanceof ClientLevel level) {
                        ClientEvents.onLodChunks(level, payload.chunks());
                    }
                }));
    }
}
