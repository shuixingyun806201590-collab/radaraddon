package com.yourname.radaraddon.world;

/** A ChunkMap carrying its {@link ChunkHolderIndex} (PERF-1; added by mixin.perf.MixinChunkMapHolderIndex). Top-level (chunk tick path). */
public interface ChunkIndexHost {
    ChunkHolderIndex radaraddon$holderIndex();
}
