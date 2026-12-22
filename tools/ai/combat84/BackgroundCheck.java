package com.yourname.radaraddon.campaign;

public final class BackgroundCheck {
    private static int n;
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("background " + n);
        n++;
    }

    public static void main(String[] args) {
        long ms = 1_000_000;
        for (int i = 0; i < 1024; i++) {
            long bytes = (long)i << 20;
            check(CityPlanningSlice.charge(ms, bytes, 0, 10 * ms) == 0);
            long mild = CityPlanningSlice.charge(ms, bytes, 1, 0);
            long strong = CityPlanningSlice.charge(ms, bytes, 2, 0);
            check(mild >= ms && strong >= mild && strong <= 120 * ms);
        }
        check(CityPlanningSlice.charge(300 * ms, 1024L, 2, 100 * ms) == 0);
        check(CityPlanningSlice.charge(4 * ms, -1, 2, 0) == 12 * ms);
        check(CityPlanningSlice.charge(4 * ms, Long.MAX_VALUE, 2, 0) == 120 * ms);
        CityPlanningSlice slice = new CityPlanningSlice();
        Thread.currentThread().interrupt();
        slice.run();
        check(Thread.interrupted());
        System.out.println("PASS planner budget " + n);
    }
}
