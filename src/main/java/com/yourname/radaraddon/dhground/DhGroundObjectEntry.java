package com.yourname.radaraddon.dhground;

/** Server-thread state only. The immutable chunk is the only value sent to IO/network. */
final class DhGroundObjectEntry {
    final int x, z;
    final long key;
    DhGroundObjectChunk chunk;
    long generation, requested, retryAt, captured = Long.MIN_VALUE;
    long preparedAt = Long.MIN_VALUE, lastAttempt = Long.MIN_VALUE, retryCopyAt;
    boolean loading, diskKnown, dirty;
    DhGroundObjectEntry(int x, int z) { this.x = x; this.z = z; this.key = DhGroundObjectChunk.key(x, z); }
}
