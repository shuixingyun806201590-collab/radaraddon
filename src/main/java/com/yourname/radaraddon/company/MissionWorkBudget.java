package com.yourname.radaraddon.company;

/** Shared server slice for both placement and withdrawal. No tickets or level references. */
final class MissionWorkBudget {
    static final int WRITES=256, STEPS=512;
    static final long SLICE_NS=1_800_000L;
    private static long tick=Long.MIN_VALUE;
    private static MissionWorkBudget slice;
    private final long until;
    int writes, steps;

    MissionWorkBudget(long until) { this.until=until; }

    static MissionWorkBudget at(long now) {
        if (tick!=now || slice==null) {
            tick=now;
            slice=new MissionWorkBudget(System.nanoTime()+SLICE_NS);
        }
        return slice;
    }

    boolean available() {
        if (steps>=STEPS || writes>=WRITES || System.nanoTime()>=until) return false;
        steps++;
        return true;
    }
}
