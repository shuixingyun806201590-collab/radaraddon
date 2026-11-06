package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * PL-016 S8 (user 11-06: "枪的烟太抽象了 正常一点用mc的粒子"): a soldier's rifle / machine-gun shot in vanilla particles - a small
 * puff of smoke and a spark at the muzzle, a few crit specks where the round lands. No tracer trail (RcwsFireFx.machineGun's
 * big yellow trail smoke is for vehicle guns and stays theirs). Server side; sent only to players within REACH. Top-level.
 */
public final class SoldierFx {
    static final double REACH2 = 96.0 * 96.0;

    private SoldierFx() {}

    public static void shot(ServerLevel l, Vec3 from, Vec3 dir, Vec3 at, boolean hit) {
        if (l == null || from == null || dir == null) return;
        Vec3 look = dir.lengthSqr() < 1.0E-8 ? new Vec3(0, 0, 1) : dir.normalize();
        Vec3 m = from.add(look.scale(0.3));
        // muzzle: one drifting puff along the barrel, two fine smoke specks, one spark
        send(l, ParticleTypes.SMOKE, m.x, m.y, m.z, 0, look.x, look.y + 0.05, look.z, 0.06);
        send(l, ParticleTypes.SMOKE, m.x, m.y, m.z, 2, 0.03, 0.03, 0.03, 0.005);
        send(l, ParticleTypes.CRIT, m.x, m.y, m.z, 1, 0.02, 0.02, 0.02, 0.05);
        if (hit && at != null) send(l, ParticleTypes.CRIT, at.x, at.y, at.z, 4, 0.08, 0.08, 0.08, 0.15);
    }

    private static void send(ServerLevel l, ParticleOptions type, double x, double y, double z, int count,
                             double dx, double dy, double dz, double speed) {
        for (ServerPlayer p : SoldierPlayers.of(l)) {
            if (p.distanceToSqr(x, y, z) > REACH2) continue;
            l.sendParticles(p, type, false, x, y, z, count, dx, dy, dz, speed);
        }
    }
}
