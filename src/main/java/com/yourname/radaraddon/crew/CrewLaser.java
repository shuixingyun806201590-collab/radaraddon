package com.yourname.radaraddon.crew;

import java.util.Arrays;

/**
 * SCOPE-M1 (card 3.3, review B1 / M1 / M2): the M1 gun sight's laser rangefinder, pure. The glue ({@link CrewGun}) casts
 * {@link #RAYS} rays from the sight point - the line of sight and four {@link #SPOT_MRAD} mrad off it (the beam's spot) - with
 * {@code WorldShipRayClip.clip} (own hull skipped; blocks and VS ships only, never entities; loaded chunks only, unloaded = no
 * return) and hands the hit distances here ({@code NaN} = no return). The returns are clustered ({@link #CLUSTER_GAP} m apart =
 * another return); {@code multi} = two or more; first / last return per the switch. MC-scale gates (review B1; the real
 * 200 / 4000 / 7990 m only as reference): under {@link #LASE_MIN} or nothing → {@link #INVALID} (the stored range stays);
 * {@code LASE_MIN..maxRange} → {@link #OK} (to the fire control); {@code maxRange..LASE_MAX} → {@link #FAR} (shown, not used).
 * {@link #maxRange} is the gun's flat-ground maximum range by the same integration as {@code FireControlSolver.simulate}
 * (CBC's projectile step). Pure (no Minecraft). Top-level.
 */
public final class CrewLaser {
    private CrewLaser() {}

    public static final int OK = 0, INVALID = 1, FAR = 2;
    /** Review B1: shortest range read (m = blocks). */
    public static final int LASE_MIN = 20;
    /** Review B1: longest ray (blocks). */
    public static final int LASE_MAX = 2000;
    /** Two hits this far apart are two returns. */
    public static final double CLUSTER_GAP = 20;
    /** The spot: four rays this far off the line of sight (milliradians). */
    public static final double SPOT_MRAD = 0.5;
    public static final int RAYS = 5;
    /** Ticks between two lases of one sight (card 3.3). */
    public static final int LASE_COOLDOWN = 10;
    /** Card 7 Q4, user 11-18 (re-asked after review B1): the range laid for before the first lase. */
    public static final int BATTLESIGHT = 200;
    /** Max range when a back end cannot give one. */
    public static final int MAX_RANGE_FALLBACK = 500;

    /**
     * One lase: {@code dists} = each ray's hit distance (NaN / non-finite / ≤ 0 = no return), {@code maxRange} = the gun's
     * range limit (≤ 0 = {@link #MAX_RANGE_FALLBACK}), {@code lastReturn} = take the farthest return instead of the nearest.
     */
    public static CrewLaseResult evaluate(double[] dists, double maxRange, boolean lastReturn) {
        double cap = maxRange > 0 && Double.isFinite(maxRange) ? maxRange : MAX_RANGE_FALLBACK;
        double[] d = dists == null ? new double[0] : Arrays.stream(dists).filter(x -> Double.isFinite(x) && x > 0 && x <= LASE_MAX).sorted().toArray();
        if (d.length == 0) return new CrewLaseResult(INVALID, 0, false, 0);
        int returns = 1;
        double first = d[0], last = d[0], prev = d[0];
        for (int i = 1; i < d.length; i++) {
            if (d[i] - prev >= CLUSTER_GAP) {
                returns++;
                last = d[i];
            }
            prev = d[i];
        }
        double pick = lastReturn ? last : first;
        boolean multi = returns >= 2;
        int range = (int) Math.round(pick);
        if (pick < LASE_MIN) return new CrewLaseResult(INVALID, range, multi, returns);
        if (pick > cap) return new CrewLaseResult(FAR, range, multi, returns);
        return new CrewLaseResult(OK, range, multi, returns);
    }

    /**
     * The velocity the M1 sight lays with (CREW 11-18 3.7.1 #2b): by hand (manual traverse) always zero - the lead waits;
     * mouse aim: the lead of the last good lase (zero after a dump).
     */
    public static double[] layVelocity(boolean manual, double[] leadVel) {
        if (manual || leadVel == null || leadVel.length < 3) return new double[3];
        for (int i = 0; i < 3; i++) if (!Double.isFinite(leadVel[i])) return new double[3];
        return leadVel.clone();
    }

    /** A lead worth showing (m/s across the line of sight). */
    public static boolean leadOn(double[] leadVel) {
        return leadVel != null && leadVel.length >= 3 && Math.sqrt(leadVel[0] * leadVel[0] + leadVel[1] * leadVel[1] + leadVel[2] * leadVel[2]) > 0.05;
    }

    /**
     * CREW review M1: what the seven segments show - the reading of a fresh INVALID (0000) / FAR answer within {@code window}
     * ticks, else the stored range; the X + wheel always steps from the stored range ({@link #wheelBase}).
     */
    public static int displayRange(int status, int reading, int stored, boolean fresh, long age, long window) {
        if (fresh && age <= window && status == INVALID) return 0;
        if (fresh && age <= window && status == FAR) return reading;
        return stored;
    }

    /** CREW review M1: the base of an X + wheel step in the M1 sight - the server's stored range, never a failed reading. */
    public static int wheelBase(int stored) {
        return stored;
    }

    /** The stored range after a lase: only an OK reading replaces it (INVALID / FAR keep it, card 1.5 / review B1). */
    public static int store(int stored, CrewLaseResult r) {
        return r != null && r.ok() ? r.range() : stored;
    }

    /**
     * Card 3.7.1 #10 / acceptance 4.1 #8c: where an X + wheel value goes - {@code {laseRange, rangeZero}} after it. In the M1
     * sight ({@code m1}) the stored range (clamped {@code [LASE_MIN, maxRange]}), the zero untouched; otherwise the zero (the
     * caller writes it to the T0 scope), the stored range untouched.
     */
    public static int[] routeZero(boolean m1, int value, int laseRange, int rangeZero, double maxRange) {
        return m1 ? new int[]{clampRange(value, maxRange), rangeZero} : new int[]{laseRange, value};
    }

    /** Manual range (X + wheel in the M1 sight, card 3.7.1 #10): clamped to {@code [LASE_MIN, maxRange]}. */
    public static int clampRange(int range, double maxRange) {
        int cap = (int) Math.floor(maxRange > 0 && Double.isFinite(maxRange) ? maxRange : MAX_RANGE_FALLBACK);
        return Math.max(LASE_MIN, Math.min(Math.max(LASE_MIN, cap), range));
    }

    /**
     * The flat-ground maximum range (blocks) of a gun: CBC's step ({@code FireControlSolver.simulate}: drag force
     * {@code min(drag (× speed if quadratic), speed)} against the velocity, plus gravity; {@code pos += v + f/2; v += f}) from
     * 0° to {@code elevMaxDeg} in 0.25° steps, each flight until it is back at muzzle height or {@code maxTicks}.
     */
    public static double maxRange(double muzzleBpt, double gravity, double drag, boolean quadratic, double elevMaxDeg, int maxTicks) {
        if (!(muzzleBpt > 0) || !(gravity < 0) || !Double.isFinite(elevMaxDeg)) return MAX_RANGE_FALLBACK;
        double best = 0;
        double top = Math.max(0, Math.min(89, elevMaxDeg));
        for (double p = 0; p <= top + 1e-9; p += 0.25) {
            double a = Math.toRadians(p);
            double vx = Math.cos(a) * muzzleBpt, vy = Math.sin(a) * muzzleBpt, x = 0, y = 0;
            for (int t = 0; t < Math.max(1, maxTicks); t++) {
                double speed = Math.sqrt(vx * vx + vy * vy);
                if (speed < 1e-9) break;
                double df = quadratic ? drag * speed : drag;
                df = Math.min(df, speed);
                double fx = -vx / speed * df, fy = -vy / speed * df + gravity;
                double nx = x + vx + 0.5 * fx, ny = y + vy + 0.5 * fy;
                vx += fx;
                vy += fy;
                if (ny < 0 && t > 0) {
                    double f = y / (y - ny);                 // back at muzzle height between this tick and the last
                    x = x + (nx - x) * f;
                    y = 0;
                    break;
                }
                x = nx;
                y = ny;
            }
            best = Math.max(best, x);
        }
        return best;
    }

    /**
     * The spot: unit direction {@code i} (0 = the line of sight, 1..4 = up / right / down / left by {@link #SPOT_MRAD}) for a
     * world line of sight {@code dir} (unit, MC frame). Pure vector maths.
     */
    public static double[] spotDir(double[] dir, int i) {
        if (i <= 0) return dir.clone();
        double[] up = {0, 1, 0};
        double[] right = cross(dir, up);
        double n = norm(right);
        if (n < 1e-9) {
            right = new double[]{1, 0, 0};
            n = 1;
        }
        right = scale(right, 1 / n);
        double[] u = cross(right, dir);
        double e = SPOT_MRAD / 1000.0;
        double[] off = switch (i) {
            case 1 -> scale(u, e);
            case 2 -> scale(right, e);
            case 3 -> scale(u, -e);
            default -> scale(right, -e);
        };
        double[] r = {dir[0] + off[0], dir[1] + off[1], dir[2] + off[2]};
        return scale(r, 1 / norm(r));
    }

    static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double norm(double[] a) {
        return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
    }

    static double[] scale(double[] a, double k) {
        return new double[]{a[0] * k, a[1] * k, a[2] * k};
    }
}
