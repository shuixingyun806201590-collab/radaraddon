package com.yourname.radaraddon.client;

/**
 * WCAM-1：武器跟随视角里“远处弹的替身模型”的纯规则（无 Minecraft 依赖，离线测试直接编译本类）。
 * 何时画、画在哪（与镜头同一外推公式）、朝向怎么换成该实体自己的 yRot/xRot 约定。
 * 顶层类；只读客户端数据，不改服务端弹的逻辑。
 */
public final class WeaponCamProxyRules {
    /** 服务端位姿每 2 tick 一包；超过 0.5 s 没有新包就不再画（镜头自身 400 ms 判新鲜）。 */
    public static final long STALE_NS = 500_000_000L;
    /** 与 MissileChaseCamController.computeFollowCamera 相同：最多外推 0.25 s，包间隔下限 40 ms。 */
    public static final double MAX_AHEAD_S = 0.25;
    public static final long MIN_GAP_NS = 40_000_000L;

    private WeaponCamProxyRules() {}

    /**
     * 替身只在：普通跟随视角、非爆炸停留、客户端没有该弹的活实体、别处（MunitionDisplay 远处代理）也没画、
     * 有服务端位姿且新鲜、并且记得它的实体类型时画。
     */
    public static boolean shouldDraw(boolean followView, boolean lingering, boolean clientLive, boolean drawnElsewhere,
                                     boolean hasPose, long poseAgeNs, boolean typeKnown) {
        if (!followView || lingering || clientLive || drawnElsewhere || !hasPose || !typeKnown) return false;
        return poseAgeNs >= 0L && poseAgeNs < STALE_NS;
    }

    /** 最新位姿 + 实测包速 × 包龄（≤0.25 s）；与镜头追的点同一公式，模型正好在镜头看的位置。 */
    public static double[] deadReckon(double x, double y, double z, double px, double py, double pz,
                                      boolean hasPrev, long gapNs, long ageNs) {
        if (!hasPrev) return new double[]{x, y, z};
        double k = 1.0e9 / Math.max(MIN_GAP_NS, gapNs);
        double age = clamp(ageNs / 1.0e9, 0.0, MAX_AHEAD_S);
        return new double[]{x + (x - px) * k * age, y + (y - py) * k * age, z + (z - pz) * k * age};
    }

    /** 每 tick 速度（方块/tick），给依赖 getDeltaMovement 定向的渲染器用。 */
    public static double[] velocityPerTick(double x, double y, double z, double px, double py, double pz,
                                           boolean hasPrev, long gapNs) {
        if (!hasPrev) return new double[]{0, 0, 0};
        double k = 1.0e9 / Math.max(MIN_GAP_NS, gapNs) / 20.0;
        return new double[]{(x - px) * k, (y - py) * k, (z - pz) * k};
    }

    /** 朝向沿上一包→最新包的转向继续转，最多再转一个包间隔（转弯时不每 100 ms 跳一下）。 */
    public static float extrapolateAngle(float older, float newest, long ageNs, long gapNs) {
        double t = clamp(ageNs / (double) Math.max(MIN_GAP_NS, gapNs), 0.0, 1.0);
        return (float) wrapDegrees(newest + wrapDegrees(newest - older) * t);
    }

    public static double wrapDegrees(double a) {
        double r = a % 360.0;
        if (r >= 180.0) r -= 360.0;
        if (r < -180.0) r += 360.0;
        return r;
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : Math.min(v, hi);
    }
}
