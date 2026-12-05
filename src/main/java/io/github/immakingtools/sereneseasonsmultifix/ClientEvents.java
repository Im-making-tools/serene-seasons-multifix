package io.github.immakingtools.sereneseasonsmultifix;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

import sereneseasons.api.season.Season;
import sereneseasons.api.season.SeasonHelper;

@EventBusSubscriber(modid = SSMultifixMod.MODID, value = Dist.CLIENT)
public final class ClientEvents {

    private static final boolean DH_LOADED = ModList.get().isLoaded("distanthorizons");
    private static ClientLevel lastLevel;
    private static volatile boolean hideLeaves;
    private static int tickCounter;
    private static Season.SubSeason lastSubSeason;
    private static boolean refreshSeasonalLods;
    private static boolean detailedLods;

    private ClientEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level != null && level.dimension() != Level.OVERWORLD) level = null;
        if (level != lastLevel) {
            lastLevel = level;
            lastSubSeason = null;
            refreshSeasonalLods = false;
            hideLeaves = false;
            tickCounter = 0;
            if (DH_LOADED) LodRefresh.levelChanged(level);
        }
        if (level == null) return;

        if (tickCounter++ % 10 == 0) {
            Season.SubSeason sub = SeasonHelper.getSeasonState(level).getSubSeason();
            boolean hide = ModConf.C_ENABLED.get() && LeaflessState.matches(sub, ModConf.S_LEAF_DROP_SUBSEASONS.get());
            boolean leavesChanged = hideLeaves != hide;
            boolean refresh = DH_LOADED && ModConf.C_LOD_ON_SEASON_CHANGE.get();
            boolean detailed = refresh && ModConf.C_LOD_SURFACE_DETAIL.get() == ModConf.SurfaceDetail.DETAILED;
            if (DH_LOADED && (leavesChanged || refresh != refreshSeasonalLods || detailed != detailedLods
                    || (refresh && sub != lastSubSeason))) {
                LodRefresh.updateSeason(sub, hide, refresh, detailed);
            }
            lastSubSeason = sub;
            refreshSeasonalLods = refresh;
            detailedLods = detailed;
            if (leavesChanged) {
                hideLeaves = hide;
                minecraft.levelRenderer.allChanged();
            }
        }

        if (DH_LOADED) LodRefresh.tick();
    }

    static void onLodChunks(ClientLevel level, long[] keys) {
        if (DH_LOADED) LodRefresh.reconciledChunks(level, keys);
    }

    public static boolean hidesLeaves() {
        return hideLeaves;
    }

    @SubscribeEvent
    public static void onBlockOutline(RenderHighlightEvent.Block event) {
        if (!ModConf.C_ENABLED.get() || !ModConf.C_REMOVE_BLOCK_OUTLINE.get()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        BlockHitResult target = event.getTarget();
        if (VisualRules.shouldHideClient(level, target.getBlockPos(), level.getBlockState(target.getBlockPos()))) {
            event.setCanceled(true);
        }
    }
}
