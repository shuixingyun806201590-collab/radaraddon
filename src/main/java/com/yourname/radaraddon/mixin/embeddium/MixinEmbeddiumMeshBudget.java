package com.yourname.radaraddon.mixin.embeddium;

import com.yourname.radaraddon.client.embeddium.ShipChunkProbe;
import com.yourname.radaraddon.client.perf.MeshBudget;
import com.yourname.radaraddon.world.TerrainPacing;
import com.yourname.radaraddon.client.perf.MeshCost;
import com.yourname.radaraddon.client.perf.RenderPacing;
import me.jellysquid.mods.sodium.client.render.chunk.ChunkUpdateType;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager;
import me.jellysquid.mods.sodium.client.render.chunk.compile.executor.ChunkJobCollector;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value = RenderSectionManager.class, remap = false)
abstract class MixinEmbeddiumMeshBudget {
    @Shadow @Final private ClientLevel world;
    @Unique private final MeshBudget radaraddon$budget = new MeshBudget();
    @Unique private long radaraddon$begin, radaraddon$wait, radaraddon$upload;

    @Inject(method = "updateChunks(Z)V", at = @At("HEAD"), require = 0)
    private void radaraddon$beginMesh(boolean immediate, CallbackInfo ci) {
        radaraddon$begin = System.nanoTime();
        radaraddon$wait = 0;
        radaraddon$budget.begin(radaraddon$begin, immediate, RenderPacing.stressed(), Math.max(TerrainPacing.renderPressure(radaraddon$begin), RenderPacing.entityPressure(radaraddon$begin)));
    }

    @Inject(method = "submitRebuildTasks", cancellable = true, require = 0,
            at = @At(value = "INVOKE", target = "Ljava/util/ArrayDeque;remove()Ljava/lang/Object;"))
    private void radaraddon$beforeRemove(ChunkJobCollector collector, ChunkUpdateType type, CallbackInfo ci) {
        if (radaraddon$begin == 0 || type.isSort()) return;
        if (radaraddon$budget.defer(type.isImportant(), type == ChunkUpdateType.INITIAL_BUILD, System.nanoTime())) {
            MeshCost.deferred();
            ci.cancel();
        }
    }

    @Inject(method = "createRebuildTask", at = @At("HEAD"), require = 0)
    private void radaraddon$prepare(RenderSection section, int frame, CallbackInfoReturnable<?> cir) {
        ChunkUpdateType type = section.getPendingUpdate();
        if (radaraddon$begin == 0 || type == null) return;
        radaraddon$budget.prepared(type.isImportant(), type == ChunkUpdateType.INITIAL_BUILD);
        boolean ship = ShipChunkProbe.isShipRelatedChunk(world, section.getChunkX(), section.getChunkZ());
        if (ship) radaraddon$budget.shipPrepared();
        MeshCost.prepare(ship);
    }

    @Inject(method = "updateChunks(Z)V", require = 0, at = @At(value = "INVOKE",
            target = "Lme/jellysquid/mods/sodium/client/render/chunk/compile/executor/ChunkJobCollector;awaitCompletion(Lme/jellysquid/mods/sodium/client/render/chunk/compile/executor/ChunkBuilder;)V"))
    private void radaraddon$await(boolean immediate, CallbackInfo ci) { radaraddon$wait = System.nanoTime(); }

    @Inject(method = "updateChunks(Z)V", at = @At("RETURN"), require = 0)
    private void radaraddon$finished(boolean immediate, CallbackInfo ci) {
        long now = System.nanoTime();
        if (radaraddon$begin != 0) {
            MeshCost.update(now - radaraddon$begin, radaraddon$wait == 0 ? 0 : now - radaraddon$wait);
            TerrainPacing.mesh(now - radaraddon$begin);
        }
        radaraddon$begin = 0;
    }

    @Inject(method = "uploadChunks()V", at = @At("HEAD"), require = 0)
    private void radaraddon$uploadBegin(CallbackInfo ci) { radaraddon$upload = System.nanoTime(); }

    @Inject(method = "uploadChunks()V", at = @At("RETURN"), require = 0)
    private void radaraddon$uploadEnd(CallbackInfo ci) {
        if (radaraddon$upload != 0) {
            long elapsed = System.nanoTime() - radaraddon$upload;
            MeshCost.upload(elapsed);
            TerrainPacing.upload(elapsed);
            radaraddon$upload = 0;
        }
    }
}
