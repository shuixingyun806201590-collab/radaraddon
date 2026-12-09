package com.yourname.radaraddon.dhground.client;

import java.util.List;

/** A complete group transaction; membership includes observed empty chunks. */
final class DhGroundObjectBuilt {
    final long generation, group, version;
    final long[] chunks;
    final List<DhGroundObjectBufferPart> parts;
    final long bytes;

    DhGroundObjectBuilt(long generation, long group, long version, long[] chunks, List<DhGroundObjectBufferPart> parts) {
        this.generation = generation;
        this.group = group;
        this.version = version;
        this.chunks = chunks;
        this.parts = List.copyOf(parts);
        long total = 0;
        for (DhGroundObjectBufferPart part : parts) total += part.bytes;
        this.bytes = total;
    }

    void release() { for (DhGroundObjectBufferPart part : parts) part.release(); }
}
