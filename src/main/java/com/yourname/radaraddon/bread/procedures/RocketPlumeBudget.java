package com.yourname.radaraddon.bread.procedures;

/** Cosmetic prefilter. The long-lived smoke still needs its shared lifetime reservation. */
final class RocketPlumeBudget {
    static final int CORE = 1, SMOKE = 2;

    private RocketPlumeBudget() {}

    // The fallback emits two puffs every tick before the shared spacing checks.
    // Beyond 96 m that budget already thins by phase, so do not add an age gate there.
    static int fallbackSmoke(int age, double distanceSquared, int pressure) {
        if (pressure == 0 || age < 3) return 2;
        return pressure >= 2 && distanceSquared <= 96 * 96 && (age & 1) != 0 ? 0 : 1;
    }

    static int mask(long tick, int age, int phase, double distanceSquared, int pressure) {
        boolean smoke = (age & 1) == 0;
        if (pressure == 0 || age < 3) return smoke ? CORE | SMOKE : CORE;

        // Keep the full close-up core. Longer intervals still overlap its five-tick lifetime.
        boolean close = distanceSquared <= 96 * 96;
        int interval = close ? 1 : pressure == 1 ? 2 : 3;
        int mask = interval == 1 || Math.floorMod(tick + phase, interval) == 0 ? CORE : 0;
        if (!smoke) return mask;

        // The eligibility period beyond 96 m is already 2/4/6 ticks. Thin accepted
        // phases only, so a second modulo test cannot starve a whole emitter.
        int stride = pressure == 1 ? 2 : 3;
        long cycle = close ? (age >> 1) + (long) phase :
                Math.floorDiv(tick + phase, distanceSquared > 800 * 800 ? 6 : distanceSquared > 256 * 256 ? 4 : 2);
        return Math.floorMod(cycle, stride) == 0 ? mask | SMOKE : mask;
    }
}
