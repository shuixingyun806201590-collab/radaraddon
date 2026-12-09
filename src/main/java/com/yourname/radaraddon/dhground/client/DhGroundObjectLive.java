package com.yourname.radaraddon.dhground.client;

import java.util.List;

/** Only this completed GPU transaction is allowed to claim object ownership. */
final class DhGroundObjectLive {
    final long group;
    final long[] chunks;
    final List<DhGroundObjectGpuPart> parts;
    final long bytes;

    DhGroundObjectLive(long group, long[] chunks, List<DhGroundObjectGpuPart> parts, long bytes) {
        this.group = group;
        this.chunks = chunks;
        this.parts = List.copyOf(parts);
        this.bytes = bytes;
    }
}
