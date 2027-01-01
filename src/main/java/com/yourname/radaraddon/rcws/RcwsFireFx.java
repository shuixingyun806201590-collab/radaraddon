package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.effects.particles.impacts.SparkBurstParticleData;
import rbasamoyai.createbigcannons.effects.particles.plumes.AutocannonPlumeParticleData;
import rbasamoyai.createbigcannons.effects.particles.smoke.CannonSmokeParticleData;
import rbasamoyai.createbigcannons.effects.particles.smoke.FlakSmokeParticleData;
import rbasamoyai.createbigcannons.effects.particles.smoke.TrailSmokeParticleData;

/**
 * 机枪和重机炮的开火画面。机枪用现代战争短曳光，重机炮用 CBC 机炮炮口焰、尾烟和着弹烟。
 * 顶层类，给 tick 路径调用。粒子按玩家发到 256 格，默认那档只有 32 格。
 */
public final class RcwsFireFx {

    private static final double REACH2 = 256.0 * 256.0;

    private RcwsFireFx() {}

    public static void machineGun(ServerLevel level, Vec3 from, Vec3 dir, Vec3 at, boolean hit) {
        if (level == null || from == null || dir == null || at == null) return;
        Vec3 look = dir.lengthSqr() < 1.0E-8 ? new Vec3(0, 0, 1) : dir.normalize();
        ParticleOptions trail = MianbaosModernwarfareModParticleTypes.NEWTRAILSMOKEYELLOW.get();
        ParticleOptions spark = MianbaosModernwarfareModParticleTypes.SPARK.get();
        double span = from.distanceTo(at);
        int steps = Math.max(2, Math.min(5, (int) (span / 14.0)));
        for (int i = 1; i <= steps; i++) {
            Vec3 p = from.lerp(at, i / (double) (steps + 1));
            puff(level, trail, p, look.scale(0.9));
        }
        if (spark != null) puff(level, spark, from.add(look.scale(0.4)), look.scale(0.2));
        if (hit) sparks(level, at, false);
    }

    static void dualMuzzle(ServerLevel level, Vec3 tip, Vec3 axis, boolean grenade) {
        plume(level, tip, axis, grenade ? 0.85F : 0.55F);
        burst(level, new CannonSmokeParticleData(0.22F, 0.34F, grenade ? 8 : 5, grenade ? 0.38F : 0.22F),
                tip.x, tip.y, tip.z, 1, 0.035, 0.035, 0.035, 0.008);
    }

    public static void cannonMuzzle(ServerLevel level, Vec3 from, Vec3 dir) {
        if (level == null || from == null || dir == null) return;
        Vec3 look = dir.lengthSqr() < 1.0E-8 ? new Vec3(0, 0, 1) : dir.normalize();
        plume(level, from, look, 1.15F);
        burst(level, new CannonSmokeParticleData(0.35F, 0.5F, 12, 0.9F),
                from.x, from.y, from.z, 2, 0.08, 0.08, 0.08, 0.01);
    }

    public static void cannonTrail(ServerLevel level, Vec3 pos) {
        if (level == null || pos == null) return;
        burst(level, new TrailSmokeParticleData(16), pos.x, pos.y, pos.z, 1, 0.0, 0.0, 0.0, 0.0);
    }

    public static void cannonHit(ServerLevel level, Vec3 at, boolean prox) {
        if (level == null || at == null) return;
        sparks(level, at, prox);
        burst(level, new FlakSmokeParticleData(prox ? 18 : 12, prox ? 1.35F : 0.85F),
                at.x, at.y, at.z, prox ? 3 : 2, 0.15, 0.12, 0.15, 0.01);
    }

    private static void plume(ServerLevel level, Vec3 from, Vec3 look, float scale) {
        burst(level, new AutocannonPlumeParticleData(scale),
                from.x, from.y, from.z, 0, look.x, look.y, look.z, 0.4);
    }

    static void sparks(ServerLevel level, Vec3 at, boolean prox) {
        burst(level, new SparkBurstParticleData(1.0F, 0.72F, 0.28F, true, prox ? 12 : 7),
                at.x, at.y, at.z, 0, 0.0, 0.02, 0.0, 0.2);
    }

    private static void puff(ServerLevel level, ParticleOptions type, Vec3 at, Vec3 vel) {
        if (type == null || at == null || vel == null) return;
        burst(level, type, at.x, at.y, at.z, 0, vel.x, vel.y, vel.z, 1.0);
    }

    private static void burst(ServerLevel level, ParticleOptions type, double x, double y, double z,
                              int count, double dx, double dy, double dz, double speed) {
        if (level == null || type == null) return;
        try {
            for (ServerPlayer player : level.players()) {
                if (player.distanceToSqr(x, y, z) > REACH2) continue;
                level.sendParticles(player, type, true, x, y, z, count, dx, dy, dz, speed);
            }
        } catch (Throwable ignored) {
        }
    }
}
