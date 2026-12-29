package com.yourname.radaraddon.cannon;

import java.util.Arrays;

/** A single camera's recoil envelope. Angles are degrees, distances world blocks, time game ticks. */
public final class CannonShake {
    // Longest pending wave is 3 ticks away and lasts 10. Group only equal-length pulses:
    // a quiet distant 75 must not stretch a loud 20's two-tick kick into a ten-tick one.
    private static final int SLOTS = 16, LONGEST = 10;
    private final long[] starts = new long[SLOTS];
    private final double[][] levels = new double[SLOTS][LONGEST+1];
    private long end;

    public static int near(int mm) {
        return switch (mm) {
            case 12 -> 4;
            case 20 -> 6;
            case 30 -> 8;
            case 40 -> 12;
            case 57 -> 16;
            case 75 -> 20;
            default -> 0;
        };
    }

    public static int far(int mm) {
        return switch (mm) {
            case 12 -> 16;
            case 20 -> 24;
            case 30 -> 36;
            case 40 -> 52;
            case 57 -> 68;
            case 75 -> 88;
            default -> 0;
        };
    }

    public static int duration(int mm, boolean burst) {
        int ticks = switch (mm) {
            case 12 -> 1;
            case 20 -> 2;
            case 30 -> 3;
            case 40 -> 5;
            case 57 -> 7;
            case 75 -> 10;
            default -> 0;
        };
        return burst ? (ticks+1)/2 : ticks;
    }

    public static int delay(double distance) {
        return distance <= 20 ? 0 : distance <= 40 ? 1 : distance <= 60 ? 2 : 3;
    }

    public static double cabinGain(boolean seatedOnShip, boolean inside, boolean directSight) {
        return !seatedOnShip ? 1 : directSight ? .065 : inside ? .22 : 1;
    }

    /** Small guns differ by volley. The large muzzle brakes vent more energy out to the sides. */
    public static double strength(int mm, int volley, boolean burst, double distance, double broadside) {
        if (!(distance >= 0 && distance < far(mm)) || !Double.isFinite(broadside)) return 0;
        double side = Math.max(0, Math.min(1, broadside));
        double peak = switch (mm) {
            case 12 -> .22 + .08 * side;
            case 20 -> volley > 1 ? .65 : .45;
            case 30 -> volley > 2 ? 1.40 : volley > 1 ? 1.15 : .90;
            case 40 -> 2.0 + .4 * side;
            case 57 -> 3.0 + .5 * side;
            case 75 -> 4.2 + .8 * side;
            default -> 0;
        };
        double u = Math.max(0, (distance - near(mm)) / (far(mm) - near(mm)));
        return peak * (burst ? .7 : 1) * (1 - u*u*(3-2*u));
    }

    public void push(long at, int ticks, double level) {
        if (ticks < 1 || ticks > LONGEST || !(level > 0) || !Double.isFinite(level)) return;
        int i = (int)at & (SLOTS-1);
        if (starts[i] != at) {
            Arrays.fill(levels[i], 0);
            starts[i] = at;
        }
        levels[i][ticks] = Math.min(6, Math.max(levels[i][ticks], level));
        end = Math.max(end, at + ticks);
    }

    public boolean expired(long now) { return now >= end; }

    public void clear() {
        for (double[] row : levels) Arrays.fill(row, 0);
        end = 0;
    }

    /** Quick rise, then ease the lens back to zero. An overlapping wave cannot reset an older peak. */
    public double sample(double now) {
        double result = 0;
        for (int i = 0; i < SLOTS; i++) {
            double age = now - starts[i];
            if (!(age > 0 && age < LONGEST)) continue;
            for (int length = 1 + (int)age; length <= LONGEST; length++) {
                double level = levels[i][length];
                if (level <= result) continue;
                double rise = Math.min(.85, length*.3);
                double u = (age - rise) / (length - rise);
                double envelope = age < rise ? Math.sin(age / rise * Math.PI/2) : (1-u*u)*(1-u*u)*(1-u*u);
                result = Math.max(result, level*envelope);
            }
        }
        return result;
    }

    /** A shared oscillator keeps the roll continuous even when a new barrel overtakes the first. */
    public static double roll(double now, double amplitude) {
        return amplitude * .16 * Math.sin(now * 2.72);
    }
}
