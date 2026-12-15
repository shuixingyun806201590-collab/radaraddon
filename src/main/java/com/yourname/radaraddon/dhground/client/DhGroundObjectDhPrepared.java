package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;

/** Detached columns and their matching coarse samples, transferred together once. */
record DhGroundObjectDhPrepared(DhGroundObjectChunk chunk, DhGroundObjectCoarseChunk coarse) {}
