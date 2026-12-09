package com.yourname.radaraddon.dhground;

import java.util.Arrays;

/** One complete observed chunk. Half-open vertical runs preserve air between terrain, roofs and tree crowns. */
public final class DhGroundObjectChunk {
    public static final int STEP = 1, SIDE = 16, COLUMNS = SIDE * SIDE;
    public static final int MAX_SPANS = 4096, MAX_COLUMN_SPANS = 64, MAX_HEIGHT = 4096;
    public static final int SOLID = 1, LEAVES = 2, LOG = 3, WATER = 4, LAVA = 5;
    public final int chunkX, chunkZ, minY, maxY;
    public final long revision;
    private final int[] offsets, colors;
    private final short[] bottoms, tops;
    private final byte[] kinds;

    public DhGroundObjectChunk(int chunkX, int chunkZ, int minY, int maxY, long revision,
            int[] offsets, short[] bottoms, short[] tops, int[] colors, byte[] kinds) {
        if (minY < Short.MIN_VALUE || maxY > Short.MAX_VALUE || maxY <= minY || maxY - minY > MAX_HEIGHT)
            throw new IllegalArgumentException("Invalid object chunk height");
        if (offsets.length != COLUMNS + 1 || bottoms.length > MAX_SPANS || tops.length != bottoms.length
                || colors.length != bottoms.length || kinds.length != bottoms.length || offsets[0] != 0
                || offsets[COLUMNS] != bottoms.length || revision < 0)
            throw new IllegalArgumentException("Invalid object chunk arrays");
        for (int column = 0; column < COLUMNS; column++) {
            int from = offsets[column], to = offsets[column + 1], previous = minY;
            if (from < 0 || to < from || to > bottoms.length || to - from > MAX_COLUMN_SPANS)
                throw new IllegalArgumentException("Invalid object column range");
            for (int i = from; i < to; i++) {
                if (bottoms[i] < previous || tops[i] <= bottoms[i] || tops[i] > maxY
                        || kinds[i] < SOLID || kinds[i] > LAVA || (colors[i] & 0xff000000) != 0)
                    throw new IllegalArgumentException("Invalid object span");
                previous = tops[i];
            }
        }
        this.chunkX = chunkX; this.chunkZ = chunkZ; this.minY = minY; this.maxY = maxY; this.revision = revision;
        this.offsets = offsets.clone(); this.bottoms = bottoms.clone(); this.tops = tops.clone();
        this.colors = colors.clone(); this.kinds = kinds.clone();
    }

    public int size() { return bottoms.length; }
    public int offset(int column) { return offsets[column]; }
    public int end(int column) { return offsets[column + 1]; }
    public int bottom(int span) { return bottoms[span]; }
    public int top(int span) { return tops[span]; }
    public int color(int span) { return colors[span]; }
    public int kind(int span) { return kinds[span]; }
    public long key() { return key(chunkX, chunkZ); }
    public static long key(int x, int z) { return (x & 0xffffffffL) | ((long) z << 32); }
    public static int x(long key) { return (int) key; }
    public static int z(long key) { return (int) (key >> 32); }
    public DhGroundObjectChunk withRevision(long next) {
        return new DhGroundObjectChunk(chunkX, chunkZ, minY, maxY, next, offsets, bottoms, tops, colors, kinds);
    }
    /** A material-only edit is a change too. Revision is deliberately not part of content identity. */
    public boolean sameContent(DhGroundObjectChunk other) {
        return other != null && chunkX == other.chunkX && chunkZ == other.chunkZ && minY == other.minY && maxY == other.maxY
                && Arrays.equals(offsets, other.offsets) && Arrays.equals(bottoms, other.bottoms)
                && Arrays.equals(tops, other.tops) && Arrays.equals(colors, other.colors) && Arrays.equals(kinds, other.kinds);
    }
}
