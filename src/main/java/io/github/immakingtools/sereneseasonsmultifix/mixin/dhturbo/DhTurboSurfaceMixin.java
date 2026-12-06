package io.github.immakingtools.sereneseasonsmultifix.mixin.dhturbo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import io.github.immakingtools.sereneseasonsmultifix.DhTurboSeasons;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.pockyl.dhturbo.surface.SurfaceDetail")
public abstract class DhTurboSurfaceMixin {

    @WrapOperation(
            require = 1,
            method = "snowLayerOn",
            at = @At(value = "INVOKE",
                    target = "Lcom/pockyl/dhturbo/world/version/WorldgenApi;coldEnoughToSnow(Lnet/minecraft/world/level/biome/Biome;Lnet/minecraft/core/BlockPos;I)Z",
                    remap = false))
    private static boolean serenesm$seasonalSnow(Biome biome, BlockPos pos, int seaLevel,
                                                 Operation<Boolean> original, @Local(argsOnly = true) Holder<Biome> climate) {
        return DhTurboSeasons.coldHere(climate, pos, false);
    }
}
