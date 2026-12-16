package com.yourname.radaraddon.dhground.client.cloud;

/** Render-thread schedule for a complete, frozen generation of the cloud light field. */
final class CloudGroundShadowPlan {
    static final int SIZE = 64, LAYERS = 8, SAMPLES = 16;
    static final double HALF_EXTENT = 8192.0, INTERVAL_TICKS = 4.0;
    private static final double CELL = 2.0 * HALF_EXTENT / SIZE;
    private int layer = -1;
    private boolean ready;
    private long started, completed;
    private double startedPartial;
    private double centerX, centerZ, cameraX, cameraY, cameraZ, sea, angle;
    private double frontX, frontZ, frontSea, frontAngle;
    // Scheduling/fade use a local monotonic tick clock. Ordinary server time corrections
    // must not remove an otherwise valid shadow texture. Density still uses started/partial.
    private boolean clockKnown;
    private long clockTick;
    private double clockPartial, clock, startClock, completeClock, fadeClock;

    int begin(double x, double y, double z, long tick, double partial, double seaLevel, double sunAngle) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Double.isFinite(partial) || !Double.isFinite(seaLevel) || !Double.isFinite(sunAngle)
                || Math.cos(sunAngle) <= 0.08) {
            invalidate();
            return -1;
        }
        advanceClock(tick, partial);
        if (ready && (clock - completeClock > 80.0
                || Math.abs(x - frontX) > HALF_EXTENT * 0.75
                || Math.abs(z - frontZ) > HALF_EXTENT * 0.75
                || seaLevel != frontSea || angleDistance(sunAngle, frontAngle) > 0.04)) ready = false;
        if (layer >= 0 && (clock - startClock > 40.0
                || Math.abs(x - centerX) > HALF_EXTENT * 0.5
                || Math.abs(z - centerZ) > HALF_EXTENT * 0.5
                || seaLevel != sea || angleDistance(sunAngle, angle) > 0.02)) layer = -1;
        if (layer < 0) {
            if (ready && clock - startClock < INTERVAL_TICKS) return -1;
            startClock = clock;
            started = tick; startedPartial = partial;
            centerX = Math.floor(x / CELL) * CELL; centerZ = Math.floor(z / CELL) * CELL;
            cameraX = x; cameraY = y; cameraZ = z;
            sea = seaLevel; angle = sunAngle; layer = 0;
        }
        return layer;
    }

    /** The front field only changes after all layers from one snapshot exist. */
    boolean complete(long tick, double partial) {
        if (layer < 0) return false;
        advanceClock(tick, partial);
        if (layer < 0) return false;
        if (++layer != LAYERS) return false;
        if (!ready) fadeClock = clock;
        frontX = centerX; frontZ = centerZ; frontSea = sea; frontAngle = angle;
        completed = tick;
        completeClock = clock;
        ready = true; layer = -1;
        return true;
    }

    void invalidate() { ready = false; layer = -1; }
    boolean ready() { return ready; }
    double fade(long tick, double partial) {
        double at = clock + Math.max(0.0, elapsed(tick, partial, clockTick, clockPartial));
        return ready ? Math.max(0.0, Math.min(1.0, (at - fadeClock) / 4.0)) : 0.0;
    }
    private void advanceClock(long tick, double partial) {
        if (clockKnown) {
            double delta = elapsed(tick, partial, clockTick, clockPartial);
            if (delta < -20.0) { invalidate(); clock = 0.0; }
            else clock += Math.max(0.0, delta);
        }
        clockKnown = true; clockTick = tick; clockPartial = partial;
    }
    int layer() { return layer; }
    long tick() { return started; }
    long completedTick() { return completed; }
    double partial() { return startedPartial; }
    double x() { return cameraX; }
    double y() { return cameraY; }
    double z() { return cameraZ; }
    double originX() { return centerX - cameraX; }
    double originZ() { return centerZ - cameraZ; }
    double sea() { return sea; }
    double angle() { return angle; }
    double offsetX(double x) { return x - frontX; }
    double offsetZ(double z) { return z - frontZ; }
    // The scheduler advances in 256-block cells; anchor the texture to the nearest
    // 512-block grid line so all three filter spacings divide an atlas move exactly.
    // Snap the frozen and published centres separately, in double precision.
    private static double atlasCentre(double centre) {
        return Math.floor((centre + CELL) / (2.0 * CELL)) * (2.0 * CELL);
    }
    double atlasOriginX() { return atlasCentre(centerX) - cameraX; }
    double atlasOriginZ() { return atlasCentre(centerZ) - cameraZ; }
    double atlasOffsetX(double x) { return x - atlasCentre(frontX); }
    double atlasOffsetZ(double z) { return z - atlasCentre(frontZ); }
    double low() { return Math.min(frontSea - 12.0, 120.0); }
    double high() { return Math.max(frontSea + 100.0, 3340.0); }
    private static double elapsed(long tick, double partial, long before, double beforePartial) {
        long difference = tick - before;
        double whole = difference;
        if (((tick ^ before) & (tick ^ difference)) < 0L) whole = (double)tick - (double)before;
        return whole + partial - beforePartial;
    }
    private static double angleDistance(double a, double b) {
        return Math.abs(Math.atan2(Math.sin(a - b), Math.cos(a - b)));
    }
}
