package io.github.immakingtools.sereneseasonsmultifix;

import it.unimi.dsi.fastutil.longs.Long2LongLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.fml.ModList;
import sereneseasons.api.season.Season;
import sereneseasons.api.season.SeasonHelper;
import sereneseasons.init.ModConfig;
import sereneseasons.season.SeasonHooks;

import java.util.List;
import java.util.Map;

/** Server-thread reconciliation and post-vanilla LOD notifications for the current overworld. */
public final class SeasonRefresh {
    private static final boolean DH_LOADED = ModList.get().isLoaded("distanthorizons");
    private static final boolean ISR_LOADED = ModList.get().isLoaded("immersive_snow_reloaded");
    private static final boolean SRM_LOADED = ModList.get().isLoaded("snowrealmagic");
    private static final int RETRY_DELAY = 20;
    private static final int CANOPY_DEPTH = 16;
    private static final long NO_ISR_SAMPLE = -1;
    private static final BlockState SNOW = Blocks.SNOW.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private static SeasonRefresh current;

    private final ServerLevel level;
    private final ChunkMap chunkMap;
    private final LongLinkedOpenHashSet resident = new LongLinkedOpenHashSet();
    private final LongOpenHashSet reconciledForSend = new LongOpenHashSet();
    private final LongOpenHashSet snowApplied = new LongOpenHashSet();
    private final LongLinkedOpenHashSet firstSends = new LongLinkedOpenHashSet();
    private final LongLinkedOpenHashSet priority = new LongLinkedOpenHashSet();
    private final LongLinkedOpenHashSet loads = new LongLinkedOpenHashSet();
    private final Long2LongLinkedOpenHashMap deferred = new Long2LongLinkedOpenHashMap();
    private final LongLinkedOpenHashSet notify = new LongLinkedOpenHashSet();
    private final LongLinkedOpenHashSet isrNotify = new LongLinkedOpenHashSet();
    private final LongArrayList tracked = new LongArrayList();
    private final BlockPos.MutableBlockPos surface = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
    private Season.SubSeason observedSeason;
    private Season.SubSeason pendingPrevious;
    private Season.SubSeason pendingSeason;
    private long tick;
    private long temperatureTick;
    private Season.SubSeason temperatureSeason;

    private SeasonRefresh(ServerLevel level) {
        this.level = level;
        chunkMap = level.getChunkSource().chunkMap;
    }

    static SeasonRefresh of(ServerLevel level) {
        if (current == null || current.level != level) current = new SeasonRefresh(level);
        return current;
    }

    static void unload(ServerLevel level) {
        if (current != null && current.level == level) current = null;
    }

    static void chunkUnloaded(ServerLevel level, long key) {
        if (current != null && current.level == level) current.onChunkUnload(key);
    }

    private static boolean active() {
        return ModConf.S_ENABLED.get() && ModConf.S_CHUNK_REFRESH.get();
    }

    private static boolean isrOwnsWrites() {
        return ISR_LOADED && !ModConf.S_TAKEOVER_ISR.get();
    }

    public static boolean takesOverIsr(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD && active() && ModConf.S_TAKEOVER_ISR.get();
    }

    public static SeasonRefresh forChunkSend(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD || !active() || isrOwnsWrites()) return null;
        SeasonRefresh refresh = of(level);
        // A command can change the calendar after LevelTick.Pre, before packets are built.
        refresh.observeSeason(SeasonHelper.getSeasonState(level).getSubSeason());
        return refresh;
    }

    public boolean readyToSend(long key) {
        if (reconciledForSend.contains(key)) return true;
        if (firstSends.add(key)) {
            priority.remove(key);
            loads.remove(key);
            deferred.remove(key);
        }
        return false;
    }

    void onChunkLoad(long key) {
        resident.add(key);
        if (active() && !isrOwnsWrites() && !firstSends.contains(key)
                && !priority.contains(key) && !deferred.containsKey(key)) {
            // The load event can fire before the chunk can be read or written safely.
            loads.add(key);
        }
    }

    private void onChunkUnload(long key) {
        resident.remove(key);
        reconciledForSend.remove(key);
        firstSends.remove(key);
        priority.remove(key);
        loads.remove(key);
        deferred.remove(key);
        notify.remove(key);
        isrNotify.remove(key);
    }

    void onPlayerEnter(ServerPlayer player) {
        observeSeason(SeasonHelper.getSeasonState(level).getSubSeason());
        if (active() && !isrOwnsWrites()) sweep(List.of(player), false);
    }

    boolean hasSeasonChange() {
        return pendingSeason != null;
    }

    void observeSeason(Season.SubSeason season) {
        if (observedSeason == null) {
            observedSeason = season;
        } else if (season != observedSeason) {
            seasonChanged(observedSeason, season);
        }
    }

    void seasonChanged(Season.SubSeason previous, Season.SubSeason season) {
        if (previous == season) return;
        observedSeason = season;
        reconciledForSend.clear();
        snowApplied.clear();
        temperatureTick = -1;
        if (pendingSeason == null) pendingPrevious = previous;
        pendingSeason = season;
    }

    private void sweep(List<ServerPlayer> players, boolean seasonChange) {
        if (players.isEmpty()) return;
        if (seasonChange) {
            // Prioritize the latest season around the current player positions.
            loads.addAll(priority);
            priority.clear();
        }
        var playerList = level.getServer().getPlayerList();
        int radius = Math.max(ModConf.S_REFRESH_RADIUS.get(),
                Math.max(playerList.getViewDistance(), playerList.getSimulationDistance() + 3));

        // Chebyshev rings, interleaved across players: no player gets a whole sweep
        // before another player's own chunk. Overlapping rings share one queue entry.
        for (int d = 0; d <= radius; d++) {
            for (ServerPlayer player : players) {
                ChunkPos center = player.chunkPosition();
                if (d == 0) {
                    addSweepChunk(center.x, center.z);
                    continue;
                }
                for (int dx = -d; dx <= d; dx++) {
                    addSweepChunk(center.x + dx, center.z - d);
                    addSweepChunk(center.x + dx, center.z + d);
                }
                for (int dz = -d + 1; dz < d; dz++) {
                    addSweepChunk(center.x - d, center.z + dz);
                    addSweepChunk(center.x + d, center.z + dz);
                }
            }
        }
    }

    private void addSweepChunk(int x, int z) {
        long key = ChunkPos.asLong(x, z);
        if (!resident.contains(key)) {
            if (level.getChunkSource().getChunkNow(x, z) == null) return;
            resident.add(key);
        }
        if (!firstSends.contains(key) && priority.add(key)) {
            loads.remove(key);
            deferred.remove(key);
        }
    }

    void tick() {
        tick++;
        Season.SubSeason previous = pendingPrevious;
        Season.SubSeason change = pendingSeason;
        pendingPrevious = pendingSeason = null;
        boolean enabled = active();
        boolean isrOwns = isrOwnsWrites();
        if (change != null) {
            if (enabled && !isrOwns) sweep(level.players(), true);
            YamdBridge.log("season_change", Map.of(
                    "season", change.name(),
                    "prev", String.valueOf(previous),
                    "queued", priority.size() + loads.size() + deferred.size()));
        }

        notify.addAll(isrNotify);
        isrNotify.clear();
        if (!enabled || isrOwns) {
            reconciledForSend.clear();
            firstSends.clear();
            priority.clear();
            loads.clear();
            deferred.clear();
            return;
        }

        int budget = ModConf.S_REFRESH_CHUNKS_PER_TICK.get();
        budget -= drainFirstSends(budget);
        // No blocked chunk spends the reconcile budget. Deferred probes are separately
        // bounded and cool down after each failure; they cannot hot-loop at a view edge.
        if (change == null) budget -= retry(Math.max(1, budget / 4), budget * 4);
        budget -= drain(priority, budget, budget * 8);
        budget -= drain(loads, budget, budget * 8);
        if (change == null) budget -= retry(budget, budget * 4);
        checkDrift(Math.min(budget, ModConf.S_DRIFT_PER_TICK.get()));
    }

    private int drainFirstSends(int budget) {
        int done = 0;
        int probes = Math.min(firstSends.size(), budget * 8);
        while (done < budget && probes-- > 0) {
            long key = firstSends.removeFirstLong();
            LevelChunk chunk = readyChunk(key);
            if (chunk == null) {
                // Pending packets do not grant us tickets. Never force a chunk or its neighbours to load.
                firstSends.add(key);
            } else {
                refresh(chunk, key);
                resident.addAndMoveToLast(key);
                done++;
            }
        }
        return done;
    }

    private int drain(LongLinkedOpenHashSet queue, int budget, int probes) {
        int done = 0;
        while (done < budget && probes-- > 0 && !queue.isEmpty()) {
            if (tryRefresh(queue.removeFirstLong())) done++;
        }
        return done;
    }

    private int retry(int budget, int probes) {
        int done = 0;
        while (done < budget && probes-- > 0 && !deferred.isEmpty()) {
            long key = deferred.firstLongKey();
            if (deferred.get(key) > tick) break;
            deferred.removeFirstLong();
            if (tryRefresh(key)) done++;
        }
        return done;
    }

    private boolean tryRefresh(long key) {
        LevelChunk chunk = readyChunk(key);
        if (chunk == null) {
            deferred.put(key, tick + RETRY_DELAY);
            return false;
        }
        refresh(chunk, key);
        resident.addAndMoveToLast(key);
        return true;
    }

    private void checkDrift(int budget) {
        if (budget == 0 || level.players().isEmpty()) return;
        int probes = Math.min(resident.size(), budget * 8);
        while (budget > 0 && probes-- > 0) {
            long key = resident.removeFirstLong();
            resident.add(key);
            if (firstSends.contains(key) || priority.contains(key) || loads.contains(key) || deferred.containsKey(key)) continue;
            LevelChunk chunk = readyChunk(key);
            if (chunk != null) {
                refresh(chunk, key);
                budget--;
            }
        }
    }

    private LevelChunk readyChunk(long key) {
        ChunkHolder holder = chunkMap.getVisibleChunkIfPresent(key);
        LevelChunk chunk = holder == null ? null : holder.getTickingChunk();
        if (chunk == null) return null;
        // Writes and biome/shape lookups can cross a border. Only touch ticking
        // centers with a FULL 3x3; none of these readiness checks requests a chunk.
        var chunks = level.getChunkSource();
        int x = chunk.getPos().x, z = chunk.getPos().z;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if ((dx != 0 || dz != 0) && chunks.getChunkNow(x + dx, z + dz) == null) return null;
            }
        }
        return chunk;
    }

    private void refresh(LevelChunk chunk, long key) {
        if (temperatureTick != tick) {
            temperatureTick = tick;
            temperatureSeason = ModConfig.seasons.isDimensionWhitelisted(level.dimension())
                    ? SeasonHelper.getSeasonState(level).getSubSeason() : null;
        }
        boolean changed = false;
        boolean allowDrySnow = snowApplied.add(key);
        ChunkPos pos = chunk.getPos();
        for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
            for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                int motion = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1;
                int ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1;
                changed |= reconcileColumn(chunk, surface.set(x, motion, z), below.set(x, motion - 1, z), ground == motion, allowDrySnow);
                if (ground != motion) {
                    changed |= reconcileColumn(chunk, surface.set(x, ground, z), below.set(x, ground - 1, z), true, allowDrySnow);
                }
            }
        }
        reconciledForSend.add(key);
        if (changed && ModConf.S_LOD_ON_SNOW_CHANGE.get()) notify.add(key);
    }

    private boolean reconcileColumn(LevelChunk chunk, BlockPos.MutableBlockPos top, BlockPos.MutableBlockPos below,
                                    boolean searchBelowCanopy, boolean allowDrySnow) {
        if (level.isOutsideBuildHeight(top) || level.isOutsideBuildHeight(below)) return false;
        BlockState state = chunk.getBlockState(top);
        BlockState support = chunk.getBlockState(below);
        if (state.is(LeafRules.SNOW_BLACKLIST) || support.is(LeafRules.SNOW_BLACKLIST)) return false;

        boolean changed = false;
        if (support.is(BlockTags.LEAVES)) {
            // Vanilla leaves are excluded from the no-leaves heightmap; some modded
            // tagged leaves are not. In either case, never place snow in/on leaves.
            if (state.is(Blocks.SNOW)) changed = level.setBlock(top, AIR, Block.UPDATE_ALL, 1);
            if (!searchBelowCanopy) return changed;
            int limit = Math.max(level.getMinBuildHeight(), below.getY() - CANOPY_DEPTH);
            do {
                if (below.getY() == limit) return changed;
                below.setY(below.getY() - 1);
                support = chunk.getBlockState(below);
                if (support.is(LeafRules.SNOW_BLACKLIST)) return changed;
            } while (support.is(BlockTags.LEAVES) || support.isAir() || support.is(Blocks.SNOW));
            top.setY(below.getY() + 1);
            state = chunk.getBlockState(top);
        }

        if (state.is(BlockTags.LEAVES) || state.is(LeafRules.SNOW_BLACKLIST)) return changed;
        var biome = level.getBiome(top);
        int light = level.getBrightness(LightLayer.BLOCK, top);
        if (light > 11 || !isCold(biome, top)) {
            if (state.is(Blocks.SNOW)) changed |= level.setBlock(top, AIR, Block.UPDATE_ALL, 1);
            else if (SRM_LOADED && SrmBridge.canMelt(state)) changed |= SrmBridge.melt(level, top, state);
            if (support.is(Blocks.ICE)) {
                var melted = IceBlock.meltsInto();
                if (level.setBlock(below, melted, Block.UPDATE_ALL, 1)) {
                    level.neighborChanged(below, melted.getBlock(), below);
                    changed = true;
                }
            } else if (support.is(Blocks.SNOW)) {
                changed |= level.setBlock(below, AIR, Block.UPDATE_ALL, 1);
            } else if (SRM_LOADED && SrmBridge.canMelt(support)) {
                changed |= SrmBridge.melt(level, below, support);
            }
            return changed;
        }

        if (state.isAir() && support.is(Blocks.WATER) && support.getFluidState().isSource()
                && level.getBrightness(LightLayer.BLOCK, below) < 10
                && isCold(level.getBiome(below), below)) {
            return changed | level.setBlock(below, Blocks.ICE.defaultBlockState(), Block.UPDATE_ALL, 1);
        }
        if (light >= 10 || !(allowDrySnow && biome.value().hasPrecipitation() || snowing(biome, top))) return changed;
        if (state.isAir() && SNOW.canSurvive(level, top)) {
            return changed | level.setBlock(top, SNOW, Block.UPDATE_ALL, 1);
        }
        if (SRM_LOADED && !state.is(Blocks.SNOW)) {
            if (!state.isAir() && !SrmBridge.canMelt(state) && SrmBridge.canContain(state)) {
                changed |= SrmBridge.replaceBlock(level, top, state);
            } else if (!support.is(Blocks.SNOW) && !SrmBridge.canMelt(support) && SrmBridge.canContain(support)) {
                changed |= SrmBridge.replaceBlock(level, below, support);
            }
        }
        return changed;
    }

    private boolean snowing(Holder<Biome> biome, BlockPos pos) {
        return level.isRaining() && isCold(biome, pos);
    }

    private boolean isCold(Holder<Biome> biome, BlockPos pos) {
        // Reuse this tick's season instead of allocating SeasonTime for every column.
        return temperatureSeason == null ? biome.value().coldEnoughToSnow(pos)
                : SeasonHooks.getBiomeTemperatureInSeason(temperatureSeason, biome, pos) < 0.15F;
    }

    /** Called around ISR's actual reconcile only when ISR owns the writes. */
    public static long beforeIsrRefresh(ServerLevel level, ChunkPos pos) {
        if (level.dimension() != Level.OVERWORLD || !active() || !ModConf.S_LOD_ON_SNOW_CHANGE.get()) {
            return NO_ISR_SAMPLE;
        }
        SeasonRefresh refresh = of(level);
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
        return chunk == null ? NO_ISR_SAMPLE : refresh.surfaceSignature(chunk);
    }

    public static void afterIsrRefresh(ServerLevel level, ChunkPos pos, long before) {
        if (before == NO_ISR_SAMPLE) return;
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
        SeasonRefresh refresh = of(level);
        long key = pos.toLong();
        if (chunk != null && before != refresh.surfaceSignature(chunk)) {
            refresh.isrNotify.add(key);
        }
    }

    private long surfaceSignature(LevelChunk chunk) {
        long hash = 0xcbf29ce484222325L;
        ChunkPos pos = chunk.getPos();
        for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
            for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                int motion = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                int ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                hash = mixSurface(hash, chunk, surface.set(x, motion, z));
                hash = mixSurface(hash, chunk, surface.set(x, motion + 1, z));
                if (ground != motion) {
                    hash = mixSurface(hash, chunk, surface.set(x, ground, z));
                    hash = mixSurface(hash, chunk, surface.set(x, ground + 1, z));
                }
            }
        }
        return hash & Long.MAX_VALUE;
    }

    private static long mixSurface(long hash, LevelChunk chunk, BlockPos pos) {
        BlockState state = chunk.getBlockState(pos);
        long value = state.is(Blocks.SNOW) || state.is(Blocks.ICE) || (SRM_LOADED && SrmBridge.canMelt(state))
                ? ((long) pos.getY() << 32) | Block.getId(state) : 0;
        return (hash ^ value) * 0x100000001b3L;
    }

    void flushLodNotify() {
        if (notify.isEmpty()) return;
        if (active() && ModConf.S_LOD_ON_SNOW_CHANGE.get()) {
            if (level.getServer().isSingleplayer()) {
                if (DH_LOADED) LodRefresh.flushIntegratedUpdates(level, notify);
                else notify.clear();
                return;
            }
            for (ServerPlayer player : level.players()) {
                tracked.clear();
                for (var it = notify.iterator(); it.hasNext();) {
                    long key = it.nextLong();
                    if (player.getChunkTrackingView().contains(ChunkPos.getX(key), ChunkPos.getZ(key))
                            && !player.connection.chunkSender.isPending(key)) {
                        tracked.add(key);
                    }
                }
                if (!tracked.isEmpty()) player.connection.send(new LodChunksPayload(tracked.toLongArray()));
            }
        }
        notify.clear();
    }
}
