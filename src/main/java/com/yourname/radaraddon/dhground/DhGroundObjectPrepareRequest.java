package com.yourname.radaraddon.dhground;

import java.util.concurrent.CompletableFuture;

/** Server-owned request plus a small cancellation flag visible to the dispatch worker. */
final class DhGroundObjectPrepareRequest {
    final DhGroundObjectWorld world;
    final int x, z;
    final long ticket;
    final CompletableFuture<Boolean> result = new CompletableFuture<>();
    DhGroundObjectReadTask<DhGroundObjectChunk> dhRead;
    CompletableFuture<Boolean> diskPresent;
    DhGroundObjectGenerationPermit permit;
    volatile boolean alive = true;
    boolean ticketAdded, deferred;
    DhGroundObjectPrepareRequest(DhGroundObjectWorld world, int x, int z, long ticket) {
        this.world = world; this.x = x; this.z = z; this.ticket = ticket;
    }
}
