package io.github.immakingtools.sereneseasonsmultifix.mixin.dh;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.seibel.distanthorizons.core.dataObjects.BlockBiomeWrapperPair;
import io.github.immakingtools.sereneseasonsmultifix.LodColumnSeason;
import io.github.immakingtools.sereneseasonsmultifix.LodRefresh;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.concurrent.ConcurrentHashMap;

/** Isolate preview biome samples without bypassing DH's model, blending, or Turbo's plant tint. */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.common.wrappers.block.AbstractDhTintGetter_neoforge", remap = false)
abstract class DhTintGetterMixin {
    @ModifyExpressionValue(method = "tryGetClientBiomeColor", at = @At(value = "FIELD", target =
            "Lcom/seibel/distanthorizons/common/wrappers/block/AbstractDhTintGetter_neoforge;COLOR_BY_BLOCK_BIOME_PAIR:Ljava/util/concurrent/ConcurrentHashMap;"))
    private ConcurrentHashMap<BlockBiomeWrapperPair, Integer> serenesm$useMeshCache(ConcurrentHashMap<BlockBiomeWrapperPair, Integer> live) {
        return LodColumnSeason.tintCache(live);
    }

    @WrapOperation(method = "tryGetClientBiomeColor", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/ColorResolver;getColor(Lnet/minecraft/world/level/biome/Biome;DD)I"))
    private int serenesm$resolveRenderTint(ColorResolver resolver, Biome biome, double x, double z, Operation<Integer> original) {
        return LodRefresh.resolveTint(LodColumnSeason.editorDraft(), resolver, biome, x, z, original);
    }
}
