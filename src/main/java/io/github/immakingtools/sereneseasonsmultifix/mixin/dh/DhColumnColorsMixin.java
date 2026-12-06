package io.github.immakingtools.sereneseasonsmultifix.mixin.dh;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import com.seibel.distanthorizons.api.interfaces.render.renderDef.AbstractDhApiRenderDefinition;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.dataObjects.render.ColumnRenderSource;
import com.seibel.distanthorizons.core.wrapperInterfaces.block.IBlockStateWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IClientLevelWrapper;
import io.github.immakingtools.sereneseasonsmultifix.LodColumnSeason;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.dataObjects.transformers.FullDataToRenderDataTransformer", remap = false)
abstract class DhColumnColorsMixin {
    @WrapMethod(method = "transformFullDataToRenderSource")
    private static ColumnRenderSource serenesm$captureSeason(FullDataSourceV2 source, IClientLevelWrapper level,
                                                            AbstractDhApiRenderDefinition renderer,
                                                            Operation<ColumnRenderSource> original) {
        if (source == null || level == null) return original.call(source, level, renderer);
        LodColumnSeason column = LodColumnSeason.current();
        try {
            column.beginTile(source, level);
            return original.call(source, level, renderer);
        } finally {
            column.endTile();
        }
    }

    @ModifyVariable(method = "updateOrReplaceRenderDataViewColumnWithFullDataColumn",
            at = @At("HEAD"), argsOnly = true, index = 6)
    private static LongArrayList serenesm$prepareColumn(LongArrayList full, IClientLevelWrapper level,
                                                       AbstractDhApiRenderDefinition renderer,
                                                       FullDataSourceV2 source, int x, int z) {
        // DH uses a zero sentinel for absent columns, including unused neighbor interiors.
        // It must not be interpreted as palette ID 0.
        if (full != null && full.size() == 1 && full.getLong(0) == 0L) return null;
        return LodColumnSeason.current().prepareColumn(full, level, source, x, z);
    }

    @ModifyExpressionValue(method = "setRenderColumnView", at = @At(value = "INVOKE", target =
            "Lcom/seibel/distanthorizons/core/dataObjects/fullData/FullDataPointIdMap;getBlockStateWrapper(I)Lcom/seibel/distanthorizons/core/wrapperInterfaces/block/IBlockStateWrapper;"))
    private static IBlockStateWrapper serenesm$projectSeason(IBlockStateWrapper wrapper, @Local(index = 27) long packed,
                                                             @Local(index = 26) int run) {
        return LodColumnSeason.current().project(wrapper, packed, run);
    }

    @ModifyExpressionValue(method = "setRenderColumnView", at = @At(value = "INVOKE", target =
            "Lcom/seibel/distanthorizons/core/wrapperInterfaces/block/IBlockStateWrapper;isIceBlock()Z"))
    private static boolean serenesm$keepWaterUnderCap(boolean ice, @Local(index = 26) int run) {
        return ice && !LodColumnSeason.current().underIceCap(run);
    }

    @Inject(method = "setRenderColumnView", at = @At(value = "FIELD", ordinal = 0, target =
            "Lcom/seibel/distanthorizons/core/dataObjects/transformers/FullDataToRenderDataTransformer;BROKEN_POS_SET:Lit/unimi/dsi/fastutil/longs/LongOpenHashSet;"))
    private static void serenesm$invalidPalette(CallbackInfo ci) {
        LodColumnSeason.current().invalidPalette();
    }

    @ModifyExpressionValue(method = "applyTopBlockData", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lcom/seibel/distanthorizons/core/dataObjects/fullData/FullDataPointIdMap;getBlockStateWrapper(I)Lcom/seibel/distanthorizons/core/wrapperInterfaces/block/IBlockStateWrapper;"))
    private static IBlockStateWrapper serenesm$projectTopBlock(IBlockStateWrapper wrapper, @Local(index = 16) int run) {
        return LodColumnSeason.current().texture(wrapper, run);
    }
}
