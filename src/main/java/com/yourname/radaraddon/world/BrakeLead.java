package com.yourname.radaraddon.world;

/** A single forward natural ticket may be advanced during a sustained, straight physical deceleration. */
final class BrakeLead {
    private static final int SAMPLES = 40;
    private final long[] times = new long[SAMPLES];
    private final double[] speeds = new double[SAMPLES], dx = new double[SAMPLES], dy = new double[SAMPLES], dz = new double[SAMPLES];
    private int seat = -1, highTicks, count, next, traced;
    private boolean armed, used;
    private double minimum, headingX, headingY, headingZ;

    void reset() {
        seat = -1;
        count = next = highTicks = traced = 0;
        armed = used = false;
    }

    boolean valid() { return used; }

    boolean traceSkipped() {
        if (traced >= 3) return false;
        traced++;
        return true;
    }

    void used(double vx, double vz) { used(vx,0,vz); }

    void used(double vx, double vy, double vz) {
        minimum = Math.hypot(Math.hypot(vx,vy), vz);
        headingX = vx / minimum;
        headingY = vy / minimum;
        headingZ = vz / minimum;
        used = true;
        armed = false;
    }

    double distance(int currentSeat, double vx, double vz, double threshold, long now) { return distance(currentSeat,vx,0,vz,threshold,now); }

    double distance(int currentSeat, double vx, double vy, double vz, double threshold, long now) {
        double speed = Math.hypot(Math.hypot(vx,vy), vz);
        if (currentSeat != seat || currentSeat < 0 || !Double.isFinite(speed)) {
            reset();
            if (currentSeat < 0 || !Double.isFinite(speed)) return 0;
            seat = currentSeat;
        }
        if (used && (speed > minimum * 1.1 + 1 || (speed >= 2 && vx * headingX + vy * headingY + vz * headingZ < .975 * speed))) used = false;
        if (used) minimum = Math.min(minimum, speed);
        if (speed >= 1.5 * threshold) {
            if (highTicks < SAMPLES && ++highTicks == SAMPLES) {
                armed = true;
                traced = 0;
            }
        } else highTicks = 0;
        if (speed < .65 * threshold) armed = false;
        if (count == 0 || now - times[(next + SAMPLES - 1) % SAMPLES] >= 30_000_000L) {
            times[next] = now;
            speeds[next] = speed;
            dx[next] = speed == 0 ? 0 : vx / speed;
            dy[next] = speed == 0 ? 0 : vy / speed;
            dz[next] = speed == 0 ? 0 : vz / speed;
            count = Math.min(SAMPLES, count + 1);
            next = (next + 1) % SAMPLES;
        }
        if (used || !armed || speed > 1.35 * threshold || speed < .65 * threshold) return 0;
        int recent = -1, older = -1;
        for (int i = 1; i <= count; i++) {
            int idx = (next + SAMPLES - i) % SAMPLES;
            long age = now - times[idx];
            if (recent < 0 && age >= 450_000_000L) recent = idx;
            if (age >= 900_000_000L) { older = idx; break; }
        }
        if (recent < 0 || older < 0 || recent == older || now - times[recent] > 700_000_000L || times[recent] - times[older] > 700_000_000L) return 0;
        if (vx * dx[recent] + vy * dy[recent] + vz * dz[recent] < .975 * speed || vx * dx[older] + vy * dy[older] + vz * dz[older] < .975 * speed) return 0;
        double rate = (speeds[recent] - speed) / ((now - times[recent]) * 1e-9);
        double previous = (speeds[older] - speeds[recent]) / ((times[recent] - times[older]) * 1e-9);
        double slow = Math.min(rate, previous);
        if (slow < 12 || Math.max(rate, previous) > Math.max(2 * slow, slow + 14)) return 0;
        double decel = (speeds[older] - speed) / ((now - times[older]) * 1e-9);
        double horizon = Math.min(2 + Math.max(0, (speed - threshold) / decel), speed / decel);
        // Centre the returning ticket two chunks past the projected feet; FULL extends two chunks in each direction.
        // Tickets are columns: project the 3D braking distance back onto XZ.
        double horizontal = Math.hypot(vx,vz);
        return horizontal < 1e-6 ? 0 : (speed * horizon - .5 * decel * horizon * horizon) * horizontal / speed + 32;
    }

    /** Travel time at current velocity until the passenger first enters the ticket's actual five-by-five FULL area. */
    static boolean ahead(double feetX, double feetZ, double vx, double vz, int x, int z) {
        double near = 0, far = Double.POSITIVE_INFINITY;
        for (int axis = 0; axis < 2; axis++) {
            double pos = axis == 0 ? feetX : feetZ, velocity = axis == 0 ? vx : vz;
            double low = ((axis == 0 ? x : z) - 2.) * 16 - .35, high = low + 80.7;
            if (Math.abs(velocity) < 1e-6) {
                if (pos < low || pos > high) return false;
            } else {
                double first = (low - pos) / velocity, last = (high - pos) / velocity;
                near = Math.max(near, Math.min(first, last));
                far = Math.min(far, Math.max(first, last));
            }
        }
        return near >= .55 && near <= 2 && near <= far;
    }
}
