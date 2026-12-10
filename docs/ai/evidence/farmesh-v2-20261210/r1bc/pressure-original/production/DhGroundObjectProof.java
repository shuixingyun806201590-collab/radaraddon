package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;

/** Immutable per-chunk identities captured with the mesh, published only with the completed GPU transaction. */
final class DhGroundObjectProof {
    static final byte UNKNOWN = 0, DH = 1, SERVER = 2;
    static final DhGroundObjectProof NONE = new DhGroundObjectProof(new long[0], new long[0], new byte[0]);
    private final long[] chunks, revisions;
    private final byte[] sources;

    private DhGroundObjectProof(long[] chunks, long[] revisions, byte[] sources) {
        this.chunks = chunks.clone(); this.revisions = revisions.clone(); this.sources = sources.clone();
    }
    static DhGroundObjectProof fine(DhGroundObjectChunk[] chunks, byte[] sources) {
        if (sources == null) return NONE; // Geometry-only callers must never accidentally manufacture retirement proof.
        if (sources.length != chunks.length) throw new IllegalArgumentException("Fine source identity length");
        int count = 0; for (DhGroundObjectChunk chunk : chunks) if (chunk != null) count++;
        long[] keys = new long[count], revisions = new long[count]; byte[] authority = new byte[count];
        for (int i = 0, n = 0; i < chunks.length; i++) if (chunks[i] != null) {
            if (sources[i] != DH && sources[i] != SERVER) throw new IllegalArgumentException("Unknown fine source");
            keys[n] = chunks[i].key(); revisions[n] = chunks[i].revision; authority[n++] = sources[i];
        }
        return new DhGroundObjectProof(keys, revisions, authority);
    }
    static DhGroundObjectProof coarse(DhGroundObjectCoarseChunk[] chunks) {
        int count = 0; for (DhGroundObjectCoarseChunk chunk : chunks) if (chunk != null) count++;
        long[] keys = new long[count], revisions = new long[count]; byte[] authority = new byte[count];
        int n = 0; for (DhGroundObjectCoarseChunk chunk : chunks) if (chunk != null) {
            keys[n] = chunk.key(); revisions[n] = chunk.revision; authority[n++] = chunk.authoritative ? SERVER : DH;
        }
        return new DhGroundObjectProof(keys, revisions, authority);
    }
    private int index(long key) { for (int i = 0; i < chunks.length; i++) if (chunks[i] == key) return i; return -1; }
    boolean replaces(DhGroundObjectProof previous, long key) {
        int next = index(key), old = previous.index(key);
        if (next < 0 || old < 0) return false;
        if (sources[next] != previous.sources[old]) return sources[next] == SERVER && previous.sources[old] == DH;
        return sources[next] != UNKNOWN && revisions[next] >= previous.revisions[old];
    }
}
