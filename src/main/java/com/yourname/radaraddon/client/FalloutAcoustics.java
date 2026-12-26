package com.yourname.radaraddon.client;

/** Client ticks. No gameplay or campaign-clock side effects. */
final class FalloutAcoustics {
    private FalloutAcoustics() {}

    static int delay(double metres) {
        return (int)Math.max(1, Math.min(120, Math.ceil(metres / 17.0)));
    }

    static float force(double metres) {
        return (float)(4.65 / (1.0 + metres / 440.0));
    }

    /** Inverse CDF with all mass at >=3 folded into three. No loops, no deferred backlog. */
    static int clicks(float dose, double draw) {
        if (!(dose > 0)) return 0;
        double level = Math.min(1, dose);
        double lambda = (3 + 61 * level * level) / 20;
        double zero = Math.exp(-lambda);
        if (draw < zero) return 0;
        if (draw < zero * (1 + lambda)) return 1;
        return draw < zero * (1 + lambda + .5 * lambda * lambda) ? 2 : 3;
    }
}
