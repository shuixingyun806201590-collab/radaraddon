package com.yourname.radaraddon.rcws;

/**
 * Weapon-station aim in world terms, with no Minecraft types so it can be unit-tested.
 * Mount angles follow {@link RcwsMountPose#look}: yaw 0 looks +Z and positive yaw turns toward -X;
 * positive pitch looks down. Every conversion goes through the station's own {@link RcwsAimFrame}.
 */
public final class RcwsAimSolver {

    /** F gate around the sight: the centre ray first, then two rings of spokes (degrees off the sight). */
    public static final double GATE_INNER_DEG = 0.75;
    public static final double GATE_OUTER_DEG = 1.5;
    public static final int GATE_SPOKES = 8;

    private RcwsAimSolver() {}

    public static RcwsBallistics.Vec3d look(double yawDeg, double pitchDeg) {
        double yr = Math.toRadians(yawDeg);
        double pr = Math.toRadians(pitchDeg);
        double xz = Math.cos(pr);
        return new RcwsBallistics.Vec3d(-Math.sin(yr) * xz, -Math.sin(pr), Math.cos(yr) * xz);
    }

    /** Inverse of {@link #look}. Straight up/down has no yaw, so {@code keepYaw} is kept there. */
    public static float[] yawPitch(RcwsBallistics.Vec3d dir, float keepYaw) {
        if (dir == null || !(dir.lengthSqr() > 1.0E-12)) return null;
        double horiz = Math.sqrt(dir.x() * dir.x() + dir.z() * dir.z());
        float pitch = (float) Math.toDegrees(Math.atan2(-dir.y(), horiz));
        float yaw = horiz < 1.0E-6 * dir.length() ? keepYaw : (float) Math.toDegrees(Math.atan2(-dir.x(), dir.z()));
        return new float[]{wrap(yaw), pitch};
    }

    /** Same range as Mth.wrapDegrees: [-180, 180). */
    public static float wrap(float deg) {
        float f = deg % 360.0F;
        if (f >= 180.0F) f -= 360.0F;
        if (f < -180.0F) f += 360.0F;
        return f;
    }

    static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /** Where the barrel points in the world, through the station's own carrier. */
    public static RcwsBallistics.Vec3d worldLook(float yaw, float pitch, RcwsAimFrame frame) {
        RcwsBallistics.Vec3d local = look(yaw, pitch);
        if (frame == null) return local;
        RcwsBallistics.Vec3d world = frame.dirToWorld(local);
        if (world == null || !(world.lengthSqr() > 1.0E-12)) return local;
        return world.normalize();
    }

    /** Muzzle (or optic) block-space point to world, through the station's own carrier. */
    public static RcwsBallistics.Vec3d worldPoint(RcwsBallistics.Vec3d yard, RcwsAimFrame frame) {
        if (yard == null) return null;
        if (frame == null) return yard;
        RcwsBallistics.Vec3d world = frame.pointToWorld(yard);
        return world == null ? yard : world;
    }

    /**
     * Mount angles that put the barrel on a world direction, clamped to the mount's pitch limits.
     * {@code leadYaw/leadPitch} are the operator's hand offset on top of a lock (0 otherwise). Null: no transform.
     */
    public static float[] mount(RcwsBallistics.Vec3d worldDir, RcwsAimFrame frame, float curYaw,
                                float pitchLo, float pitchHi, float leadYaw, float leadPitch) {
        if (worldDir == null || frame == null || !(worldDir.lengthSqr() > 1.0E-12)) return null;
        RcwsBallistics.Vec3d local = frame.dirToLocal(worldDir.normalize());
        float[] yp = yawPitch(local, curYaw);
        if (yp == null) return null;
        float yaw = wrap(yp[0] + leadYaw);
        float pitch = clamp(yp[1] + leadPitch, pitchLo, pitchHi);
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return null;
        return new float[]{yaw, pitch};
    }

    /** Lock gate: the sight itself, then {@link #GATE_SPOKES} rays on each ring. */
    public static RcwsBallistics.Vec3d[] gate(RcwsBallistics.Vec3d dir) {
        if (dir == null || !(dir.lengthSqr() > 1.0E-12)) return new RcwsBallistics.Vec3d[0];
        RcwsBallistics.Vec3d f = dir.normalize();
        RcwsBallistics.Vec3d right = cross(f, new RcwsBallistics.Vec3d(0.0, 1.0, 0.0));
        if (right.lengthSqr() < 1.0E-8) right = new RcwsBallistics.Vec3d(1.0, 0.0, 0.0);
        right = right.normalize();
        RcwsBallistics.Vec3d up = cross(right, f).normalize();
        RcwsBallistics.Vec3d[] out = new RcwsBallistics.Vec3d[1 + GATE_SPOKES * 2];
        out[0] = f;
        double[] rings = {GATE_INNER_DEG, GATE_OUTER_DEG};
        int n = 1;
        for (double ring : rings) {
            double a = Math.toRadians(ring);
            for (int k = 0; k < GATE_SPOKES; k++) {
                double t = Math.PI * 2.0 * k / GATE_SPOKES;
                RcwsBallistics.Vec3d side = right.scale(Math.cos(t)).add(up.scale(Math.sin(t)));
                out[n++] = f.scale(Math.cos(a)).add(side.scale(Math.sin(a))).normalize();
            }
        }
        return out;
    }

    static RcwsBallistics.Vec3d cross(RcwsBallistics.Vec3d a, RcwsBallistics.Vec3d b) {
        return new RcwsBallistics.Vec3d(a.y() * b.z() - a.z() * b.y(),
                a.z() * b.x() - a.x() * b.z(),
                a.x() * b.y() - a.y() * b.x());
    }
}
