package com.yourname.radaraddon.campaign;

import net.minecraft.world.phys.Vec3;

/**
 * BAL1 近炸几何（纯逻辑，只用 Vec3）。旧的玩家弹对虚拟战役飞机近炸量的是到机体"中心"3 格（战斗机机体 12×4×15，翼尖离中心 7 格），
 * 并用玩家情报里的目标速度做相对运动；擦着机翼/机身过去的弹不炸。这里在目标坐标系里扫掠整个 tick 的相对线段，量到与
 * {@link CampaignCollision} 同一个机体盒（各边外扩 0.25）的距离。顶层类，无内部类型。
 */
public final class CampaignAirFuze {
    private CampaignAirFuze() {}

    /**
     * 本 tick 弹从 from 飞到 to、目标从 targetAt 移动 targetStep（格）：相对线段第一次进入机体盒 radius 格内的参数 t∈[0,1]，没有则 -1。
     * 到凸盒的距离沿线段是凸函数：三分法求最近点，再二分求第一次进入半径的位置（爆点不会落在穿过以后）。
     */
    public static double bodyPass(Vec3 from, Vec3 to, Vec3 targetAt, Vec3 targetStep, double dx, double dy, double dz, double radius) {
        Vec3 a = from.subtract(targetAt), b = to.subtract(targetAt.add(targetStep));
        double hx = dx / 2 + .25, hy = dy / 2 + .25, hz = dz / 2 + .25;
        if (boxDistance(a, hx, hy, hz) <= radius) return 0;
        double lo = 0, hi = 1;
        for (int i = 0; i < 48; i++) {
            double m1 = lo + (hi - lo) / 3, m2 = hi - (hi - lo) / 3;
            if (boxDistance(lerp(a, b, m1), hx, hy, hz) <= boxDistance(lerp(a, b, m2), hx, hy, hz)) hi = m2; else lo = m1;
        }
        double best = (lo + hi) / 2;
        if (boxDistance(lerp(a, b, best), hx, hy, hz) > radius) return -1;
        lo = 0; hi = best;
        for (int i = 0; i < 40; i++) {
            double m = (lo + hi) / 2;
            if (boxDistance(lerp(a, b, m), hx, hy, hz) <= radius) hi = m; else lo = m;
        }
        return hi;
    }

    /** 点 p（相对盒心）到半边长 hx/hy/hz 的轴对齐盒的距离，盒内为 0。 */
    public static double boxDistance(Vec3 p, double hx, double hy, double hz) {
        double x = Math.max(0, Math.abs(p.x) - hx), y = Math.max(0, Math.abs(p.y) - hy), z = Math.max(0, Math.abs(p.z) - hz);
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** 线段 a→b 上离原点最近处的参数 t∈[0,1]。 */
    public static double closestT(Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        return len2 < 1e-12 ? 0 : Math.max(0, Math.min(1, -a.dot(ab) / len2));
    }

    static Vec3 lerp(Vec3 a, Vec3 b, double t) {
        return a.add(b.subtract(a).scale(t));
    }
}
