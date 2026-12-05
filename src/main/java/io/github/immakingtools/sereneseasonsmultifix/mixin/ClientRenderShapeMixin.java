package io.github.immakingtools.sereneseasonsmultifix.mixin;

import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import io.github.immakingtools.sereneseasonsmultifix.VisualRules;

/**
 * Hides deciduous leaves from all chunk renderers (vanilla, NeoForge and Sodium
 * all skip INVISIBLE render shapes). Snow/attached blocks on hidden leaves are
 * handled by the renderer cancels, since their own shape cannot change.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class ClientRenderShapeMixin {

    @Inject(method = "getRenderShape()Lnet/minecraft/world/level/block/RenderShape;",
            at = @At("HEAD"), cancellable = true)
    private void ssmf$renderShape(CallbackInfoReturnable<RenderShape> cir) {
        if (VisualRules.hidesLeaf((BlockState) (Object) this)) {
            cir.setReturnValue(RenderShape.INVISIBLE);
        }
    }
}
