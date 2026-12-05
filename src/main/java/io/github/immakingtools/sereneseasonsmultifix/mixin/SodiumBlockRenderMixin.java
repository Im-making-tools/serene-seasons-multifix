package io.github.immakingtools.sereneseasonsmultifix.mixin;

import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import io.github.immakingtools.sereneseasonsmultifix.VisualRules;

/**
 * Sodium (net.caffeinemc, 0.8.x) render hook: skips model emission for blocks
 * hidden by the season. Leaves themselves are already INVISIBLE shapes; this
 * covers snow layers and attached blocks on top of hidden leaves.
 * BlockRenderer holds no level field; the active view (LevelSlice, a
 * BlockAndTintGetter) arrives via prepare(), so we capture it there.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer")
public abstract class SodiumBlockRenderMixin {

    @Unique
    private BlockAndTintGetter ssmf$level;

    @Inject(method = "prepare(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildBuffers;"
            + "Lnet/caffeinemc/mods/sodium/client/world/LevelSlice;"
            + "Lnet/caffeinemc/mods/sodium/client/render/chunk/translucent_sorting/TranslucentGeometryCollector;)V",
            at = @At("HEAD"))
    private void ssmf$prepare(net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildBuffers buffers,
                              net.caffeinemc.mods.sodium.client.world.LevelSlice slice,
                              net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.TranslucentGeometryCollector collector,
                              CallbackInfo ci) {
        this.ssmf$level = slice;
    }

    @Inject(method = "renderModel(Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;)V",
            at = @At("HEAD"), cancellable = true)
    private void ssmf$hide(BakedModel model, BlockState state, BlockPos pos, BlockPos origin, CallbackInfo ci) {
        BlockAndTintGetter level = this.ssmf$level;
        if (level != null && VisualRules.shouldHideClient(level, pos, state)) {
            ci.cancel();
        }
    }
}
