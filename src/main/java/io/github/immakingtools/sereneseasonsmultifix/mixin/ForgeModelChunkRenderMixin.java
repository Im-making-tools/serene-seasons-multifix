package io.github.immakingtools.sereneseasonsmultifix.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.lighting.LightPipelineAwareModelBlockRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import io.github.immakingtools.sereneseasonsmultifix.VisualRules;

/**
 * Cancels tesselation of blocks hidden by the season (snow layers and attached
 * blocks on top of hidden leaves, whose render shape cannot change).
 * NeoForge installs LightPipelineAwareModelBlockRenderer as the active block
 * renderer for chunk + entity-block rendering.
 */
@Mixin(LightPipelineAwareModelBlockRenderer.class)
public abstract class ForgeModelChunkRenderMixin {

    @Inject(method = {"tesselateWithAO", "tesselateWithoutAO"}, at = @At("HEAD"), cancellable = true)
    private void ssmf$hide(BlockAndTintGetter level, BakedModel model, BlockState state, BlockPos pos,
                           PoseStack poseStack, VertexConsumer consumer, boolean checkSides, RandomSource random,
                           long seed, int packedOverlay, ModelData modelData, RenderType renderType, CallbackInfo ci) {
        if (VisualRules.shouldHideClient(level, pos, state)) {
            ci.cancel();
        }
    }
}
