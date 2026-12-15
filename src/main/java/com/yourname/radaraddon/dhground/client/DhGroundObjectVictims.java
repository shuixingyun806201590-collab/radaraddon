package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;

/** The worst entries in one fixed-camera import batch. Keep the last equal
 * score first, just like the original full scan. Refill when the prefix runs out. */
final class DhGroundObjectVictims {
    private final DhGroundObjectChunk[] chunks = new DhGroundObjectChunk[16];
    private final double[] scores = new double[16];
    private int size;

    boolean empty() { return size == 0; }
    void clear() {
        java.util.Arrays.fill(chunks, 0, size, null);
        size = 0;
    }
    void offer(DhGroundObjectChunk chunk, double score) {
        int slot = size;
        if (slot == chunks.length && score < scores[slot - 1]) return;
        while (slot > 0 && score >= scores[slot - 1]) {
            if (slot < chunks.length) {
                scores[slot] = scores[slot - 1];
                chunks[slot] = chunks[slot - 1];
            }
            slot--;
        }
        scores[slot] = score;
        chunks[slot] = chunk;
        if (size < chunks.length) size++;
    }
    void admitted(DhGroundObjectChunk chunk, double score) {
        // Unknown remaining cache entries could outrank a new tail. Only grow
        // the known prefix if the new arrival actually falls inside it.
        if (size > 0 && score >= scores[size - 1]) offer(chunk, score);
    }
    DhGroundObjectChunk take(double minimum) {
        if (size == 0 || scores[0] < minimum) return null;
        DhGroundObjectChunk result = chunks[0];
        size--;
        System.arraycopy(chunks, 1, chunks, 0, size);
        System.arraycopy(scores, 1, scores, 0, size);
        chunks[size] = null;
        return result;
    }
}
