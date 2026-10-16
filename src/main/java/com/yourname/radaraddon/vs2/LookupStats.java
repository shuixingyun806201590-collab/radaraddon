package com.yourname.radaraddon.vs2;

import java.util.concurrent.atomic.LongAdder;

/** Process-local ship-lookup counters. Not saved. Reset on server stop. */
public final class LookupStats {
    private static final LongAdder PRECHECKED = new LongAdder();
    private static final LongAdder CACHE_HIT = new LongAdder();
    private static final LongAdder REFLECT = new LongAdder();
    private static final LongAdder LOADED = new LongAdder();

    private LookupStats() {}

    public static void prechecked() {
        PRECHECKED.increment();
    }

    public static void cacheHit() {
        CACHE_HIT.increment();
    }

    public static void reflectCall() {
        REFLECT.increment();
    }

    public static void loadedCall() {
        LOADED.increment();
    }

    public static void reset() {
        PRECHECKED.reset();
        CACHE_HIT.reset();
        REFLECT.reset();
        LOADED.reset();
    }

    public static String report() {
        long pre = PRECHECKED.sum();
        long hit = CACHE_HIT.sum();
        long ref = REFLECT.sum();
        long loaded = LOADED.sum();
        long denom = pre + ref;
        String ratio = denom <= 0 ? "n/a" : String.format("%.4f", pre / (double) denom);
        return "vslookup prechecked=" + pre
                + " cacheHit=" + hit
                + " reflectCalls=" + ref
                + " loadedCalls=" + loaded
                + " prechecked/(prechecked+reflect)=" + ratio
                + " " + ShipyardBand.status();
    }
}
