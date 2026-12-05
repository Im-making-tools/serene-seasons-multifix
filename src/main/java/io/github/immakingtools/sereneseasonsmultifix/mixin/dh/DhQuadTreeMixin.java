package io.github.immakingtools.sereneseasonsmultifix.mixin.dh;

import com.seibel.distanthorizons.core.level.IDhClientLevel;
import com.seibel.distanthorizons.core.pos.DhSectionPos;
import com.seibel.distanthorizons.core.pos.blockPos.DhBlockPos2D;
import com.seibel.distanthorizons.core.render.QuadTree.LodRenderSection;
import io.github.immakingtools.sereneseasonsmultifix.LodRefresh;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.render.QuadTree.LodQuadTree", remap = false)
abstract class DhQuadTreeMixin {
    @Shadow @Final private IDhClientLevel level;
    @Shadow private ArrayList<LodRenderSection> enabledSections;
    @Unique private final ArrayList<LodRenderSection> serenesm$candidates = new ArrayList<>();
    @Unique private final ArrayList<LodRenderSection> serenesm$building = new ArrayList<>();

    @Inject(method = "updateAllRenderSections", at = @At("RETURN"))
    private void serenesm$refreshVisibleSections(DhBlockPos2D player, CallbackInfo ci) {
        LodRefresh.View view = LodRefresh.viewFor(level.getClientLevelWrapper());
        if (view == null) return;
        serenesm$building.removeIf(section -> !section.gpuUploadInProgress());
        int perTick = LodRefresh.rebuildsPerTick();
        int budget = Math.min(perTick, 2 * perTick - serenesm$building.size());
        if (budget <= 0) return;

        long now = System.nanoTime();
        for (LodRenderSection section : enabledSections) {
            if (((LodRefresh.RenderSection) section).seasonRefreshDue(view, now)
                    && section.canRender() && !section.gpuUploadInProgress()) {
                serenesm$candidates.add(section);
            }
        }
        if (serenesm$candidates.isEmpty()) return;
        serenesm$candidates.sort((a, b) -> {
            int distance = Integer.compare(DhSectionPos.getManhattanBlockDistance(a.pos, player),
                    DhSectionPos.getManhattanBlockDistance(b.pos, player));
            return distance != 0 ? distance : Byte.compare(DhSectionPos.getDetailLevel(b.pos), DhSectionPos.getDetailLevel(a.pos));
        });
        for (LodRenderSection section : serenesm$candidates) {
            if (((LodRefresh.RenderSection) section).refreshSeason(view, now)) {
                serenesm$building.add(section);
                if (--budget == 0) break;
            }
        }
        serenesm$candidates.clear();
    }
}
