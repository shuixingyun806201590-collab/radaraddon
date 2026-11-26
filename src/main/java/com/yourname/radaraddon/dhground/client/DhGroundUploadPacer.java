package com.yourname.radaraddon.dhground.client;

/** Pure policy for the experimental landing scheduler; no game/GL dependencies. */
final class DhGroundUploadPacer {
    static final long TRANSITION_NS=2_000_000_000L;
    static final long RECOVERY_NS=250_000_000L;
    private DhGroundUploadPacer() {}
    static boolean transition(int oldTier,int newTier,double oldSpeed,double newSpeed) {
        return newTier<oldTier || (oldSpeed>=40 && newSpeed<=oldSpeed*0.75);
    }
    static boolean pressured(long last,long median,boolean transition) {
        if(last<=0) return false;
        return (transition && (last>=33_000_000L || median>=33_000_000L))
            || (median>0 && last>=50_000_000L && last>=median*1.5);
    }
    static boolean recoveryTrigger(long last,long median,double speed,int backlog) {
        return last>=80_000_000L || (speed>=250 && backlog>0 && last>=24_000_000L && last>=median*1.6);
    }
    static long budget(long normal,long spent) {
        return Math.max(250_000L,Math.min(normal,1_000_000L-Math.max(0,spent)));
    }
    static int next(int lane) { return (lane+1)%3; }
}
