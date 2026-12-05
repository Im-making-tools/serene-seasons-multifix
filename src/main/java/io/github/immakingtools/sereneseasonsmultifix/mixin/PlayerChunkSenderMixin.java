package io.github.immakingtools.sereneseasonsmultifix.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.immakingtools.sereneseasonsmultifix.SeasonRefresh;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.List;

@Mixin(PlayerChunkSender.class)
abstract class PlayerChunkSenderMixin {
    @WrapOperation(method = "sendNextChunks", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/network/PlayerChunkSender;collectChunksToSend(Lnet/minecraft/server/level/ChunkMap;Lnet/minecraft/world/level/ChunkPos;)Ljava/util/List;"))
    private List<LevelChunk> serenesm$waitForSeason(PlayerChunkSender sender, ChunkMap map, ChunkPos center,
                                                  Operation<List<LevelChunk>> original,
                                                  @Local(argsOnly = true) ServerPlayer player) {
        List<LevelChunk> candidates = original.call(sender, map, center);
        if (candidates.isEmpty()) return candidates;
        SeasonRefresh refresh = SeasonRefresh.forChunkSend(player.serverLevel());
        if (refresh == null) return candidates;

        List<LevelChunk> ready = null;
        boolean deferred = false;
        for (int i = 0; i < candidates.size(); i++) {
            LevelChunk chunk = candidates.get(i);
            if (refresh.readyToSend(chunk.getPos().toLong())) {
                if (deferred) {
                    if (ready == null) ready = new ArrayList<>();
                    ready.add(chunk);
                }
            } else {
                // Vanilla just removed these candidates from its pending set. Restore the unsent ones
                // before batching so entity tracking and batch accounting still see them as pending.
                sender.markChunkPendingToSend(chunk);
                if (!deferred && i > 0) ready = new ArrayList<>(candidates.subList(0, i));
                deferred = true;
            }
        }
        return !deferred ? candidates : ready == null ? List.of() : ready;
    }
}
