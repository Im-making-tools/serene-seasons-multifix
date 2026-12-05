package io.github.immakingtools.sereneseasonsmultifix;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

import java.util.function.Consumer;

import sereneseasons.api.season.SeasonChangedEvent;

import glitchcore.event.EventManager;

@Mod(SSMultifixMod.MODID)
public final class SSMultifixMod {

    public static final String MODID = "serenesessionsmultifix";

    public static net.minecraft.resources.ResourceLocation id(String path) {
        return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    public SSMultifixMod(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.CLIENT, ModConf.clientSpec);
        modContainer.registerConfig(ModConfig.Type.COMMON, ModConf.serverSpec);

        // GlitchCore/SS season change -> server-side snow/LOD sweeps.
        EventManager.addListener((Consumer<SeasonChangedEvent.Standard>) ServerEvents::onSeasonChanged);
    }
}
