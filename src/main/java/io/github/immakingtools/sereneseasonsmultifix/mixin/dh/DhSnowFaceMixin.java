package io.github.immakingtools.sereneseasonsmultifix.mixin.dh;

import com.seibel.distanthorizons.api.enums.rendering.EDhApiBlockMaterial;
import com.seibel.distanthorizons.core.dataObjects.render.bufferBuilding.LodQuadBuilder;
import io.github.immakingtools.sereneseasonsmultifix.LodColumnSeason;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.dataObjects.render.bufferBuilding.ColumnBox", remap = false)
abstract class DhSnowFaceMixin {
    @Redirect(method = "addBoxQuadsToBuilder", at = @At(value = "INVOKE", target =
            "Lcom/seibel/distanthorizons/core/dataObjects/render/bufferBuilding/LodQuadBuilder;addQuadUp(SSSSISBBBS)V"))
    private static void serenesm$snowTop(LodQuadBuilder builder, short x, short y, short z, short width,
                                        int color, short texture, byte material, byte sky, byte block, short topOffset) {
        if (LodColumnSeason.current().snowTop(x, y, z, width)) {
            color = 0xFFE8F0F2;
            material = EDhApiBlockMaterial.SNOW.index;
            texture = 0; // No roof/terrain texture underneath the snow color.
        }
        builder.addQuadUp(x, y, z, width, color, texture, material, sky, block, topOffset);
    }
}
