package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.util.Arrays;

/** 8-block horizontal LOD from the same observed chunk, including complete empty/void columns and vertical gaps. */
final class DhGroundObjectCoarseChunk {
    static final int STEP = 8, SIDE = 2;
    final int chunkX, chunkZ;
    final long revision;
    final boolean authoritative;
    final boolean compact, empty;
    final DhGroundObjectCoarseColumn[] columns = new DhGroundObjectCoarseColumn[4];
    final int[] occluders = new int[4];
    final int[] minimumTop = new int[4];
    final int aggregateMinimum;
    final DhGroundObjectCoarseColumn aggregate;
    final long bytes;
    // Client thread only. Mark immutable columns only after a full material pass.
    Object preparedMaterials;
    DhGroundObjectCoarseChunk(DhGroundObjectChunk chunk, boolean authoritative) {
        this(chunk, authoritative, false);
    }
    DhGroundObjectCoarseChunk(DhGroundObjectChunk chunk, boolean authoritative, boolean compact) {
        chunkX = chunk.chunkX; chunkZ = chunk.chunkZ; revision = chunk.revision; this.authoritative = authoritative;
        this.compact = compact; empty = chunk.size() == 0;
        long total = 240; // chunk, arrays, map node and boxed key; independent of the fine source's lifetime
        long[] order = new long[64];
        boolean[] built = DhGroundObjectAirColumns.builtPalette(chunk);
        int best = 0, urban = -1;
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            int index = x * 2 + z, n = 0, features = 0, highest = Integer.MIN_VALUE, lowest = Short.MAX_VALUE;
            for (int dx = 0; dx < 8; dx++) for (int dz = 0; dz < 8; dz++) {
                int col = (x * 8 + dx) * 16 + z * 8 + dz, begin = chunk.offset(col), end = chunk.end(col);
                int top = end > begin ? chunk.top(end - 1) : Short.MIN_VALUE;
                if (end > begin && built[chunk.materialIndex(end - 1)]) features++;
                lowest = Math.min(lowest, top);
                for (int span = end - 1; span >= begin; span--) if (chunk.kind(span) != DhGroundObjectChunk.WATER) {
                    highest = Math.max(highest, chunk.top(span)); break;
                }
                order[n++] = ((long) (top - Short.MIN_VALUE) << 16) | col;
            }
            Arrays.sort(order);
            // Median occupied height avoids a lone tree ballooning into a whole 8x8 roof. A selected whole column
            // keeps all of its actual vertical gaps; it never averages a bridge into a hill.
            int column = DhGroundObjectAirColumns.select(chunk, built, order, 64);
            columns[index] = new DhGroundObjectCoarseColumn(chunk, column);
            if (features > best) { best = features; urban = index; }
            occluders[index] = highest;
            minimumTop[index] = lowest;
            total += columns[index].bytes();
        }
        DhGroundObjectCoarseColumn[] ordered = columns.clone();
        Arrays.sort(ordered, java.util.Comparator.comparingInt(c -> c.size() == 0 ? Short.MIN_VALUE : c.tops[c.size() - 1]));
        // Preserve substantial rooftops when fine detail is compacted to one column per chunk.
        aggregate = best >= 40 ? columns[urban] : ordered[2];
        aggregateMinimum = Arrays.stream(minimumTop).min().orElse(Short.MIN_VALUE);
        if (compact) { Arrays.fill(columns, aggregate); total = 240 + aggregate.bytes(); }
        bytes = total;
    }
    long key() { return DhGroundObjectChunk.key(chunkX, chunkZ); }
    private DhGroundObjectCoarseChunk(DhGroundObjectCoarseChunk previous) {
        chunkX = previous.chunkX; chunkZ = previous.chunkZ; revision = previous.revision;
        authoritative = previous.authoritative; compact = true; empty = previous.empty;
        aggregate = previous.aggregate; aggregateMinimum = previous.aggregateMinimum;
        Arrays.fill(columns, aggregate);
        System.arraycopy(previous.minimumTop, 0, minimumTop, 0, 4);
        System.arraycopy(previous.occluders, 0, occluders, 0, 4);
        bytes = 240 + aggregate.bytes();
    }
    DhGroundObjectCoarseChunk compacted() { return compact ? this : new DhGroundObjectCoarseChunk(this); }
}
