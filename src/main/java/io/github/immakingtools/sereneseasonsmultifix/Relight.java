package io.github.immakingtools.sereneseasonsmultifix;

import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayDeque;
import java.util.HashSet;

/**
 * Forces a light re-scan of chunks whose blocks change light behaviour when the
 * season flips (hidden leaves stop attenuating light). Spread over ticks.
 */
public final class Relight {

    private static final ArrayDeque<Long> queue = new ArrayDeque<>();
    private static final HashSet<Long> pending = new HashSet<>();
    private static final byte NONE = 1, LEAF = 2, ATTACHMENT = 3;
    private static final Reference2ByteOpenHashMap<BlockState> targets = new Reference2ByteOpenHashMap<>();
    private static final BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();

    private Relight() {}

    public static void flip(ServerLevel level) {
        if (!enabled()) return;
        int radius = Math.min(ModConf.S_REFRESH_RADIUS.get(), 16);
        for (ServerPlayer player : level.players()) {
            ChunkPos center = new ChunkPos(player.blockPosition());
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    long key = ChunkPos.asLong(center.x + dx, center.z + dz);
                    if (level.hasChunk(center.x + dx, center.z + dz) && pending.add(key)) queue.add(key);
                }
            }
        }
    }

    private static boolean enabled() {
        return ModConf.S_ENABLED.get() && ModConf.S_FORCE_RELIGHT.get() && ModConf.S_REMOVE_LIGHT_BLOCKING.get();
    }

    public static void tick(ServerLevel level) {
        if (queue.isEmpty()) return;
        if (!enabled()) {
            reset();
            return;
        }
        int budget = Math.min(ModConf.S_REFRESH_CHUNKS_PER_TICK.get(), 4);
        while (!queue.isEmpty() && budget-- > 0) {
            long key = queue.poll();
            pending.remove(key);
            ChunkPos pos = new ChunkPos(key);
            ChunkAccess chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) continue;
            relight(level, chunk);
        }
        targets.clear();
    }

    private static void relight(ServerLevel level, ChunkAccess chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        int baseX = chunk.getPos().getMinBlockX(), baseZ = chunk.getPos().getMinBlockZ();
        int minY = level.getMinBuildHeight();
        var light = level.getLightEngine();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section.hasOnlyAir() || !section.maybeHas(Relight::containsTarget)) continue;
            int baseY = chunk.getSectionYFromSectionIndex(i) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        byte target = target(section.getBlockState(x, y, z));
                        if (target == NONE) continue;
                        int wx = baseX + x, wy = baseY + y, wz = baseZ + z;
                        if (target == LEAF || (wy > minY
                                && target(chunk.getBlockState(position.set(wx, wy - 1, wz))) == LEAF)) {
                            light.checkBlock(position.set(wx, wy, wz));
                        }
                    }
                }
            }
        }
    }

    private static boolean containsTarget(BlockState state) {
        return target(state) != NONE;
    }

    private static byte target(BlockState state) {
        if (state.isAir()) return NONE;
        byte hit = targets.getByte(state);
        if (hit != 0) return hit;
        byte type = LeafRules.isDeciduousLeaf(state) ? LEAF
                : !state.is(LeafRules.NEVER_HIDE) && LeafRules.canHideAboveLeaf(state) ? ATTACHMENT : NONE;
        targets.put(state, type);
        return type;
    }

    public static void reset() {
        queue.clear();
        pending.clear();
    }
}
