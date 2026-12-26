package com.yourname.radaraddon.dhground.client;

/** Immutable page job; its only mutable result is transferred under the owner's gate. */
final class DhGroundObjectCoarseJob {
    final long generation, group, version;
    final DhGroundObjectCoarseChunk[] chunks;
    final java.util.Map<String, DhGroundObjectFaceMaterial> materials;
    final int step, detailMask;
    DhGroundObjectBuilt built;
    RuntimeException failure;
    DhGroundObjectCoarseJob(long generation, long group, long version, DhGroundObjectCoarseChunk[] chunks,
            java.util.Map<String, DhGroundObjectFaceMaterial> materials, int step, int detailMask) {
        this.generation = generation; this.group = group; this.version = version;
        this.chunks = chunks; this.materials = materials; this.step = step; this.detailMask = detailMask;
    }
}
