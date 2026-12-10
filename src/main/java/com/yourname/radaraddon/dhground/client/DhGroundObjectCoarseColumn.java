package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;

/** A detached representative column. No reference to the full-resolution parent is retained. */
final class DhGroundObjectCoarseColumn {
    final short[] bottoms, tops;
    final int[] colors;
    final byte[] kinds, tints, lights;
    final String[] materials;
    DhGroundObjectCoarseColumn(DhGroundObjectChunk chunk, int column) {
        int start = chunk.offset(column), count = chunk.end(column) - start;
        bottoms = new short[count]; tops = new short[count]; colors = new int[count];
        kinds = new byte[count]; tints = new byte[count]; lights = new byte[count * 6]; materials = new String[count];
        for (int i = 0; i < count; i++) {
            int span = start + i;
            bottoms[i] = (short) chunk.bottom(span); tops[i] = (short) chunk.top(span);
            colors[i] = chunk.color(span); kinds[i] = (byte) chunk.kind(span); tints[i] = (byte) chunk.tintKind(span);
            materials[i] = DhGroundObjectMaterials.canonical(chunk.material(span));
            for (int f = 0; f < 6; f++) lights[i * 6 + f] = (byte) chunk.light(span, f);
        }
    }
    int size() { return tops.length; }
    private static long aligned(long n) { return (n + 7) & ~7L; }
    long bytes() {
        long n = size();
        // Object + seven array headers, aligned backing arrays and conservative eight-byte references.
        long bytes = 152 + aligned(n * 2) * 2 + aligned(n * 4) + aligned(n) * 2 + aligned(n * 6) + aligned(n * 8);
        // Most identities are shared by the bounded canonical table. Counting them here is conservative for overflow IDs.
        for (String id : materials) bytes += DhGroundObjectMaterials.identityBytes(id);
        return bytes;
    }
}
