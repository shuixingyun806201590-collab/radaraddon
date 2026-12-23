package com.yourname.radaraddon.dhground;

public final class GuardCheck {
    static long time;
    static void sample(long physical, long commit, long used, boolean expected) {
        time += 500_000_000L;
        DhGroundMemoryGuard.publish(time, physical, commit, used, 1000);
        if (DhGroundMemoryGuard.emergency() != expected)
            throw new AssertionError(DhGroundMemoryGuard.status());
    }
    public static void main(String[] args) {
        DhGroundMemoryGuard.clear();
        sample(-1, -1, 100, false);
        sample(6355, 7, 100, true);
        sample(6419, 11, 100, true);
        sample(6419, 1300, 100, true);
        sample(6419, 1537, 100, false);
        sample(635, 9000, 100, true);
        sample(990, 9000, 100, true);
        sample(1025, 9000, 100, false);
        DhGroundMemoryGuard.clear();
        sample(-1, -1, 975, false);
        sample(-1, -1, 975, false);
        sample(-1, -1, 975, true);
        sample(-1, -1, 925, true);
        sample(-1, -1, 919, false);
        for (int i = 0; i < 16; i++) sample(4000, 9000, 120, false);
        if (DhGroundMemoryGuard.pressure() != 0) throw new AssertionError("stuck in pressure");
        System.out.println("PASS commit, RAM, sustained heap, hysteresis, reset and recovery");
    }
}
