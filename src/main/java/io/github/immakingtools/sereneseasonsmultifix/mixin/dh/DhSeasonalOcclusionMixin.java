package io.github.immakingtools.sereneseasonsmultifix.mixin.dh;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.seibel.distanthorizons.core.wrapperInterfaces.block.IBlockStateWrapper;
import io.github.immakingtools.sereneseasonsmultifix.LeafRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.dataObjects.transformers.FullDataOcclusionCuller", remap = false)
abstract class DhSeasonalOcclusionMixin {
    // VISUALLY_EQUAL folds an enclosed run into the run above. Seasonal cover cannot
    // permanently occlude its support: thawing or hiding it will expose that material.
    // This is the storage culler only, not renderer opacity or Minecraft lighting.
    @WrapOperation(method = "isTranslucent", at = @At(value = "INVOKE", target =
            "Lcom/seibel/distanthorizons/core/wrapperInterfaces/block/IBlockStateWrapper;getOpacity()I"))
    private static int serenesm$storageOpacity(IBlockStateWrapper wrapper, Operation<Integer> original) {
        int opacity = original.call(wrapper);
        if (opacity >= 16 && wrapper.getWrappedMcObject() instanceof BlockState state
                && (state.getBlock() instanceof SnowLayerBlock || state.is(Blocks.ICE) || LeafRules.isDeciduousLeaf(state))) return 0;
        return opacity;
    }
}
