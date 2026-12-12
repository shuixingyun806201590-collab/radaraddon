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
        if (pressure || focused || !Double.isFinite(ms) || ms < 0 || ms > 24) return 0;
        return (long) Math.min(20_000_000, (38 - ms) * 1_000_000);
    }
    static int blocks(int configured,boolean idle) {
        return idle && configured==128 ? 4000 : configured;
    }
}
