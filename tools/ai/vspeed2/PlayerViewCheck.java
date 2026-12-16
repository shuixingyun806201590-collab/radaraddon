package com.yourname.radaraddon.world;

/** No game classes. Test the actual admission signal separately from legacy 3D classification. */
public final class PlayerViewCheck {
    private static final long STEP = 50_000_000L;
    private static final long LINGER = 2_000_000_000L;
    private static int checks;

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }

    private static RiderTrack track(double x, double y, double z, double threshold, boolean expected) {
        RiderTrack rider = new RiderTrack();
        for (int i = 0; i <= 20; i++) {
            long now = i * STEP;
            rider.add(now, x * i / 20, y * i / 20, z * i / 20);
            rider.sampleView(threshold, 0, 0, i, LINGER, 40);
            check(rider.earlyView(now, i) == (expected && i >= 8), "motion at " + x + "/" + y + "/" + z + " step " + i);
        }
        return rider;
    }

    private static boolean seated(RiderTrack rider, int tick, double speed) {
        rider.brakeSampleTick = tick;
        rider.add(tick * STEP, 0, 0);
        boolean slowing = rider.braking(7, speed, 0, 0, 100, true);
        rider.sampleView(50, speed, 0, tick, LINGER, 40);
        return slowing;
    }

    private static void checkRecovery() {
        RiderTrack flight = new RiderTrack();
        for (int i = 0; i < 45; i++) seated(flight, i, 110);
        for (int i = 45; i < 47; i++) check(!seated(flight, i, 55), "braking too early");
        check(seated(flight, 47, 55), "same high-speed braking trigger");
        flight.needsRecoveryPosition = true;
        check(!flight.earlyView(47 * STEP, 47), "allow existing local recovery");
        flight.needsRecoveryPosition = false;
        check(flight.earlyView(47 * STEP, 47), "resume while still cruising");
        for (int i = 48; i < 51; i++) seated(flight, i, 0);
        check(!flight.earlyView(50 * STEP, 50), "halt after approach");
        RiderTrack medium = new RiderTrack();
        seated(medium, 0, 60);
        seated(medium, 1, 0);
        seated(medium, 2, 0);
        check(medium.earlyView(2 * STEP, 2), "do not release on two samples");
        seated(medium, 3, 0);
        check(!medium.earlyView(3 * STEP, 3), "halt after medium flight");
        seated(medium, 4, 60);
        check(medium.earlyView(4 * STEP, 4), "restart after halt");
    }

    public static void main(String[] args) {
        checkRecovery();
        track(40, 0, 0, 50, false);
        track(49.99, 0, 0, 50, false);
        RiderTrack rider = track(30, 0, 40, 50, true);
        check(!rider.faster(100) && rider.faster(30), "legacy thresholds");
        check(rider.earlyView(61 * STEP, 60), "tick linger inclusive");
        check(rider.earlyView(60 * STEP, 61), "wall linger inclusive");
        check(!rider.earlyView(61 * STEP, 61), "expired");
        track(-50, 0, 0, 50, true);
        track(45, 45, 0, 50, false);
        check(track(0, 90, 0, 50, false).faster(100), "vertical 3D preserved");
        track(60, 0, 0, 70, false);
        track(60, 0, 0, 0, false);
        RiderTrack seat = new RiderTrack();
        seat.add(0, 0, 0);
        seat.sampleView(50, 49.99, 0, 1, LINGER, 40);
        check(!seat.earlyView(0, 1), "below carrier threshold");
        seat.sampleView(50, 30, -40, 1, LINGER, 40);
        check(seat.earlyView(0, 1), "carrier direct");
        seat.sampleView(0, 100, 0, 2, LINGER, 40);
        check(!seat.earlyView(0, 2), "disabled");
        seat.sampleView(50, 100, 0, 2, LINGER, 40);
        seat.forget();
        check(!seat.earlyView(0, 3), "dimension reset");
        for (int i = 0; i <= 30; i++) {
            seat.add(STEP*i, i < 10 ? 0 : 1000, 0);
            seat.sampleView(50, 0, 0, i, LINGER, 40);
            check(!seat.earlyView(STEP*i, i), "teleport");
        }
        System.out.println("PASS view hold " + checks);
    }
}
