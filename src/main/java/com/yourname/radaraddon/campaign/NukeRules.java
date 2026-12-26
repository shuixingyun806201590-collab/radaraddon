package com.yourname.radaraddon.campaign;

/** Shared by server logic and client mesh workers. All times are campaign ticks. */
public final class NukeRules {
    public static final long DURATION = 3L * 60 * 60 * 20;
    public static final int FADE = 10 * 60 * 20;
    private NukeRules() {}

    public static int phase(long remaining) {
        return remaining <= 0 ? 0 : remaining > DURATION * 2 / 3 ? 1 : 2;
    }

    public static double decay(long remaining) {
        return remaining >= FADE ? 1 : remaining <= 0 ? 0 : smooth(remaining / (double) FADE);
    }

    public static double radial(double dx, double dz, double radius) {
        double squared = dx * dx + dz * dz;
        if (!(radius > 0 && squared < radius * radius)) return 0;
        return smooth(1 - Math.sqrt(squared) / radius);
    }

    private static double smooth(double x) {
        return x * x * (3 - 2 * x);
    }
}
