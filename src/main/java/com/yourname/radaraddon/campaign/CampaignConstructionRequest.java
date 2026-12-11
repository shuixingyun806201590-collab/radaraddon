package com.yourname.radaraddon.campaign;

import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkStatus;

/** Cancelling our subscriber never cancels the underlying Minecraft generation. */
final class CampaignConstructionRequest implements Runnable {
    final CampaignConstructionBackend backend;
    final ServerLevel level;
    final int x, z;
    final CompletableFuture<Boolean> result = new CompletableFuture<>();
    volatile boolean alive = true;
    boolean ticketAdded;
    CampaignConstructionRequest(CampaignConstructionBackend backend, ServerLevel level, int x, int z) {
        this.backend = backend; this.level = level; this.x = x; this.z = z;
    }
    @Override public void run() {
        if (!alive) { backend.finished(this); return; }
        try {
            // The public method managedBlocks on the server thread. Use its off-thread async branch.
            level.getChunkSource().getChunkFuture(x, z, ChunkStatus.FULL, true).whenComplete((chunk, error) -> {
                backend.finished(this);
                if (!alive) return;
                if (error != null) result.completeExceptionally(error);
                else result.complete(chunk != null && chunk.left().isPresent());
            });
        } catch (RuntimeException | LinkageError error) {
            backend.finished(this); if (alive) result.completeExceptionally(error);
        } catch (Error fatal) { backend.finished(this); result.completeExceptionally(fatal); throw fatal; }
    }
}
