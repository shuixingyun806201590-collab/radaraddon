package com.yourname.radaraddon.rcws;

/**
 * Server-owned aim of one weapon station. Not saved; it lives while the station is operated.
 * The client only reports a world direction (while slewing / when it stops), the stabiliser switch and
 * its hand offset on a lock. Stabilisation and lock tracking are recomputed here every tick against the
 * server's own carrier pose, so the hull's motion between the client's frame and this tick moves nothing.
 */
public final class RcwsAimState {

    /** A slew report holds the sight on the client's direction this many ticks (reports come every tick). */
    public static final int SLEW_TICKS = 4;

    private boolean stab;
    private RcwsBallistics.Vec3d desired;
    private RcwsBallistics.Vec3d hold;
    private boolean capture;
    private boolean applyOnce;
    private long slewUntil = Long.MIN_VALUE;
    private long lastTick = Long.MIN_VALUE;
    private float leadYaw;
    private float leadPitch;

    /** The operator is moving the sight; {@code worldDir} is what they see in their own frame. */
    public void slew(RcwsBallistics.Vec3d worldDir, long now) {
        if (!usable(worldDir)) return;
        desired = worldDir.normalize();
        hold = null;
        capture = true;
        applyOnce = true;
        slewUntil = now + SLEW_TICKS;
    }

    /** The operator let go of the keys; the last direction is final and a stabiliser re-captures from it. */
    public void settle(RcwsBallistics.Vec3d worldDir, long now) {
        if (!usable(worldDir)) return;
        desired = worldDir.normalize();
        hold = null;
        capture = true;
        applyOnce = true;
        slewUntil = now;
    }

    /** STB on captures from the barrel's current sight next tick; off lets the gun ride the hull. */
    public void stab(boolean on) {
        stab = on;
        hold = null;
        desired = null;
        capture = on;
        applyOnce = false;
    }

    public boolean stab() {
        return stab;
    }

    public void lead(float yaw, float pitch) {
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return;
        leadYaw = RcwsAimSolver.wrap(yaw);
        leadPitch = RcwsAimSolver.clamp(pitch, -90.0F, 90.0F);
    }

    public float leadYaw() {
        return leadYaw;
    }

    public float leadPitch() {
        return leadPitch;
    }

    /** A new or dropped lock: no old hand offset, and a stabiliser re-captures from where the gun is now. */
    public void lockChanged() {
        leadYaw = 0.0F;
        leadPitch = 0.0F;
        hold = null;
        desired = null;
        capture = stab;
        applyOnce = false;
    }

    public boolean slewing(long now) {
        return now < slewUntil;
    }

    /** True once per game tick (several open screens on one station still service it once). */
    public boolean firstTick(long now) {
        if (lastTick == now) return false;
        lastTick = now;
        return true;
    }

    public RcwsBallistics.Vec3d holdPoint() {
        return hold;
    }

    /**
     * World direction to steer to this tick; null keeps the mount angles (the gun rides the hull).
     * {@code lockPoint} is the locked target's world point now (null: no lock); {@code sight} is where the
     * barrel points now; {@code probe} is the server sight ray used once per capture.
     */
    public RcwsBallistics.Vec3d steer(long now, RcwsBallistics.Vec3d eye, RcwsBallistics.Vec3d lockPoint,
                                      RcwsBallistics.Vec3d sight, RcwsAimProbe probe) {
        if (lockPoint != null && eye != null) {
            RcwsBallistics.Vec3d to = lockPoint.subtract(eye);
            if (to.lengthSqr() > 1.0E-4) return to.normalize();
        }
        if (slewing(now) && desired != null) return desired;
        if (stab) {
            if (capture) {
                capture = false;
                if (desired == null && usable(sight)) desired = sight.normalize();
                hold = probe == null || eye == null || desired == null ? null : probe.hit(eye, desired);
            }
            if (hold != null && eye != null) {
                RcwsBallistics.Vec3d to = hold.subtract(eye);
                if (to.lengthSqr() > 1.0E-4) return to.normalize();
            }
            return desired;
        }
        if (applyOnce && desired != null) {
            applyOnce = false;
            return desired;
        }
        return null;
    }

    private static boolean usable(RcwsBallistics.Vec3d dir) {
        return dir != null && Double.isFinite(dir.x()) && Double.isFinite(dir.y()) && Double.isFinite(dir.z())
                && dir.lengthSqr() > 1.0E-12;
    }
}
