package io.github.immakingtools.sereneseasonsmultifix.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import io.github.immakingtools.sereneseasonsmultifix.LeafRules;

/**
 * Season leaf rules that must apply on both sides: collision pass-through and
 * light-blocking removal for blocks hidden by the leafless season.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateSeasonRulesMixin {

    @org.spongepowered.asm.mixin.Unique
    private BlockState ssmfSelf() {
        return (BlockState) (BlockBehaviour.BlockStateBase) (Object) this;
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void ssmf$collision(BlockGetter level, BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext context,
                                CallbackInfoReturnable<VoxelShape> cir) {
        if (LeafRules.passThrough(level, pos, ssmfSelf())) {
            cir.setReturnValue(Shapes.empty());
        }
    }

    @Inject(method = "getLightBlock(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)I",
            at = @At("HEAD"), cancellable = true)
    private void ssmf$lightBlock(BlockGetter level, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        if (LeafRules.lightBlockingRemoved(level, pos, ssmfSelf())) {
            cir.setReturnValue(0);
        }
    }

    @Inject(method = "propagatesSkylightDown(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Z",
            at = @At("HEAD"), cancellable = true)
    private void ssmf$skylight(BlockGetter level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (LeafRules.lightBlockingRemoved(level, pos, ssmfSelf())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "getShadeBrightness(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)F",
            at = @At("HEAD"), cancellable = true)
    private void ssmf$shade(BlockGetter level, BlockPos pos, CallbackInfoReturnable<Float> cir) {
        if (LeafRules.lightBlockingRemoved(level, pos, ssmfSelf())) {
            cir.setReturnValue(1.0F);
        }
    }

    @Inject(method = "getOcclusionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void ssmf$occlusion(BlockGetter level, BlockPos pos, CallbackInfoReturnable<VoxelShape> cir) {
        if (LeafRules.lightBlockingRemoved(level, pos, ssmfSelf())) {
            cir.setReturnValue(Shapes.empty());
        }
    }

    @Inject(method = "isSolidRender(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Z",
            at = @At("HEAD"), cancellable = true)
    private void ssmf$solidRender(BlockGetter level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (LeafRules.lightBlockingRemoved(level, pos, ssmfSelf())) {
            cir.setReturnValue(false);
        }
    }
}
