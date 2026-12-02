package com.yourname.radaraddon.dhground.client;

/**
 * Client camera motion that permits near terrain backfill while chunks catch up.
 * Independent of server telemetry and rendering settings; update once per client tick.
 */
final class DhGroundNearBackfill {
    private static final double ENTER_SPEED = 12.0, EXIT_SPEED = 10.0, MAX_STEP = 4096.0;
    private static final long EXIT_HOLD_NS = 3_000_000_000L, MAX_SAMPLE_GAP_NS = 2_000_000_000L;

    private Object world, cameraEntity;
    private double x, y, z, speed;
    private long sampledAt, slowSince;
    private boolean sampled, localFast, serverFast, slowing;

    /**
     * now is a monotonic nanosecond clock; its absolute value may be negative.
     * Server activity is usable immediately, even before local velocity can be measured.
     */
    void update(Object world, Object cameraEntity, double x, double y, double z, long now, boolean serverActive) {
        serverFast = serverActive;
        if (world == null || cameraEntity == null || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            clearLocal();
            return;
        }
        if (!sampled || this.world != world || this.cameraEntity != cameraEntity) {
            baseline(world, cameraEntity, x, y, z, now);
            return;
        }
        long elapsed = now - sampledAt;
        // A second observation at the same time is not a new motion sample.
        // Keep both the old position and the speed/exit timer unchanged.
        if (elapsed == 0) return;
        if (elapsed < 0 || elapsed > MAX_SAMPLE_GAP_NS) {
            baseline(world, cameraEntity, x, y, z, now);
            return;
        }
        double distance = Math.hypot(Math.hypot(x - this.x, y - this.y), z - this.z);
        if (!Double.isFinite(distance) || distance > MAX_STEP) {
            baseline(world, cameraEntity, x, y, z, now);
            return;
        }
        speed = distance * 1_000_000_000.0 / elapsed;
        this.x = x;
        this.y = y;
        this.z = z;
        sampledAt = now;
        if (!localFast) {
            slowing = false;
            if (speed >= ENTER_SPEED) localFast = true;
        } else if (speed < EXIT_SPEED) {
            if (!slowing) {
                slowing = true;
                slowSince = now;
            } else if (now - slowSince >= EXIT_HOLD_NS) {
                localFast = false;
                slowing = false;
            }
        } else {
            // At least 10 blocks/s interrupts the continuous slow period.
            slowing = false;
        }
    }

    boolean active() { return serverFast || localFast; }
    double speed() { return speed; }

    void reset() {
        serverFast = false;
        clearLocal();
    }

    private void baseline(Object world, Object cameraEntity, double x, double y, double z, long now) {
        clearLocal();
        this.world = world;
        this.cameraEntity = cameraEntity;
        this.x = x;
        this.y = y;
        this.z = z;
        sampledAt = now;
        sampled = true;
    }

    private void clearLocal() {
        world = cameraEntity = null;
        x = y = z = speed = 0.0;
        sampledAt = slowSince = 0L;
        sampled = localFast = slowing = false;
    }
}
