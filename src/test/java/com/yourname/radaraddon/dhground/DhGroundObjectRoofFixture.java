package com.yourname.radaraddon.dhground;

import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import static com.yourname.radaraddon.dhground.DhGroundObjectChunk.*;

/** The DH packed column layout, with its palette already resolved. */
public final class DhGroundObjectRoofFixture {
    public static final int AIR = 0, MIN = -64;
    public final DhGroundObjectRoof page = new DhGroundObjectRoof(0, MIN);
    private final Int2LongOpenHashMap palette = new Int2LongOpenHashMap();

    public DhGroundObjectRoofFixture() {
        palette.put(AIR, 1L << 32);
        palette.put(LEAVES, LEAVES << 24 | 0x529b37);
        palette.put(SOLID, SOLID << 24 | 0x826b55);
        palette.put(WATER, WATER << 24 | 0x3344bb);
    }

    public static long run(int kind, int low, int high, int light) {
        return (long)light << 56 | (long)(low - MIN) << 44 | (long)(high - low) << 32 | kind;
    }

    public boolean column(int x, int z, long... runs) throws ReflectiveOperationException {
        return page.column(x * 64 + z, LongArrayList.wrap(runs), 319,
                id -> { throw new AssertionError("Unexpected palette id " + id); }, palette);
    }
}
