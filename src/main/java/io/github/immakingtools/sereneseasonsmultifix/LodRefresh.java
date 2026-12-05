package io.github.immakingtools.sereneseasonsmultifix;

import bl4ckscor3.mod.snowundertrees.Configuration;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.seibel.distanthorizons.common.wrappers.block.AbstractDhTintGetter_neoforge;
import com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper_neoforge;
import com.seibel.distanthorizons.common.wrappers.world.ClientLevelWrapper_neoforge;
import com.seibel.distanthorizons.common.wrappers.world.ServerLevelWrapper_neoforge;
import com.seibel.distanthorizons.core.api.internal.SharedApi;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IClientLevelWrapper;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.fml.ModList;
import sereneseasons.api.season.Season;
import sereneseasons.init.ModConfig;

/** Preview the cached horizon first; feed reconciled real chunks to DH's normal async extraction path. */
public final class LodRefresh {
    private static final boolean SNOW_UNDER_TREES_LOADED = ModList.get().isLoaded("snowundertrees");
    private static final int EXTRACTIONS_PER_TICK = 4;
    private static final LongLinkedOpenHashSet reconciled = new LongLinkedOpenHashSet();
    private static volatile View view;
    private static volatile View liveView;
    private static Object editorDraft;
    private static ClientLevel level;
    private static IClientLevelWrapper wrapper;
    private static long revision;

    private LodRefresh() {}

    public record View(ClientLevel level, Season.SubSeason season, boolean hideLeaves, boolean previewSnow,
                       boolean snowUnderTrees, boolean detailed, Object editorDraft, long revision) {
        View withRevision(long next) {
            return new View(level, season, hideLeaves, previewSnow, snowUnderTrees, detailed, editorDraft, next);
        }
    }

    public interface RenderSection {
        boolean seasonRefreshDue(View season, long now);

        boolean refreshSeason(View season, long now);
    }

    static void levelChanged(ClientLevel next) {
        if (next == level) return;
        view = null;
        liveView = null;
        editorDraft = null;
        reconciled.clear();
        wrapper = null;
        level = next;
    }

    static void updateSeason(Season.SubSeason season, boolean leafless, boolean refreshSeasonalLods, boolean detailed) {
        if (level == null) return;
        // Only clear colour caches; keep the old meshes on screen until their replacements upload.
        AbstractDhTintGetter_neoforge.clear();
        if (wrapper != null) wrapper.clearBlockColorCache();
        // Preview native DH extractions too: offline winter chunks don't change when the generator is disabled.
        View live = new View(level, climateSeason(season), leafless, refreshSeasonalLods,
                refreshSeasonalLods && canopyEnabled(), detailed, null, ++revision);
        liveView = live;
        if (editorDraft == null) view = live;
    }

    private static boolean canopyEnabled() {
        return SNOW_UNDER_TREES_LOADED && Configuration.CONFIG_SPEC.isLoaded()
                && (Configuration.CONFIG.enableBiomeFeature.get() || Configuration.CONFIG.enableWhenSnowing.get());
    }

    private static Season.SubSeason climateSeason(Season.SubSeason season) {
        return ModConfig.seasons.generateSnowAndIce && ModConfig.seasons.isDimensionWhitelisted(level.dimension()) ? season : null;
    }

    private static void updateEditorPreview() {
        Object draft = readEditorDraft(level);
        if (draft == editorDraft) return;
        editorDraft = draft;
        if (draft == null) {
            View live = liveView;
            view = live == null ? new View(level, null, false, false, false, false, null, ++revision)
                    : live.withRevision(++revision);
        } else {
            Season.SubSeason season = editorSeason(draft);
            boolean leafless = ModConf.C_ENABLED.get() && LeaflessState.matches(season, ModConf.S_LEAF_DROP_SUBSEASONS.get());
            // The editor projects the cached data in memory. No chunk updates or detailed neighbor loads.
            view = new View(level, climateSeason(season), leafless, true, canopyEnabled(), false, draft, ++revision);
        }
    }

    // Optional editor hooks. The opaque snapshot is captured once per mesh, never read by generation workers.
    private static Object readEditorDraft(ClientLevel level) { return null; }
    private static Season.SubSeason editorSeason(Object draft) { return null; }

    public static int resolveTint(Object draft, ColorResolver resolver, Biome biome, double x, double z,
                                  Operation<Integer> original) {
        return original.call(resolver, biome, x, z);
    }

    public static View viewFor(IClientLevelWrapper levelWrapper) {
        return inLevel(view, levelWrapper);
    }

    public static boolean isCurrentView(IClientLevelWrapper levelWrapper, View expected) {
        return viewFor(levelWrapper) == expected
                && (expected.editorDraft() == null || readEditorDraft(expected.level()) == expected.editorDraft());
    }

    static View liveViewFor(IClientLevelWrapper levelWrapper) {
        return inLevel(liveView, levelWrapper);
    }

    private static View inLevel(View current, IClientLevelWrapper levelWrapper) {
        return current != null && levelWrapper != null
                && levelWrapper.getWrappedMcObject() == current.level() ? current : null;
    }

    public static int rebuildsPerTick() {
        return ModConf.C_LOD_RELOAD_PER_TICK.get();
    }

    static void reconciledChunks(ClientLevel packetLevel, long[] chunks) {
        if (packetLevel == null || packetLevel.dimension() != Level.OVERWORLD) return;
        if (packetLevel != level) levelChanged(packetLevel);
        for (long key : chunks) reconciled.add(key);
    }

    static void tick() {
        if (level == null) return;
        updateEditorPreview();
        if (wrapper == null) wrapper = ClientLevelWrapper_neoforge.getWrapper(level);
        if (wrapper == null || reconciled.isEmpty() || wrapper.getDhLevel() == null) return;
        if (SharedApi.WORLD_CHUNK_UPDATE_MANAGER.getTotalQueuedCount() >= 64) return;
        int attempts = Math.min(EXTRACTIONS_PER_TICK, reconciled.size());
        for (int i = 0; i < attempts; i++) {
            long key = reconciled.removeFirstLong();
            int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
            var chunk = level.getChunkSource().getChunk(x, z, false);
            if (chunk == null) continue;
            if (SharedApi.isChunkAtChunkPosAlreadyUpdating(wrapper, x, z)) {
                reconciled.add(key);
            } else {
                SharedApi.INSTANCE.applyChunkUpdate(new ChunkWrapper_neoforge(chunk, wrapper), wrapper, false);
            }
        }
    }

    static void flushIntegratedUpdates(ServerLevel level, LongLinkedOpenHashSet pending) {
        // DH's integrated update manager rejects client wrappers, even though both
        // wrappers refer to the same provider. Extract the authoritative server chunk.
        var serverWrapper = ServerLevelWrapper_neoforge.getWrapper(level);
        var manager = SharedApi.WORLD_CHUNK_UPDATE_MANAGER;
        if (serverWrapper.getDhLevel() == null || manager.getByLevelWrapper(serverWrapper) == null) return;
        int attempts = Math.min(pending.size(), Math.min(EXTRACTIONS_PER_TICK, 64 - manager.getTotalQueuedCount()));
        for (int i = 0; i < attempts; i++) {
            long key = pending.removeFirstLong();
            int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
            var chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk == null) continue;
            if (SharedApi.isChunkAtChunkPosAlreadyUpdating(serverWrapper, x, z)) {
                pending.add(key);
            } else {
                SharedApi.INSTANCE.applyChunkUpdate(new ChunkWrapper_neoforge(chunk, serverWrapper), serverWrapper, true);
            }
        }
    }
}
