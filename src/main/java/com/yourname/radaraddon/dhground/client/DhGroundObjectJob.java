package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;

/** Single worker handoff. Completion is published under the client's generation gate. */
final class DhGroundObjectJob {
    final long generation, group, version;
    final DhGroundObjectChunk[] chunks;
    byte[] sources;
    java.util.Map<String, DhGroundObjectFaceMaterial> materials = java.util.Map.of();
    DhGroundObjectBuilt built;
    RuntimeException failure;

    DhGroundObjectJob(long generation, long group, long version, DhGroundObjectChunk[] chunks) {
        this.generation = generation; this.group = group; this.version = version; this.chunks = chunks;
    }
}
