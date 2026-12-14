package com.yourname.radaraddon.campaign;

/** Bounds for extra work only. The existing low-flight and server budgets still apply. */
final class MainlandBudget {
    private MainlandBudget(){}
    static boolean canSearch(double ms){return Double.isFinite(ms)&&ms>=0&&ms<36;}
    static boolean spare(double ms,boolean pressure,boolean focused) {
        return !pressure && !focused && Double.isFinite(ms) && ms>=0 && ms<20;
    }
    static boolean recovery(int tick,double ms,boolean pressure){
        return Math.floorMod(tick,6)==2 && ms>24 && ms<=32 && !pressure;
    }
    // One deadline for the entire overworld event, never one per town.
    static long cityNanos(double ms, boolean pressure, boolean focused) {
        if (pressure || focused || !Double.isFinite(ms) || ms < 0 || ms > 32) return 0;
        if (ms > 24) return (long) Math.min(6_000_000, (36 - ms) * 1_000_000);
        return (long) Math.min(20_000_000, (38 - ms) * 1_000_000);
    }
    // Reserve at least 12 ms for the remainder of the server tick. Never borrow
    // from the next tick or enlarge the previous 20 ms placement slice.
    static long remaining(long requested, long elapsed, long previous) {
        long ceiling = previous >= 50_000_000L ? 2_000_000L : requested;
        return Math.max(0, Math.min(Math.min(requested, ceiling), 38_000_000L - Math.max(0, elapsed)));
    }
    static int width(double ms, long elapsed, long previous, boolean pressure) {
        if (pressure || previous >= 38_000_000L || elapsed >= 28_000_000L
                || !Double.isFinite(ms) || ms < 0 || ms >= 20) return 1;
        return ms < 12 && elapsed < 16_000_000L ? 4 : 2;
    }
    static int roadBlocks(int configured, boolean spare) {
        return spare && configured == 160 ? 1600 : configured;
    }
    static int shapeSteps(boolean spare) { return spare ? 64 : 16; }
    static int blocks(int configured,boolean idle) {
        return idle && configured==128 ? 40000 : configured;
    }
}
