package com.yourname.radaraddon.dh;

import java.util.concurrent.CompletableFuture;
import net.minecraft.world.level.chunk.ChunkStatus;

/** One bounded subscriber to a shared MC future. Its permit is released by physical completion. */
final class DhPoiChunkRequest implements Runnable {
    final DhPoiWorld world;
    final int x, z;
    final long ticket;
    final DhPoiGenerationPermit permit;
    final CompletableFuture<Boolean> result = new CompletableFuture<>();
    volatile boolean alive = true;
    boolean ticketAdded, announced;
    DhPoiChunkRequest(DhPoiWorld world, int x, int z, long ticket, DhPoiGenerationPermit permit) {
        this.world = world; this.x = x; this.z = z; this.ticket = ticket; this.permit = permit;
    }
    @Override public void run() {
        if (!alive) { permit.release(); return; }
        try {
            // MC 1.20.1 getChunkFuture managedBlocks on its main thread. This bounded
            // dispatcher invokes the public async path OFF that thread; never join it.
            world.level.getChunkSource().getChunkFuture(x, z, ChunkStatus.FULL, true).whenComplete((chunk, failure) -> {
                permit.release();
                if (!alive) return;
                if (failure != null) result.completeExceptionally(failure);
                else result.complete(chunk != null && chunk.left().isPresent());
            });
        } catch (RuntimeException | LinkageError failure) {
            permit.release(); if (alive) result.completeExceptionally(failure);
        } catch (Error fatal) {
            permit.release(); result.completeExceptionally(fatal); throw fatal;
        }
    }
}
