package com.yourname.radaraddon.world;

/** Implemented on vanilla Entity by the HSE-FLY-1 mixin. Not saved or networked. */
public interface ChunkFreeAccess {
    boolean radaraddon$isChunkFree();
    void radaraddon$setChunkFree(boolean free);
    boolean radaraddon$isChunkFreeTicketless();
    void radaraddon$setChunkFreeTicketless(boolean ticketless);
}
