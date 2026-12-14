package com.yourname.radaraddon.dhground.client;

/** Pure policy for the experimental landing scheduler; no game/GL dependencies. */
final class DhGroundUploadPacer {
    static final long TRANSITION_NS=2_000_000_000L;
    static final long SEVERE_RECOVERY_NS=160_000_000L, CRUISE_RECOVERY_NS=60_000_000L;
    private DhGroundUploadPacer() {}
    static boolean transition(int oldTier,int newTier,double oldSpeed,double newSpeed) {
        return newTier<oldTier || (oldSpeed>=40 && newSpeed<=oldSpeed*0.75);
    }
    static boolean pressured(long last,long median,boolean transition) {
        if(last<=0) return false;
        return (transition && (last>=33_000_000L || median>=33_000_000L))
            || (median>0 && last>=50_000_000L && last>=median*1.5);
    }
    static long recoveryHold(long last,long median,double speed,int backlog) {
        if(last>=80_000_000L) return SEVERE_RECOVERY_NS;
        if(median>0 && speed>=250 && backlog>0 && last>=33_000_000L && last>=median*1.6) return CRUISE_RECOVERY_NS;
        return 0;
    }
    // Stable slow frames are invisible to a spike-only detector. Leave headroom
    // for the rest of the frame and keep round-robin progress through all lanes.
    static boolean sustained(long last, long median) {
        return last >= 20_000_000L && median >= 20_000_000L;
    }
    static long budget(long normal,long spent) {
        return Math.max(250_000L,Math.min(normal,1_000_000L-Math.max(0,spent)));
    }
    // Moderate chronic pressure: keep DH reads making progress at a reduced
    // rate instead of repeatedly feeding its database while the client is late.
    static boolean limitedDh(long last, long median) {
        return last >= 50_000_000L || median >= 33_000_000L;
    }
    static long dhInterval(boolean limited) { return limited ? 2_000_000_000L : 1_000_000_000L; }
    static long dhBudget(boolean limited) { return limited ? 40_000_000L : 250_000_000L; }
    static int dhColumns(boolean limited) { return limited ? 64 : 1024; }
    // The worst flight workload is near terrain, not at orbital altitude.
    static boolean lowCruise(double height, double speed) {
        return lowCruise(height,speed,false);
    }
    static boolean lowCruise(double height,double speed,boolean active) {
        return height < (active ? 640 : 512) && speed >= (active ? 55 : 80);
    }
    static boolean cruisePressure(boolean cruise, long last, long median, int pending) {
        return cruise && (last >= 25_000_000L || median >= 22_000_000L || pending >= 128);
    }
    static int requestLimit(boolean pressure, int pending) {
        return Math.max(0, Math.min(pressure ? 32 : 128, (pressure ? 128 : 512) - pending));
    }
    // Reserve a portion for the atomic colour flush; never defer already written atlas data.
    static long laneBudget(long budget,long flushEstimate) {
        if(budget<=0 || flushEstimate<=0) return budget;
        long floor=Math.min(budget,250_000L);
        long reserve=Math.min(flushEstimate,Math.min(budget/2,budget-floor));
        return budget-reserve;
    }
    static long flushEstimate(long previous,long actual) {
        if(actual<=0) return previous;
        long measured=Math.min(20_000_000L,actual);
        return previous<=0?measured:Math.max(measured,(previous*7+measured)/8);
    }
    static int next(int lane) { return (lane+1)%3; }
    static int next(int lane, int lanes) { return (lane+1)%lanes; }
}

