package io.github.immakingtools.sereneseasonsmultifix;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import sereneseasons.api.season.SeasonChangedEvent;
import sereneseasons.api.season.SeasonHelper;

@EventBusSubscriber(modid = SSMultifixMod.MODID)
public final class ServerEvents {

    private static boolean serverLeafless;

    private ServerEvents() {}

    private static boolean overworld(net.minecraft.world.level.LevelAccessor level) {
        return level instanceof ServerLevel serverLevel && serverLevel.dimension() == Level.OVERWORLD;
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!overworld(event.getLevel())) return;
        SeasonRefresh.of((ServerLevel) event.getLevel()).onChunkLoad(event.getChunk().getPos().toLong());
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (!overworld(event.getLevel())) return;
        SeasonRefresh.chunkUnloaded((ServerLevel) event.getLevel(), event.getChunk().getPos().toLong());
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!overworld(event.getLevel())) return;
        SeasonRefresh.unload((ServerLevel) event.getLevel());
        Relight.reset();
        serverLeafless = false;
    }

    @SubscribeEvent
    public static void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) onPlayerEnter(player);
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) onPlayerEnter(player);
    }

    private static void onPlayerEnter(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (overworld(level)) SeasonRefresh.of(level).onPlayerEnter(player);
    }

    @SubscribeEvent
    public static void onLevelTickPre(LevelTickEvent.Pre event) {
        if (!overworld(event.getLevel())) return;
        ServerLevel level = (ServerLevel) event.getLevel();
        SeasonRefresh refresh = SeasonRefresh.of(level);
        if (refresh.hasSeasonChange() || level.getGameTime() % 20 == 0) {
            var season = SeasonHelper.getSeasonState(level).getSubSeason();
            // Some calendar edits (including during join) do not dispatch a standard event.
            refresh.observeSeason(season);
            boolean now = LeaflessState.matches(season, ModConf.S_LEAF_DROP_SUBSEASONS.get());
            LeaflessState.update(now);
            if (now != serverLeafless) {
                serverLeafless = now;
                Relight.flip(level);
                if (ModConf.S_SEASON_MESSAGES.get()) {
                    Component msg = Component.translatable(
                            "msg." + SSMultifixMod.MODID + (now ? ".leaves_fall" : ".leaves_grow"));
                    for (ServerPlayer player : level.players()) player.displayClientMessage(msg, true);
                }
            }
        }
        // Let vanilla broadcast this tick's block updates before asking clients to extract LODs.
        refresh.tick();
    }

    @SubscribeEvent
    public static void onLevelTickPost(LevelTickEvent.Post event) {
        if (!overworld(event.getLevel())) return;
        ServerLevel level = (ServerLevel) event.getLevel();
        Relight.tick(level);
        SeasonRefresh.of(level).flushLodNotify();
    }

    /** GlitchCore dispatches this before sending Serene Seasons' calendar sync packet. */
    static void onSeasonChanged(SeasonChangedEvent.Standard event) {
        if (event.getLevel() instanceof ServerLevel level && overworld(level)) {
            SeasonRefresh.of(level).seasonChanged(event.getPrevSeason(), event.getNewSeason());
        }
    }
}
