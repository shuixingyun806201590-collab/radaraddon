package com.yourname.radaraddon.rcws;

/**
 * RCWS round motion with no Minecraft types, so it can be unit-tested.
 * Distances are metres; speeds are metres per second; one tick is 1/20 s.
 */
public final class RcwsBallistics {

    public static final Spec CANNON = new Spec(400.0, 0.0, 200.0);
    public static final Spec MG = new Spec(600.0, 0.0, 80.0);

    public static final Spec DUAL_MG = new Spec(600, 0, 240);
    public static final Spec DUAL_GL = new Spec(90, 14, 256);

    public static final Spec QUAD_GL = new Spec(48, 14, 384);

    public static boolean grenade(Spec spec) { return spec == DUAL_GL || spec == QUAD_GL; }

    private RcwsBallistics() {}

    public record Spec(double speedMps, double gravity, double rangeBlocks) {
        public int lifeTicks() {
            double per = speedPerTick();
            if (!(per > 1.0E-9) || !(rangeBlocks > 0.0)) return 1;
            return Math.max(1, (int) Math.ceil(rangeBlocks / per));
        }

        public double speedPerTick() {
            return speedMps / 20.0;
        }
    }

    public record Vec3d(double x, double y, double z) {
        public static final Vec3d ZERO = new Vec3d(0, 0, 0);

        public Vec3d add(Vec3d o) { return new Vec3d(x + o.x, y + o.y, z + o.z); }
        public Vec3d subtract(Vec3d o) { return new Vec3d(x - o.x, y - o.y, z - o.z); }
        public Vec3d scale(double s) { return new Vec3d(x * s, y * s, z * s); }
        public double dot(Vec3d o) { return x * o.x + y * o.y + z * o.z; }
        public double lengthSqr() { return x * x + y * y + z * z; }
        public double length() { return Math.sqrt(lengthSqr()); }
        public Vec3d normalize() {
            double l = length();
            return l < 1.0E-12 ? ZERO : scale(1.0 / l);
        }
        public double distanceTo(Vec3d o) { return subtract(o).length(); }
    }

    public record Aabb(Vec3d min, Vec3d max) {
        public Aabb inflate(double pad) {
            return new Aabb(new Vec3d(min.x - pad, min.y - pad, min.z - pad),
                    new Vec3d(max.x + pad, max.y + pad, max.z + pad));
        }

        public Aabb union(Aabb o) {
            if (o == null) return this;
            return new Aabb(
                    new Vec3d(Math.min(min.x, o.min.x), Math.min(min.y, o.min.y), Math.min(min.z, o.min.z)),
                    new Vec3d(Math.max(max.x, o.max.x), Math.max(max.y, o.max.y), Math.max(max.z, o.max.z)));
        }

        public static Aabb segment(Vec3d a, Vec3d b) {
            return new Aabb(
                    new Vec3d(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z)),
                    new Vec3d(Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z)));
        }
    }

    public record Step(Vec3d pos, Vec3d vel, double traveled, boolean expired) {}

    @FunctionalInterface
    public interface WorldToLocal {
        Vec3d apply(Vec3d world);
    }

    public enum Reason { HIT, TOO_FAST, OUT_OF_RANGE, BEHIND }

    public record Intercept(Vec3d aimPoint, double timeSec, Reason reason) {
        public static Intercept none(Reason reason) {
            return new Intercept(null, -1.0, reason);
        }

        public boolean hit() {
            return reason == Reason.HIT && aimPoint != null;
        }
    }

    public static Vec3d step(Vec3d pos, Vec3d velMps, Spec spec) {
        Step s = advance(pos, velMps, spec, 0.0);
        return s == null ? pos : s.pos;
    }

    public static Vec3d stepVel(Vec3d velMps, Spec spec) {
        if (velMps == null || spec == null || spec.gravity == 0.0) return velMps;
        return new Vec3d(velMps.x, velMps.y - spec.gravity / 20.0, velMps.z);
    }

    /** One tick of motion; clips the last segment so traveled never exceeds rangeBlocks. */
    public static Step advance(Vec3d pos, Vec3d velMps, Spec spec, double traveled) {
        if (pos == null || velMps == null || spec == null) {
            return new Step(pos, velMps, traveled, true);
        }
        double g = spec.gravity;
        Vec3d nextVel = g == 0.0 ? velMps : new Vec3d(velMps.x, velMps.y - g / 20.0, velMps.z);
        Vec3d delta = nextVel.scale(1.0 / 20.0);
        double want = delta.length();
        double gone = Math.max(0.0, traveled);
        double remaining = spec.rangeBlocks - gone;
        if (remaining <= 1.0E-9) {
            return new Step(pos, nextVel, spec.rangeBlocks, true);
        }
        if (want >= remaining) {
            Vec3d clipped = want < 1.0E-12 ? pos : pos.add(delta.scale(remaining / want));
            return new Step(clipped, nextVel, spec.rangeBlocks, true);
        }
        return new Step(pos.add(delta), nextVel, gone + want, false);
    }

    /**
     * Intercept using the same step model. shooterVelMps is ignored this card (pass zero).
     * Range is {@code spec.rangeBlocks}, not speed·life/20.
     */
    public static Intercept lead(Vec3d muzzle, Vec3d target, Vec3d targetVelMps, Vec3d shooterVelMps, Spec spec) {
        if (muzzle == null || target == null || spec == null) return Intercept.none(Reason.OUT_OF_RANGE);
        Vec3d tv = targetVelMps == null ? Vec3d.ZERO : targetVelMps;
        Vec3d r = target.subtract(muzzle);
        double s = spec.speedMps;
        double range = spec.rangeBlocks;
        double life = spec.lifeTicks() / 20.0;
        if (r.length() > range + tv.length() * life + 1.0E-6) return Intercept.none(Reason.OUT_OF_RANGE);
        double recede = r.dot(tv);
        if (recede > 0.0 && tv.length() >= s - 1.0E-6) return Intercept.none(Reason.TOO_FAST);

        double t;
        if (Math.abs(spec.gravity) < 1.0E-9) {
            t = quadraticTime(r, tv, s);
        } else {
            t = iterateTime(muzzle, target, tv, spec);
        }
        if (t < 0.0) {
            if (recede > 0.0) return Intercept.none(Reason.TOO_FAST);
            return Intercept.none(Reason.BEHIND);
        }
        if (t > life || s * t > range + 1.0E-6) return Intercept.none(Reason.OUT_OF_RANGE);
        Vec3d aim = target.add(tv.scale(t));
        if (spec.gravity != 0.0) {
            aim = new Vec3d(aim.x, aim.y + 0.5 * spec.gravity * t * t, aim.z);
        }
        Vec3d toAim = aim.subtract(muzzle);
        if (toAim.dot(r) < 0.0 && r.length() > 1.0) return Intercept.none(Reason.BEHIND);
        return new Intercept(aim, t, Reason.HIT);
    }

    private static double quadraticTime(Vec3d r, Vec3d v, double s) {
        double a = v.lengthSqr() - s * s;
        double b = 2.0 * r.dot(v);
        double c = r.lengthSqr();
        if (c < 1.0E-8) return 0.0;
        if (Math.abs(a) < 1.0E-8) {
            if (Math.abs(b) < 1.0E-8) return -1.0;
            double t = -c / b;
            return t > 1.0E-4 ? t : -1.0;
        }
        double disc = b * b - 4.0 * a * c;
        if (disc < 0.0) return -1.0;
        double root = Math.sqrt(disc);
        double t1 = (-b - root) / (2.0 * a);
        double t2 = (-b + root) / (2.0 * a);
        double t = -1.0;
        if (t1 > 1.0E-4 && (t < 0.0 || t1 < t)) t = t1;
        if (t2 > 1.0E-4 && (t < 0.0 || t2 < t)) t = t2;
        return t;
    }

    private static double iterateTime(Vec3d muzzle, Vec3d target, Vec3d tv, Spec spec) {
        double s = spec.speedMps;
        double t = target.subtract(muzzle).length() / Math.max(1.0, s);
        for (int i = 0; i < 6; i++) {
            Vec3d future = target.add(tv.scale(t));
            future = new Vec3d(future.x, future.y + 0.5 * spec.gravity * t * t, future.z);
            t = future.subtract(muzzle).length() / Math.max(1.0, s);
        }
        return t;
    }

    /**
     * Segment vs AABB in the target's local frame after adding this tick's target displacement u
     * to the start: T^{-1}(p0 + u) → T^{-1}(p1). Returns 0..1 or -1.
     */
    public static double sweptHit(Vec3d p0, Vec3d p1, Vec3d targetVelPerTick, Aabb localBox, WorldToLocal toLocal) {
        if (p0 == null || p1 == null || localBox == null || toLocal == null) return -1.0;
        Vec3d u = targetVelPerTick == null ? Vec3d.ZERO : targetVelPerTick;
        Vec3d a = toLocal.apply(p0.add(u));
        Vec3d b = toLocal.apply(p1);
        return clipAabb(a, b, localBox);
    }

    /** Current-pose segment vs AABB in local frame, no sweep. */
    public static double currentPoseHit(Vec3d p0, Vec3d p1, Aabb localBox, WorldToLocal toLocal) {
        if (p0 == null || p1 == null || localBox == null || toLocal == null) return -1.0;
        return clipAabb(toLocal.apply(p0), toLocal.apply(p1), localBox);
    }

    static double clipAabb(Vec3d a, Vec3d b, Aabb box) {
        Vec3d d = b.subtract(a);
        double tEnter = 0.0;
        double tExit = 1.0;
        tEnter = axisEnter(a.x, d.x, box.min.x, box.max.x, tEnter, tExit);
        tExit = axisExit(a.x, d.x, box.min.x, box.max.x, tEnter, tExit);
        if (tEnter > tExit) return -1.0;
        tEnter = axisEnter(a.y, d.y, box.min.y, box.max.y, tEnter, tExit);
        tExit = axisExit(a.y, d.y, box.min.y, box.max.y, tEnter, tExit);
        if (tEnter > tExit) return -1.0;
        tEnter = axisEnter(a.z, d.z, box.min.z, box.max.z, tEnter, tExit);
        tExit = axisExit(a.z, d.z, box.min.z, box.max.z, tEnter, tExit);
        if (tEnter > tExit || tEnter > 1.0 || tExit < 0.0) return -1.0;
        return tEnter < 0.0 ? 0.0 : tEnter;
    }

    private static double axisEnter(double p, double d, double min, double max, double tEnter, double tExit) {
        if (Math.abs(d) < 1.0E-12) {
            return (p < min || p > max) ? tExit + 1.0 : tEnter;
        }
        double t1 = (min - p) / d;
        double t2 = (max - p) / d;
        return Math.max(tEnter, Math.min(t1, t2));
    }

    private static double axisExit(double p, double d, double min, double max, double tEnter, double tExit) {
        if (Math.abs(d) < 1.0E-12) {
            return (p < min || p > max) ? tEnter - 1.0 : tExit;
        }
        double t1 = (min - p) / d;
        double t2 = (max - p) / d;
        return Math.min(tExit, Math.max(t1, t2));
    }
}
