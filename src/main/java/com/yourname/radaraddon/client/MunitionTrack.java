package com.yourname.radaraddon.client;

/**
 * Client-side flight smoothing state for one fast weapon entity (see {@link MunitionSmoothing}). Plain doubles, no game
 * types, so the maths is testable on its own. Top-level class (render path).
 *
 * The shown position is the server track extrapolated at the server's real pace plus a correction offset that fades
 * out: a late, early or bursty position update moves the offset, never the model. Why: vanilla snaps a projectile to
 * every server position, while between updates the client flies it with the velocity packet, which is clamped to 3.9
 * blocks/tick (a fast missile lags, then jumps), and when the server tick rate drops the client keeps flying at 20
 * ticks/s and is pulled back on the next update.
 */
public final class MunitionTrack {
    /** Correction fade (seconds) and update period bounds (nanoseconds). */
    static final double TAU = 0.07;
    static final long PERIOD_MIN = 25_000_000L, PERIOD_MAX = 400_000_000L, PERIOD_START = 50_000_000L;
    /** Extrapolate at most this many update periods past the last one: covers a late packet, and a stalled server
     *  freezes the model there instead of flying it on (an overshoot would have to be taken back). */
    static final double LEAD_MAX = 4, FAST_STEP = 12;
    private boolean awaitingFirstMove;
    /** A correction bigger than this (blocks, or this many updates of travel) is a teleport: snap. */
    static final double SNAP_BLOCKS = 24, SNAP_STEPS = 4;
    /** Packets closer than this (ns) are separate server steps delivered in one client frame. */
    static final long BURST = 4_000_000L;

    double sx, sy, sz;     // last server position
    double vx, vy, vz;     // travel per update
    long at;               // when it arrived (System.nanoTime)
    double period = PERIOD_START, correctionSeconds = TAU;
    double ox, oy, oz;     // correction offset, fades out
    double lx, ly, lz;     // last drawn position
    long shownAt;          // last display() call
    int updates;
    boolean drawable;
    boolean missile;
    NativeFlightSamples flight;
    long lastStampedPacket;
    double drawX, drawY, drawZ, lastX, lastY, lastZ;
    long lastDrawTime;
    /** Attitude drawn (degrees). Below VERTICAL horizontal share of the speed the yaw holds; it follows fully above STEEP. */
    static final double VERTICAL = .08, STEEP = .35;
    float dyaw, dpitch;
    boolean hasRot;
    long rotAt;

    /** Start with the unclamped server velocity and the position on the aircraft as currently drawn. */
    void seed(double x, double y, double z, double dx, double dy, double dz,
              double shownX, double shownY, double shownZ, long now) {
        server(x, y, z, now);
        vx = dx; vy = dy; vz = dz;
        updates = 2;
        awaitingFirstMove = true;
        align(x,y,z,shownX,shownY,shownZ,now);
    }

    void align(double x, double y, double z, double shownX, double shownY, double shownZ, long now) {
        lx = shownX; ly = shownY; lz = shownZ;
        shownAt = now;
        ox = lx - x; oy = ly - y; oz = lz - z;
        double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (speed > 1e-6) {
            double error = Math.sqrt(ox * ox + oy * oy + oz * oz);
            correctionSeconds = Math.max(TAU, 0.1 * error / speed);
        }
    }

    /** Server position from a move / teleport packet. */
    public void server(double x, double y, double z, long now) {
        if (updates == 0) {
            sx = x; sy = y; sz = z; lx = x; ly = y; lz = z; at = now; shownAt = now; updates = 1;
            return;
        }
        // Pairing and the initial tracker packet can report the same birth position.
        // It carries no new velocity sample. A genuine stop is still accepted after this short startup window.
        if (awaitingFirstMove && now - at < 3 * PERIOD_START
                && Math.abs(x-sx) < 0.0003 && Math.abs(y-sy) < 0.0003 && Math.abs(z-sz) < 0.0003) return;
        awaitingFirstMove = false;
        // During stamped playback only remember packet evidence for a possible fallback.
        boolean stamped = flight != null && flight.active;
        if (!stamped) display(now, null);
        long dt = now - at;
        double jx = x - sx, jy = y - sy, jz = z - sz;
        double ex = lx - x, ey = ly - y, ez = lz - z;
        double prevStep = Math.sqrt(vx * vx + vy * vy + vz * vz);
        // When several updates are missed, compare the displacement to travel over the actual gap.
        double intervals = dt / period;
        boolean matchesGap = false;
        if (updates > 1 && prevStep > 0.1 && intervals >= 2 && intervals <= 8) {
            double rx = jx - vx * intervals, ry = jy - vy * intervals, rz = jz - vz * intervals;
            double tolerance = Math.max(1, prevStep * intervals * 0.20);
            matchesGap = rx * rx + ry * ry + rz * rz <= tolerance * tolerance;
        }
        if (!stamped && updates > 1 && !matchesGap && Math.sqrt(jx * jx + jy * jy + jz * jz) > Math.max(SNAP_BLOCKS, SNAP_STEPS * prevStep)) {
            // A discontinuity invalidates the old velocity. Learn the next step from the new origin.
            sx = x; sy = y; sz = z; lx = x; ly = y; lz = z; ox = oy = oz = vx = vy = vz = 0; at = now; shownAt = now; updates = 1; correctionSeconds = TAU;
            return;
        }
        if (matchesGap) {
            vx = jx / intervals; vy = jy / intervals; vz = jz / intervals;
        } else if (dt > BURST) {
            period += (Math.max(PERIOD_MIN, Math.min(PERIOD_MAX, dt)) - period) * .3;
            vx = jx; vy = jy; vz = jz;
        }
        sx = x; sy = y; sz = z; at = now; updates++;
        if (stamped) return;
        ox = ex; oy = ey; oz = ez;
        // After a sudden slowdown (e.g. entering water), retire a forward error at a fraction of
        // the new speed. An unrestricted exponential would send the model backwards, then the
        // monotonicity guard would pin it in mid-air until the server caught up.
        double stepSquared = vx * vx + vy * vy + vz * vz;
        if (stepSquared > 1e-12) {
            double ahead = (ex * vx + ey * vy + ez * vz) / stepSquared;
            correctionSeconds = Math.max(TAU, 2 * ahead * period * 1e-9);
        } else correctionSeconds = TAU;
        shownAt = now;
    }

    /**
     * Attitude to draw at time now, {yaw, pitch} in the projectile convention (yaw = atan2(vx, vz), pitch = atan2(vy, h)),
     * aimed along the smoothed track and eased. The yaw only follows as far as the flight is horizontal: in a near-vertical
     * fall the horizontal velocity is packet noise and the arrow tick's yaw spun on it (user 10-23: falling weapons
     * "一下落就开始抽搐"). Also immune to AbstractArrow's reversed yaw while noPhysics. false = not moving yet.
     */
    public boolean attitude(long now, float[] out) {
        if (updates < 2) return false;
        return attitude(now, vx, vy, vz, out);
    }

    boolean attitude(long now, double vx, double vy, double vz, float[] out) {
        double v = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (v < 1e-4) return false;
        double h = Math.sqrt(vx * vx + vz * vz);
        float pitch = (float) Math.toDegrees(Math.atan2(vy, h)), yaw = (float) Math.toDegrees(Math.atan2(vx, vz));
        if (!hasRot) { dyaw = yaw; dpitch = pitch; rotAt = now; hasRot = true; }
        double k = 1 - Math.exp(-Math.max(0, now - rotAt) / 1e9 / TAU);
        rotAt = now;
        double follow = Math.min(1, Math.max(0, (h / v - VERTICAL) / (STEEP - VERTICAL)));
        dyaw = (float) wrap(dyaw + wrap(yaw - dyaw) * k * follow);
        dpitch += (float) ((pitch - dpitch) * k);
        out[0] = dyaw; out[1] = dpitch;
        return true;
    }

    static double wrap(double deg) {
        deg %= 360;
        if (deg >= 180) deg -= 360;
        if (deg < -180) deg += 360;
        return deg;
    }

    /** Current travel in blocks per second (zero until two updates arrived). */
    public void rate(double[] out) {
        double k = updates > 1 ? 1e9 / period : 0;
        out[0] = vx * k; out[1] = vy * k; out[2] = vz * k;
    }

    /** One position owner at a time. Only switch back when fresh vanilla evidence exists. */
    boolean sample(long now, double clock, double[] out) {
        if (flight != null && now - lastStampedPacket > Math.min(900_000_000L, Math.max(200_000_000L, 4 * period))
                && at > lastStampedPacket && now - at < 400_000_000L) {
            if (flight.active && drawable) {
                vx = flight.vx; vy = flight.vy; vz = flight.vz;
                double lead = lead(now);
                align(sx + vx*lead, sy + vy*lead, sz + vz*lead, drawX, drawY, drawZ, now);
            }
            flight = null;
        }
        // The pending track needs a release pose only until its first usable segment.
        if (flight == null || !flight.active) display(now, out);
        return flight != null && flight.sample(clock, out, drawable, vx, vy, vz);
    }

    double lead(long now) {
        double ahead = updates > 1 ? Math.max(0, (now - at) / period) : 0;
        if (missile) {
            double ticksPerPacket = period / PERIOD_START;
            return FlightPlayout.missileLead(ahead * ticksPerPacket) / ticksPerPacket;
        }
        if (vx*vx + vy*vy + vz*vz >= FAST_STEP * FAST_STEP) return NativeFlightSamples.lead(ahead);
        double late = Math.max(0, ahead - 2);
        return late == 0 ? ahead : 2 + late / (1 + late / (LEAD_MAX - 2));
    }

    public void display(long now, double[] out) {
        double lead = lead(now);
        double fade = Math.exp(-Math.max(0, now - shownAt) / 1e9 / correctionSeconds);
        double v = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (v > 1e-6) {
            // Limit the correction itself instead of pinning the rendered position after overshooting.
            double error = (ox * vx + oy * vy + oz * vz) / v;
            double travel = Math.max(0, lead - lead(shownAt)) * v;
            if (error > 0) fade = Math.max(fade, 1 - .5 * travel / error);
            else if (error < 0) fade = Math.max(fade, 1 - .65 * travel / -error);
        }
        ox *= fade; oy *= fade; oz *= fade;
        shownAt = now;
        double px = sx + vx * lead + ox, py = sy + vy * lead + oy, pz = sz + vz * lead + oz;
        if (v > 1e-6) {
            double along = ((px - lx) * vx + (py - ly) * vy + (pz - lz) * vz) / v;
            if (along < 0 && along > -1e-4) { px -= along * vx / v; py -= along * vy / v; pz -= along * vz / v; }
        }
        lx = px; ly = py; lz = pz;
        if (out != null) { out[0] = px; out[1] = py; out[2] = pz; }
    }
}
