package com.yourname.radaraddon;

import com.yourname.radaraddon.guidance.SeekerGLimit;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.munition.MissileBurnout;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 面包导弹、MANPADS 生物锁与 MGS 共用的唯一舵面执行器。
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
        if (missile == null || profile == null || invalid(desiredDir) || desiredDir.lengthSqr() < 1.0e-10) {
            return false;
        }
        if (MissileBurnout.inWetAscent(missile)) return false;

        Vec3 wanted = normalize(desiredDir, new Vec3(0, -1, 0));
        double minY = -Math.sin(Math.toRadians(profile.maxDiveAngleDeg()));
        if (wanted.y < minY) {
            double horizontal = Math.hypot(wanted.x, wanted.z);
            if (horizontal > 0.001) {
                double scale = Math.sqrt(Math.max(0.0, 1.0 - minY * minY)) / horizontal;
                wanted = normalize(new Vec3(wanted.x * scale, minY, wanted.z * scale), wanted);
            }
        }

        Vec3 vel = missile.getDeltaMovement();
        double speed = vel != null ? vel.length() : 0.0;
        boolean powered = MissileBurnout.keepMinSpeed(missile);
        if (invalid(vel) || speed < 0.001 || !Double.isFinite(speed)) {
            if (!powered) return false;
            speed = profile.minSpeed();
            vel = wanted.scale(speed);
        }

        Vec3 current = normalize(vel, wanted);
        double angle = Math.acos(clampDot(current.dot(wanted)));
        if (!Double.isFinite(angle)) angle = 0.0;

        AamKind kind = AamKind.fromEntity(missile);
        boolean aam = kind.isAam();
        boolean ai = SeekerGLimit.isAi(missile);
        if (aam && angle > SeekerGLimit.overshootRad(ai)
                && !(ai && kind == AamKind.IR_FOX2)) {
            SeekerGLimit.markOvershoot(missile);
            MissileBurnout.captureCoastSpeed(missile);
            missile.setNoGravity(!MissileBurnout.wantsGravity(missile));
            return false;
        }

        double turnMul = Math.max(0.05, MissileBurnout.turnScale(missile));
        double turnDeg = Math.min(profile.maxTurnDegPerTick() * turnMul,
                MissileDynamics.turnDegCap(missile, profile, speed, terminal, ai));
        double maxAngle = Math.toRadians(Math.max(0.05, turnDeg));
        Vec3 nextDir;
        if (angle < 0.001) {
            nextDir = wanted;
        } else if (angle > Math.PI - 0.001) {
            Vec3 arbitrary = Math.abs(current.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
            Vec3 perp = current.cross(arbitrary);
            if (perp.lengthSqr() < 1.0e-8) perp = new Vec3(1, 0, 0);
            perp = normalize(perp, new Vec3(1, 0, 0));
            nextDir = normalize(current.scale(Math.cos(maxAngle)).add(perp.scale(Math.sin(maxAngle))), wanted);
        } else {
            double t = Math.min(1.0, maxAngle / Math.max(angle, 1.0e-6));
            nextDir = normalize(current.lerp(wanted, t), wanted);
        }

        double used = maxAngle < 1.0e-6 ? 0.0 : Math.min(1.0, angle / maxAngle);
        double cap = profile.maxSpeed();
        if (aam && kind != AamKind.VLS_SAM) {
            cap += BreadMissileVsSafety.launchSpeedStackBpt(missile);
        }
        double nextSpeed = MissileDynamics.nextSpeed(missile, profile, speed, used, cap);
        Vec3 out = nextDir.scale(nextSpeed);
        if (invalid(out)) out = wanted.scale(Math.max(0.05, nextSpeed));
        if (!profile.useGravity() && !MissileBurnout.wantsGravity(missile)) {
            out = out.add(0.0, -0.025, 0.0);
        }

        boolean gravity = profile.useGravity() || MissileBurnout.wantsGravity(missile);
        missile.setNoGravity(!gravity);
        missile.setDeltaMovement(out);
        missile.hasImpulse = true;
        BreadMissileVsSafety.alignLookToDir(missile, nextDir, false);
        return true;
    }

    private static double clampDot(double v) {
        return Math.max(-1.0, Math.min(1.0, v));
    }

    private static boolean invalid(Vec3 v) {
        return v == null || !Double.isFinite(v.x) || !Double.isFinite(v.y) || !Double.isFinite(v.z);
    }

    private static Vec3 normalize(Vec3 v, Vec3 fallback) {
        if (invalid(v) || v.lengthSqr() < 1.0e-10) return fallback;
        Vec3 n = v.normalize();
        return invalid(n) ? fallback : n;
    }
}
