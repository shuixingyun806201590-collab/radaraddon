package com.yourname.radaraddon.world;

public final class CatchUpCheck {
    public static void main(String[] args) {
        long ms = 1_000_000, now = 100 * ms;
        FlightLoadWindow window = new FlightLoadWindow();
        window.finish(now, 10 * ms, 0, 10, 100);
        window.finish(now += 912 * ms, 889 * ms, 0, 10, 100);
        for (int i = 0; i < 20; i++) {
            window.finish(now += 26 * ms, 12 * ms, 0, 10, 100);
            if (window.read(now) != 2) throw new AssertionError("premature cooldown");
        }
        for (int i = 0; i < 30; i++) {
            window.finish(now += 50 * ms, 12 * ms, 0, 10, 100);
            if (window.read(now) != (i < 9 ? 2 : i < 29 ? 1 : 0)) throw new AssertionError(i);
        }
        window.reset();
        if (window.read(now + 5_000 * ms) != 0) throw new AssertionError("reset");
        System.out.println("PASS catch-up 51");
    }
}
