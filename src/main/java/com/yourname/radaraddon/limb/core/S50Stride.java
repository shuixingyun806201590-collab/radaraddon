package com.yourname.radaraddon.limb.core;

import static com.yourname.radaraddon.limb.core.CorePlanner.smooth;

/** Long ground strokes of an intact S50. All times are on the planner clock, never the render clock. */
final class S50Stride {
    private final boolean[] moving = new boolean[4];
    private double lifted = Double.NEGATIVE_INFINITY, landed = Double.NEGATIVE_INFINITY, duration = 1;
    private int diagonal;
    double heave, roll, pitch;

    void start(int leg, int group, double time, double swing, boolean march) {
        moving[leg] = march;
        if (march) {
            lifted = time;
            duration = swing;
            diagonal = group;
        }
    }

    void plant(int leg, double now) {
        // Both pads share one suspension impulse, including a slightly late second pad.
        if (moving[leg] && now - landed > .20) landed = now;
        moving[leg] = false;
    }

    boolean moving(int leg) { return moving[leg]; }

    double[] swing(double[] a, double[] b, double u, double clearance, double[] outward) {
        // Short coil, extension, hold at full reach, then a fast but eased compression.
        double reach = smooth((u - .10) / .53);
        double travel = reach - .045 * smooth(u / .13) * (1 - reach);
        double drop = smooth((u - .65) / .35);
        double high = smooth((u - .025) / .49) * (1 - drop * drop);
        double bow = .38 * high * (1 - smooth((u - .55) / .35));
        return new double[] {a[0] + (b[0] - a[0]) * travel + bow * outward[0],
                a[1] + (b[1] - a[1]) * reach + high * clearance,
                a[2] + (b[2] - a[2]) * travel + bow * outward[2]};
    }

    void suspension(double now, double weight) {
        // Counterbalance the raised diagonal, then dip and recover only on confirmed contact.
        double u = (now - lifted) / duration;
        double transfer = smooth(u / .46) * (1 - smooth((u - .64) / .36));
        double age = now - landed;
        double dip = smooth(age / .10) * (1 - smooth((age - .10) / .20));
        double rebound = smooth((age - .15) / .15) * (1 - smooth((age - .30) / .22));
        heave = weight * (.235 * transfer - .33 * dip + .09 * rebound);
        roll = weight * (diagonal == 0 ? .031 : -.031) * transfer;
        pitch = weight * (.035 * transfer + .017 * dip - .020 * rebound);
    }
}
