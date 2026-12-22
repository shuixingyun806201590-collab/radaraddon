package com.yourname.radaraddon.world;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;

/** A server-thread peek into a published, completed stage. Never advances tickets. */
public interface FlightReadyChunks {
    ChunkAccess radaraddon$peek(int x, int z, ChunkStatus stage);
}
