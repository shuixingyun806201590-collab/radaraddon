package com.yourname.radaraddon.rcws;

/**
 * 机炮吊舱 / 重机炮的 CBC 机炮弹弹道（GP-1）。没有 Minecraft 类型，能单测。距离是格，时间是 tick。
 * <p>
 * 和 CBC 5.8 {@code AbstractCannonProjectile.tick} 同一套：力 F = -drag·v + (0, g, 0)，
 * 位置 += v + F/2，速度 += F。drag / g 取 CBC 自带 {@code munition_properties/projectiles/ap_autocannon.json}
 * 与 {@code flak_autocannon.json}（两弹相同：gravity -0.025、drag 0.01、线性阻力）。
 * 生成时速度 = 方向·{@link #SPEED} + 本船该点速度；准星按同一模型解，所以 HUD 圆和弹落在一起。
 * 顶层类。
 */
public final class GunPodBallistics {

    /** 炮口初速，格/tick（200 m/s）。旧逻辑弹 20 格/tick 无下坠无阻力，射程 200 格。 */
    public static final double SPEED = 10.0;
    /** 格/tick²，CBC 机炮弹 munition_properties。 */
    public static final double GRAVITY = -0.025;
    /** 线性阻力系数，CBC 机炮弹 munition_properties。 */
    public static final double DRAG = 0.01;
    /** Projectile.shoot 的 inaccuracy；0.3 约 0.3° 散布。 */
    public static final float SPREAD = 0.3F;
    /** 有效射程，格；与旧 {@link RcwsBallistics#CANNON} 200 格相当。 */
    public static final double RANGE = 220.0;
    /** CBC 近炸引信 DetonationDistance（旧逻辑弹近炸也是 3 格）。 */
    public static final int PROX_DISTANCE = 3;
    /** 寿命：静止发射飞满 {@link #RANGE} 的 tick 数再加 2。 */
    public static final int LIFE = lifeFor(RANGE) + 2;
    /** 给 HUD 距离刻度、AI 射程门用的近似规格（m/s、m/s²、格）；不含阻力。 */
    public static final RcwsBallistics.Spec SPEC = new RcwsBallistics.Spec(SPEED * 20.0, -GRAVITY * 400.0, RANGE);

    public static final String AP_ID = "ap_autocannon";
    public static final String HE_ID = "flak_autocannon";
    public static final String PROXIMITY_FUZE = "proximity_fuze";
    public static final String IMPACT_FUZE = "impact_fuze";

    private GunPodBallistics() {}

    /** 弹带：AP、HE 交替，第 0 发是 AP。 */
    public static boolean ap(int belt) {
        return (belt & 1) == 0;
    }

    /** CBC 实体 id（createbigcannons 命名空间下）。 */
    public static String round(int belt) {
        return ap(belt) ? AP_ID : HE_ID;
    }

    /** HE 带引信：近炸开 → 近炸引信，关 → 着发引信；AP 不带引信（null）。 */
    public static String fuze(int belt, boolean prox) {
        return ap(belt) ? null : heFuze(prox);
    }

    public static String heFuze(boolean prox) {
        return prox ? PROXIMITY_FUZE : IMPACT_FUZE;
    }

    /** 生成速度（格/tick）：单位方向·初速 + 本船在炮口的速度（格/tick）。 */
    public static RcwsBallistics.Vec3d launchVelocity(RcwsBallistics.Vec3d dir, RcwsBallistics.Vec3d shipVelPerTick) {
        RcwsBallistics.Vec3d u = dir == null ? RcwsBallistics.Vec3d.ZERO : dir.normalize();
        RcwsBallistics.Vec3d ship = shipVelPerTick == null ? RcwsBallistics.Vec3d.ZERO : shipVelPerTick;
        return u.scale(SPEED).add(ship);
    }

    /** CBC 的一 tick：返回 {新位置, 新速度}。 */
    public static RcwsBallistics.Vec3d[] step(RcwsBallistics.Vec3d pos, RcwsBallistics.Vec3d vel) {
        RcwsBallistics.Vec3d force = vel.scale(-DRAG).add(new RcwsBallistics.Vec3d(0.0, GRAVITY, 0.0));
        return new RcwsBallistics.Vec3d[]{pos.add(vel).add(force.scale(0.5)), vel.add(force)};
    }

    /** {@link #step} 叠 t tick 的闭式解（t 可取小数，用于解提前量）。 */
    public static RcwsBallistics.Vec3d position(RcwsBallistics.Vec3d p0, RcwsBallistics.Vec3d v0, double t) {
        double s = sum(t);
        double gy = GRAVITY * (t - s) / DRAG;
        RcwsBallistics.Vec3d sumVel = v0.scale(s).add(new RcwsBallistics.Vec3d(0.0, gy, 0.0));
        return p0.add(sumVel.scale(1.0 - DRAG * 0.5)).add(new RcwsBallistics.Vec3d(0.0, GRAVITY * t * 0.5, 0.0));
    }

    /** 静止发射时 n tick 走过的直线距离（不计下坠），用来定寿命。 */
    static double reach(double t) {
        return SPEED * sum(t) * (1.0 - DRAG * 0.5);
    }

    private static double sum(double t) {
        return (1.0 - Math.pow(1.0 - DRAG, t)) / DRAG;
    }

    static int lifeFor(double range) {
        int n = 1;
        while (n < 400 && reach(n) < range) n++;
        return n;
    }

    /** 提前量解：方向（单位向量，扣掉本船速度后的炮管指向）和飞行 tick。 */
    public record Solution(RcwsBallistics.Vec3d dir, double ticks, RcwsBallistics.Vec3d aimPoint) {}

    /**
     * 目标匀速（格/tick）时的命中方向。null：射程/寿命内解不出。
     * 解法：对时间 t 反解 position(p0, v0, t) = 目标(t) 所需的 v0，再要求 |v0 - 本船速度| = 初速。
     */
    public static Solution lead(RcwsBallistics.Vec3d muzzle, RcwsBallistics.Vec3d target,
                                RcwsBallistics.Vec3d targetVelPerTick, RcwsBallistics.Vec3d shipVelPerTick) {
        if (muzzle == null || target == null) return null;
        RcwsBallistics.Vec3d tv = targetVelPerTick == null ? RcwsBallistics.Vec3d.ZERO : targetVelPerTick;
        RcwsBallistics.Vec3d ship = shipVelPerTick == null ? RcwsBallistics.Vec3d.ZERO : shipVelPerTick;
        if (!finite(muzzle) || !finite(target) || !finite(tv) || !finite(ship)) return null;
        double step = 0.25;
        double prevT = 0.0;
        double prevF = Double.POSITIVE_INFINITY;
        for (double t = step; t <= LIFE + 1.0E-9; t += step) {
            double f = excess(muzzle, target, tv, ship, t);
            if (f <= 0.0) {
                double lo = prevT, hi = t;
                if (Double.isInfinite(prevF)) lo = 1.0E-3;
                for (int i = 0; i < 40; i++) {
                    double mid = 0.5 * (lo + hi);
                    if (excess(muzzle, target, tv, ship, mid) <= 0.0) hi = mid;
                    else lo = mid;
                }
                RcwsBallistics.Vec3d v0 = required(muzzle, target, tv, hi);
                RcwsBallistics.Vec3d dir = v0.subtract(ship).normalize();
                if (dir.lengthSqr() < 0.5) return null;
                RcwsBallistics.Vec3d meet = target.add(tv.scale(hi));
                return new Solution(dir, hi, meet);
            }
            prevT = t;
            prevF = f;
        }
        return null;
    }

    /** 静止目标的瞄准方向（补下坠、阻力和本船速度）；AI 炮位用。 */
    public static RcwsBallistics.Vec3d aim(RcwsBallistics.Vec3d muzzle, RcwsBallistics.Vec3d target,
                                           RcwsBallistics.Vec3d shipVelPerTick) {
        Solution s = lead(muzzle, target, RcwsBallistics.Vec3d.ZERO, shipVelPerTick);
        return s == null ? null : s.dir();
    }

    private static double excess(RcwsBallistics.Vec3d p0, RcwsBallistics.Vec3d target, RcwsBallistics.Vec3d tv,
                                 RcwsBallistics.Vec3d ship, double t) {
        return required(p0, target, tv, t).subtract(ship).length() - SPEED;
    }

    private static RcwsBallistics.Vec3d required(RcwsBallistics.Vec3d p0, RcwsBallistics.Vec3d target,
                                                 RcwsBallistics.Vec3d tv, double t) {
        double s = sum(t);
        double k = 1.0 - DRAG * 0.5;
        RcwsBallistics.Vec3d meet = target.add(tv.scale(t));
        double gravityLift = k * GRAVITY * (t - s) / DRAG + GRAVITY * t * 0.5;
        RcwsBallistics.Vec3d need = meet.subtract(p0).subtract(new RcwsBallistics.Vec3d(0.0, gravityLift, 0.0));
        return need.scale(1.0 / (k * s));
    }

    private static boolean finite(RcwsBallistics.Vec3d v) {
        return Double.isFinite(v.x()) && Double.isFinite(v.y()) && Double.isFinite(v.z());
    }
}
