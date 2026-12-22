package com.yourname.radaraddon.world;

import net.minecraft.world.phys.AABB;

/** No world writes. Run on the mapped MC classpath. */
public final class PressureCheck {
    static int count;
    static void check(boolean ok) { if (!ok) throw new AssertionError(count); count++; }

    public static void main(String[] args) {
        check(FlightLoadWindow.predictionFraction(0) == 1.0);
        check(FlightLoadWindow.predictionFraction(1) == .5);
        check(FlightLoadWindow.predictionFraction(2) * 2 * 20 == 5);
        FlightLoadWindow load = new FlightLoadWindow();
        long tick = 50_000_000L, now = tick;
        check(load.read(now) == 0);
        for (int i = 0; i < 100; i++) {
            load.finish(now, 12_000_000, 0, 80, 100);
            check(load.read(now + tick) == 0);
            now += tick;
        }
        check(load.read(now + tick) == 1);
        check(load.read(now + 66_000_000_000L) == 2);
        now += 66_000_000_000L;
        load.finish(now, 12_000_000L, 0, 80, 100);
        check(load.read(now) == 2);
        for (int i = 0; i < 40; i++) {
            load.finish(now += tick, 12_000_000L, 0, 80, 100);
            check(load.read(now) == 2 - (i + 1) / 20);
        }
        for (int i = 0; i < 18; i++) load.finish(now += tick, 10, 0, 97, 100);
        check(load.read(now) == 2);
        load.reset();
        check(load.read(now) == 0);
        load.finish(now, 10, 0, 99, 100);
        check(load.read(now) == 0);
        load.finish(now += tick, 10, 2, 50, 100);
        check(load.read(now) == 2);
        load.reset();
        for (int i = 0; i < 3; i++) load.finish(now += tick, 46_000_000L, 0, 50, 100);
        check(load.read(now) == 2);
        AABB body = new AABB(-16, 71.1, -32.01, -15.4, 72.9, -31.41);
        for (int x=-32; x<=32; x++) for (int z=-32; z<=32; z++) {
            check(FlightSweepBounds.includes(body, body.expandTowards(x, -1.3, z)));
        }
        check(!FlightSweepBounds.includes(body, body.inflate(3)));
        check(!FlightSweepBounds.includes(body, body.move(4,0,0)));
        check(!FlightSweepBounds.includes(body, body.expandTowards(33,0,0)));
        check(!FlightSweepBounds.includes(body, body.move(Double.NaN, 0, 0)));
        System.out.println("PASS pressure & sweep checks=" + count);
    }
}
