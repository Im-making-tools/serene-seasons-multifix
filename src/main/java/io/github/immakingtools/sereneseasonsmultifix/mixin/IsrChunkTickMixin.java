package io.github.immakingtools.sereneseasonsmultifix.mixin;

import io.github.immakingtools.sereneseasonsmultifix.SeasonRefresh;
import net.cerealcamera.immersive_snow_reloaded.Logic;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Immersive Snow Reloaded processes queued chunks every world tick and places snow with
 * {@code setBlock}; its guard only checks that the diagonal neighbours are tracked
 * ({@code hasChunk}), but a tracked chunk may still be generating, so a neighbor update at
 * a chunk border enters the blocking {@code ServerChunkCache.getChunk} path and deadlocks
 * the integrated server inside {@code MainThreadExecutor.managedBlock}. With the takeover
 * config enabled, {@link io.github.immakingtools.sereneseasonsmultifix.SeasonRefresh} (which requires a 3x3 of
 * FULL chunks via {@code getChunkNow}) performs the same work safely.
 */
@Pseudo
@Mixin(targets = "net.cerealcamera.immersive_snow_reloaded.ImmersiveSnowReloadedEvents", remap = false)
public final class IsrChunkTickMixin {

    @Inject(method = "onWorldTick", at = @At("HEAD"), cancellable = true)
    private static void serenesm$skipIsrChunkTick(ServerLevel level, CallbackInfo ci) {
        if (SeasonRefresh.takesOverIsr(level)) {
            ci.cancel();
        }
    }

    @Redirect(method = "onWorldTick", at = @At(value = "INVOKE", target =
            "Lnet/cerealcamera/immersive_snow_reloaded/Logic;processChunk(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/ChunkPos;)V"),
            remap = false)
    private static void serenesm$observeIsrChunk(ServerLevel level, ChunkPos pos) {
        long before = SeasonRefresh.beforeIsrRefresh(level, pos);
        Logic.processChunk(level, pos);
        SeasonRefresh.afterIsrRefresh(level, pos, before);
    }
}
