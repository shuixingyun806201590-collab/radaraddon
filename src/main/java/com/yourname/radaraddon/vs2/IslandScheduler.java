package com.yourname.radaraddon.vs2;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/** A short-lived server decision, checked again against the current native island. */
final class IslandScheduler {
    private static volatile Map<Long,Integer> targets = Map.of();
    private static volatile long expires;
    private static final LongAdder reduced = new LongAdder(), saved = new LongAdder();
    private static int pressure, rising, falling;
    static int pressure() { return pressure; }
    static long reduced() { return reduced.sum(); }
    static long saved() { return saved.sum(); }
    static int candidates() { return targets.size(); }
    static boolean active() { return !targets.isEmpty() && System.nanoTime()-expires < 0; }
    static void cancel(long id) {
        var map = targets;
        if (!map.isEmpty()) map.remove(id);
    }
    static void reset() {
        targets = Map.of();
        pressure = rising = falling = 0;
        reduced.reset();
        saved.reset();
    }
    static void publish(Map<Long,Integer> plan) {
        targets = plan.isEmpty() ? Map.of() : new ConcurrentHashMap<>(plan);
        expires = System.nanoTime()+450_000_000L;
    }
    // Once a second. Escalate one tier per three consecutive samples and recover after eight.
    static int update(int requested) {
        rising = requested > pressure ? rising+1 : 0;
        falling = requested < pressure ? falling+1 : 0;
        if (rising >= 3) { pressure++; rising=0; }
        if (falling >= 8) { pressure--; falling=0; }
        return pressure;
    }
    static int tier(double distance, double speed, double spin, int pressure) {
        if (!(distance > 72 && speed >= 0 && speed < 6 && spin >= 0 && spin < 0.08) || pressure <= 0) return 0;
        if (distance > 320 && speed < 1 && spin < 0.01 && pressure >= 3) return 4;
        if (distance > 160 && speed < 3 && spin < 0.04 && pressure >= 2) return 8;
        return 12;
    }
    static int choose(long id, int base, double dt) {
        if (!active() || base < 5 || !(dt > 0 && dt <= 0.025001)) return base;
        Integer budget = targets.get(id);
        if (budget == null || budget < 4 || budget >= base) return base;
        reduced.increment();
        saved.add(base-budget);
        return budget;
    }
}
