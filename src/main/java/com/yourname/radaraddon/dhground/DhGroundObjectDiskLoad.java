package com.yourname.radaraddon.dhground;

/** A null chunk means absent/invalid cache, never a complete empty chunk. */
public record DhGroundObjectDiskLoad(long key, long generation, DhGroundObjectChunk chunk) {}
