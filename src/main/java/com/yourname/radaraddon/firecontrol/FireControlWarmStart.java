package com.yourname.radaraddon.firecontrol;

import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 巨炮火控按炮组记住上一解的仰角，给 {@link FireControlSolver#solveCbcOrMaxWarm} 热启动。
 * 弹药参数、射界、模拟上限任一变化，或炮口/目标挪得多，就不给提示（走全扫）。顶层类，禁止内部类型。
 */
public final class FireControlWarmStart {

    /** 炮口两次解算之间最多挪这么多格仍可热启动。 */
    static final double MAX_MUZZLE_SHIFT = 2.0;
    /** 目标最多挪 4 格或射程的 1%。 */
    static final double MAX_TARGET_SHIFT = 4.0;
    static final double MAX_TARGET_SHIFT_FRAC = 0.01;
    private static final int MAX_ENTRIES = 512;

    private static final ConcurrentHashMap<Long, FireControlWarmEntry> BY_BANK = new ConcurrentHashMap<>();

    private FireControlWarmStart() {}

    /** 可热启动时返回上一解的仰角，否则 NaN。 */
    static double hint(long bankKey, Vec3 gun, Vec3 target, double charge, double gravity, double drag,
                       boolean quadratic, int maxTicks, boolean high) {
        if (gun == null || target == null) return Double.NaN;
        FireControlWarmEntry e = BY_BANK.get(bankKey);
        if (e == null) return Double.NaN;
        if (e.charge() != charge || e.gravity() != gravity || e.drag() != drag || e.quadratic() != quadratic
                || e.maxTicks() != maxTicks || e.high() != high) {
            return Double.NaN;
        }
        double mx = gun.x - e.mx(), my = gun.y - e.my(), mz = gun.z - e.mz();
        if (mx * mx + my * my + mz * mz > MAX_MUZZLE_SHIFT * MAX_MUZZLE_SHIFT) return Double.NaN;
        double rx = target.x - gun.x, rz = target.z - gun.z;
        double allow = Math.max(MAX_TARGET_SHIFT, Math.sqrt(rx * rx + rz * rz) * MAX_TARGET_SHIFT_FRAC);
        double tx = target.x - e.tx(), ty = target.y - e.ty(), tz = target.z - e.tz();
        if (tx * tx + ty * ty + tz * tz > allow * allow) return Double.NaN;
        return Double.isFinite(e.pitch()) ? e.pitch() : Double.NaN;
    }

    static void remember(long bankKey, Vec3 gun, Vec3 target, double charge, double gravity, double drag,
                         boolean quadratic, int maxTicks, boolean high, double pitch) {
        if (gun == null || target == null || !Double.isFinite(pitch)) return;
        if (BY_BANK.size() >= MAX_ENTRIES && !BY_BANK.containsKey(bankKey)) BY_BANK.clear();
        BY_BANK.put(bankKey, new FireControlWarmEntry(gun.x, gun.y, gun.z, target.x, target.y, target.z,
                charge, gravity, drag, quadratic, maxTicks, high, pitch));
    }

    static void forget(long bankKey) {
        BY_BANK.remove(bankKey);
    }

    public static void clearAll() {
        BY_BANK.clear();
    }
}
