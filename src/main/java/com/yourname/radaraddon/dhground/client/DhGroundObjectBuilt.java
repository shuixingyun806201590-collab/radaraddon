package com.yourname.radaraddon.dhground.client;

import java.util.List;

/** A complete group transaction; membership includes observed empty chunks. */
final class DhGroundObjectBuilt {
    final long generation, group, version;
    final long[] chunks;
    final List<DhGroundObjectBufferPart> parts;
    final long bytes;
    final int surfaceChunks;
    final DhGroundObjectProof proof;

    DhGroundObjectBuilt(long generation, long group, long version, long[] chunks, List<DhGroundObjectBufferPart> parts) {
        this(generation, group, version, chunks, parts, chunks.length);
    }
    DhGroundObjectBuilt(long generation, long group, long version, long[] chunks, List<DhGroundObjectBufferPart> parts, int surfaceChunks) {
        this(generation, group, version, chunks, parts, surfaceChunks, DhGroundObjectProof.NONE);
    }
    DhGroundObjectBuilt(long generation, long group, long version, long[] chunks, List<DhGroundObjectBufferPart> parts,
            int surfaceChunks, DhGroundObjectProof proof) {
        this.proof = proof;
        this.generation = generation;
        this.group = group;
        this.version = version;
        this.chunks = chunks;
        this.surfaceChunks = surfaceChunks;
        this.parts = List.copyOf(parts);
        long total = 0;
        for (DhGroundObjectBufferPart part : parts) total += part.bytes;
        this.bytes = total;
    }

    void release() { for (DhGroundObjectBufferPart part : parts) part.release(); }
}
