package com.yourname.radaraddon.campaign.road;

import java.util.Map;

/**
 * RD-7: the last column maps one thread built ({@link RoadSection#cachedColumns}): each section asks for its neighbours' maps too,
 * and the builder and the verifier walk an edge's sections in order. Bounded (16 maps, about 1.5 MB); the maps are only read.
 * Top-level (project rule: a data type the server tick path uses is a top-level class).
 */
final class RoadColumnCache {
    static final int SIZE = 16;
    final RoadLine[] line = new RoadLine[SIZE];
    final int[] section = new int[SIZE];
    final long[] sig = new long[SIZE];
    @SuppressWarnings("unchecked")
    final Map<Long, int[]>[] map = new Map[SIZE];
    int next;
}
