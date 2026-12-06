package io.github.immakingtools.sereneseasonsmultifix.mixin.dh;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.pockyl.dhturbo.client.RenderSectionContent;
import com.seibel.distanthorizons.api.interfaces.render.renderDef.AbstractDhApiRenderDefinition;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.dataObjects.render.bufferBuilding.LodBufferContainer;
import com.seibel.distanthorizons.core.dataObjects.render.bufferBuilding.LodQuadBuilder;
import com.seibel.distanthorizons.core.enums.EDhDirection;
import com.seibel.distanthorizons.core.file.fullDatafile.V2.FullDataSourceProviderV2;
import com.seibel.distanthorizons.core.render.QuadTree.LodRenderSection;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IClientLevelWrapper;
import com.seibel.distanthorizons.coreapi.DependencyInjection.OverrideInjector;
import io.github.immakingtools.sereneseasonsmultifix.LodColumnSeason;
import io.github.immakingtools.sereneseasonsmultifix.LodRefresh;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.render.QuadTree.LodRenderSection", priority = 900, remap = false)
abstract class DhRenderSectionMixin implements LodRefresh.RenderSection {
    @Shadow @Final private IClientLevelWrapper clientLevelWrapper;
    @Shadow @Final public long pos;
    @Shadow public volatile boolean renderDataDirty;
    @Shadow public volatile LodBufferContainer renderBufferContainer;
    @Shadow public abstract boolean uploadRenderDataToGpuAsync();

    @Unique private volatile long serenesm$revision;
    @Unique private long serenesm$lastAttempt;
    @Unique private long serenesm$lastAttemptAt;
    @Unique private boolean serenesm$closed;
    @Unique private LodRefresh.View serenesm$request;
    @Unique private LodRefresh.View serenesm$buildView;
    @Unique private boolean serenesm$preview;
    @Unique private int serenesm$retainedQuads;
    @Unique private boolean serenesm$retainedGeneratedEmpty;
    @Unique private volatile LodBufferContainer serenesm$retained;

    @Override
    public boolean seasonRefreshDue(LodRefresh.View season, long now) {
        return (serenesm$revision != season.revision() || renderDataDirty)
                && (serenesm$lastAttempt != season.revision() || now - serenesm$lastAttemptAt >= 2_000_000_000L);
    }

    @Override
    public synchronized boolean refreshSeason(LodRefresh.View season, long now) {
        if (serenesm$closed || renderBufferContainer == null) return false;
        // Turbo may still draw finer children below DH's desired node. DH's recursive
        // load pass stops at that node, so an installed dirty child needs a native reload
        // here; only that path clears DH's dirty flag after a successful upload.
        serenesm$request = renderDataDirty ? null : season;
        try {
            if (!uploadRenderDataToGpuAsync()) return false;
            serenesm$lastAttempt = season.revision();
            serenesm$lastAttemptAt = now;
            return true;
        } finally {
            serenesm$request = null;
        }
    }

    @Inject(method = "uploadRenderDataToGpuAsync", at = @At(value = "INVOKE", target =
            "Lcom/seibel/distanthorizons/core/util/threading/PriorityTaskPicker$Executor;execute(Ljava/lang/Runnable;)V"))
    private void serenesm$beforeSubmit(CallbackInfoReturnable<Boolean> cir) {
        // Turbo overwrites both measurements when the CPU builder returns, before the GPU upload.
        // Snapshot the installed mesh, including genuine generated void, for native reloads as well
        // as previews. A rejected build leaves this snapshot in force for the next attempt.
        LodBufferContainer installed = renderBufferContainer;
        if (installed != null && installed != serenesm$retained && ModList.get().isLoaded("dhturbo")
                && (Object) this instanceof RenderSectionContent content) {
            serenesm$retainedQuads = content.dhturbo$quads();
            serenesm$retainedGeneratedEmpty = content.dhturbo$generatedEmpty();
        }
        serenesm$retained = installed;
        serenesm$preview = serenesm$request != null;
        serenesm$buildView = serenesm$preview ? serenesm$request : LodRefresh.viewFor(clientLevelWrapper);
    }

    @WrapOperation(method = "lambda$uploadRenderDataToGpuAsync$1", at = @At(value = "INVOKE", target =
            "Lcom/seibel/distanthorizons/core/render/QuadTree/LodRenderSection;getAndBuildRenderData()Lcom/seibel/distanthorizons/core/dataObjects/render/bufferBuilding/LodQuadBuilder;"))
    private LodQuadBuilder serenesm$build(LodRenderSection section, Operation<LodQuadBuilder> original) {
        LodColumnSeason column = LodColumnSeason.current();
        column.beginMesh(serenesm$buildView, pos);
        boolean upload = false;
        try {
            LodQuadBuilder builder = original.call(section);
            LodBufferContainer retained = serenesm$retained;
            if (builder != null && retained != null && (column.invalidMesh()
                    || (serenesm$preview && retained.vboBufferCount() != 0 && builder.getCurrentOpaqueQuadsCount() == 0
                            && builder.getCurrentTransparentQuadsCount() == 0))) {
                // Keep existing coverage on malformed input or an empty preview of nonempty terrain.
                // Empty -> empty is valid; retrying void sections would consume the rebuild budget.
                builder.close();
                return null;
            }
            upload = builder != null;
            return builder;
        } finally {
            if (!upload) serenesm$buildView = null;
            column.endMesh();
        }
    }

    @WrapOperation(method = "getRenderSourceForPos", at = @At(value = "INVOKE", target =
            "Lcom/seibel/distanthorizons/core/file/fullDatafile/V2/FullDataSourceProviderV2;getAdjForDirection(JLcom/seibel/distanthorizons/core/enums/EDhDirection;)Lcom/seibel/distanthorizons/core/dataObjects/fullData/sources/FullDataSourceV2;"))
    private FullDataSourceV2 serenesm$loadSurfaceNeighbour(FullDataSourceProviderV2 provider, long neighbour,
            EDhDirection edge, Operation<FullDataSourceV2> original) {
        // Directional DTOs omit generation steps and inland columns. Use the full
        // data when present, but keep Turbo's coarser edge fallback for missing tiles.
        if (serenesm$buildView != null && serenesm$buildView.detailed()) {
            FullDataSourceV2 full = provider.get(neighbour);
            if (full != null) {
                if (!full.isEmpty) return full;
                full.close();
            }
        }
        return original.call(provider, neighbour, edge);
    }

    @WrapOperation(method = "uploadToGpuAsync", at = @At(value = "INVOKE", target =
            "Ljava/util/concurrent/CompletableFuture;whenComplete(Ljava/util/function/BiConsumer;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<LodBufferContainer> serenesm$awaitCommit(CompletableFuture<LodBufferContainer> upload,
            BiConsumer<LodBufferContainer, Throwable> finish, Operation<CompletableFuture<LodBufferContainer>> original,
            @Share("committed") LocalRef<CompletableFuture<LodBufferContainer>> committed) {
        // The loader must not advertise itself as idle until the mesh commit has run.
        CompletableFuture<LodBufferContainer> pending = !serenesm$preview ? original.call(upload, finish)
                : upload.handle((buffer, error) -> {
                    finish.accept(buffer, error);
                    return buffer; // Let DH release its vertex-buffer checkouts even when the preview failed.
                });
        committed.set(pending);
        return pending;
    }

    @ModifyReturnValue(method = "uploadToGpuAsync", at = @At("RETURN"))
    private CompletableFuture<LodBufferContainer> serenesm$afterSubmit(CompletableFuture<LodBufferContainer> upload,
            @Share("committed") LocalRef<CompletableFuture<LodBufferContainer>> committed) {
        return committed.get();
    }

    @WrapMethod(method = "lambda$uploadToGpuAsync$0")
    private synchronized void serenesm$commit(CompletableFuture<Void> parent, LodBufferContainer candidate,
                                               Throwable error, Operation<Void> original) {
        LodBufferContainer retained = serenesm$retained;
        LodRefresh.View view = serenesm$buildView;
        serenesm$buildView = null;
        if (error != null) {
            original.call(parent, candidate, error);
        } else if (serenesm$closed || parent.isCancelled()) {
            candidate.close();
        } else if (!serenesm$preview && view != null && view.editorDraft() != null && !LodRefresh.isCurrentView(clientLevelWrapper, view)) {
            // Native loads can also have captured a private draft that has since been closed.
            candidate.close();
        } else if (!serenesm$preview) {
            original.call(parent, candidate, null);
            if (renderBufferContainer == candidate) {
                serenesm$revision = view == null ? 0 : view.revision();
                serenesm$retained = null;
            }
        } else if (candidate.isIncompatibleWith(OverrideInjector.INSTANCE.get(AbstractDhApiRenderDefinition.class))) {
            // DH 3.4 can switch vertex formats while a mesh is being built.
            renderDataDirty = true;
            candidate.close();
        } else if (!renderDataDirty && renderBufferContainer == retained && LodRefresh.isCurrentView(clientLevelWrapper, view)
                && candidate.buffersUploaded) {
            renderBufferContainer = candidate;
            serenesm$revision = view.revision();
            serenesm$retained = null;
            retained.close();
        } else {
            candidate.close();
        }
    }

    @ModifyReturnValue(method = "dhturbo$quads", at = @At("RETURN"), require = 0)
    private int serenesm$installedQuads(int prospective) {
        LodBufferContainer retained = serenesm$retained;
        return retained != null && retained == renderBufferContainer ? serenesm$retainedQuads : prospective;
    }

    @ModifyReturnValue(method = "dhturbo$generatedEmpty", at = @At("RETURN"), require = 0)
    private boolean serenesm$installedGeneratedEmpty(boolean prospective) {
        LodBufferContainer retained = serenesm$retained;
        return retained != null && retained == renderBufferContainer ? serenesm$retainedGeneratedEmpty : prospective;
    }

    @Inject(method = "close", at = @At("HEAD"))
    private synchronized void serenesm$retire(CallbackInfo ci) {
        serenesm$closed = true;
    }
}
