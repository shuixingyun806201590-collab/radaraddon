package com.yourname.radaraddon;

import com.yourname.radaraddon.flight.FlightPublisher;
import com.yourname.radaraddon.munition.MissileBurnout;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 面包导弹、MANPADS 生物锁与 MGS 共用的舵面入口。积分与气动核在 {@link FlightPublisher}。
 */
public final class MissileSteering {

    private MissileSteering() {}

    /**
     * @return true 表示执行了舵令；false 表示无效、湿发射或已经过靶。
     */
    public static boolean apply(Entity missile, Vec3 desiredDir, MissileFlightProfile profile, boolean terminal) {
        if (com.yourname.radaraddon.munition.runtime.CloseMissileCommand.owns(missile)) {
            com.yourname.radaraddon.munition.runtime.CloseMissileCommand.offer(missile, desiredDir);
            return true;
        }
        if (com.yourname.radaraddon.munition.runtime.AgmCommand.owns(missile)) {
            com.yourname.radaraddon.munition.runtime.AgmCommand.offer(missile, desiredDir);
            return true;
        }
        if (missile == null || profile == null || invalid(desiredDir) || desiredDir.lengthSqr() < 1.0e-10) {
            return false;
        }
        if (MissileBurnout.inWetAscent(missile)) return false;
        return FlightPublisher.stepUnlocked(missile, desiredDir, profile, terminal, 1.0e9, 0.0);
    }

    private static boolean invalid(Vec3 v) {
        return v == null || !Double.isFinite(v.x) || !Double.isFinite(v.y) || !Double.isFinite(v.z);
    }
}
