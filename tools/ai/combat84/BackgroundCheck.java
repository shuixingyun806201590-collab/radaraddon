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
            check(mild >= ms && strong >= mild && strong == Math.max(3 * ms, i * 62_500_000L - ms));
        }
        check(CityPlanningSlice.charge(300 * ms, 1024L, 2, 100 * ms) == 0);
        check(CityPlanningSlice.charge(4 * ms, -1, 2, 0) == 12 * ms);
        check(CityPlanningSlice.charge(4 * ms, Long.MAX_VALUE, 2, 0) == Long.MAX_VALUE - 4 * ms);
        check(CityPlanningSlice.charge(ms, 128L << 20, 2, 0) == 7999 * ms);
        check(CityPlanningSlice.charge(ms, 16L << 30, 2, ms) == 1024000 * ms);
        check(CityPlanningSlice.charge(ms, 16L << 20, 2, Long.MAX_VALUE) == Long.MAX_VALUE);
        check(CityPlanningSlice.heapPressure(71, 100) == 0);
        check(CityPlanningSlice.heapPressure(72, 100) == 1);
        check(CityPlanningSlice.heapPressure(85, 100) == 2);
        CityPlanningSlice slice = new CityPlanningSlice();
        Thread.currentThread().interrupt();
        slice.run();
        check(Thread.interrupted());
        System.out.println("PASS planner budget " + n);
    }
}
