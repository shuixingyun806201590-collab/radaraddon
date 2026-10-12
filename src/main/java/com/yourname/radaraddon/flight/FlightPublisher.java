package com.yourname.radaraddon.flight;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.MissileFlightProfile;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.MissileSteering;
import com.yourname.radaraddon.guidance.SeekerGLimit;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.munition.MissileBurnout;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 服务器线程上的样本发布和写回。末段当场积分；中段交给 {@link FlightCore}。
 */
public final class FlightPublisher {

    private static final double FUSE_BLOCKS = 8.0;
    private static final double MAX_AOA_DEG = 20.0;
    static final String NBT_BODY_X = "radaraddon_body_x";
    static final String NBT_BODY_Y = "radaraddon_body_y";
    static final String NBT_BODY_Z = "radaraddon_body_z";

    private FlightPublisher() {}

    /** 引信之前套用上一拍中段结果。没有新鲜结果就保持当前速度。 */
    public static void applyPending(Entity missile) {
        consumePending(missile);
    }

    /** 这一拍不转向时仍推进推力或滑翔，避免发动机计数走了速度却不加。 */
    public static void hold(Entity missile) {
        if (com.yourname.radaraddon.munition.runtime.CloseMissileCommand.owns(missile)) {
            com.yourname.radaraddon.munition.runtime.CloseMissileCommand.offer(missile, null);
            return;
        }
        if (!FlightCore.enabled() || missile == null || MissileBurnout.inWetAscent(missile)) return;
        if (consumePending(missile)) return;
        Vec3 vel = missile.getDeltaMovement();
        if (vel == null || vel.lengthSqr() < 1.0e-8) return;
        MissileFlightProfile profile = MissileFlightProfiles.forEntity(missile);
        FlightSample sample = capture(missile, vel, profile, false, 1.0e9);
        apply(missile, FlightCore.integrateNow(sample));
    }

    private static boolean consumePending(Entity missile) {
        if (!FlightCore.enabled() || missile == null) return false;
        long now = missile.tickCount;
        if (missile.level() != null) {
            now = missile.level().getGameTime();
        }
        FlightWrite write = FlightCore.bank().takeFresh(
                missile.getUUID().getMostSignificantBits(),
                missile.getUUID().getLeastSignificantBits(),
                now);
        if (write != null) apply(missile, write);
        return write != null;
    }

    /**
     * @return false 表示过靶或这拍没有舵令
     */
    public static boolean steer(Entity missile, Vec3 desiredDir, MissileFlightProfile profile,
                                boolean terminal, double distAim) {
        return steer(missile, desiredDir, profile, terminal, distAim, 0.0);
    }

    /**
     * @param speedCap 面包原来的目标速率。大于 0 时抬高本拍极速，不压低档案极速。
     */
    public static boolean steer(Entity missile, Vec3 desiredDir, MissileFlightProfile profile,
                                boolean terminal, double distAim, double speedCap) {
        if (com.yourname.radaraddon.munition.runtime.CloseMissileCommand.owns(missile)) {
            com.yourname.radaraddon.munition.runtime.CloseMissileCommand.offer(missile, desiredDir);
            return true;
        }
        if (!FlightCore.enabled()) {
            return MissileSteering.apply(missile, desiredDir, profile, terminal);
        }
        if (missile == null || profile == null || desiredDir == null || desiredDir.lengthSqr() < 1.0e-10) {
            return false;
        }
        if (MissileBurnout.inWetAscent(missile)) return false;
        FlightSample sample = capture(missile, desiredDir, profile, terminal, distAim);
        if (speedCap > 0.0) sample.maxSpeed = Math.max(sample.maxSpeed, speedCap);
        double speed = Math.sqrt(sample.vx * sample.vx + sample.vy * sample.vy + sample.vz * sample.vz);
        boolean near = distAim < Math.max(speed * 2.0, FUSE_BLOCKS);
        boolean fresh = FlightCore.bank().hasFresh(sample.uuidMost, sample.uuidLeast, sample.gameTime);
        if (terminal || near || !fresh) {
            apply(missile, FlightCore.integrateNow(sample));
            return !SeekerGLimit.overshot(missile);
        }
        FlightCore.offer(sample);
        return true;
    }

    /** 弹药防空弹等同 tick 同步积分。高抛和炸弹不走这里。 */
    public static void steerNow(Entity missile, Vec3 desiredDir, MissileFlightProfile profile,
                                boolean terminal, double speedCap) {
        if (missile == null || profile == null || desiredDir == null || desiredDir.lengthSqr() < 1.0e-10) return;
        FlightSample sample = capture(missile, desiredDir, profile, terminal, 1.0e9);
        sample.aero = true;
        sample.aam = false;
        if (speedCap > 0.0) sample.maxSpeed = speedCap;
        apply(missile, FlightCore.integrateNow(sample));
    }

    public static void apply(Entity missile, FlightWrite write) {
        if (com.yourname.radaraddon.munition.runtime.CloseMissileCommand.owns(missile)) return;
        if (missile == null || write == null) return;
        if (!Double.isFinite(write.vx) || !Double.isFinite(write.vy) || !Double.isFinite(write.vz)) return;
        Vec3 entVel = MunitionKinematics.toEntityDir(missile, new Vec3(write.vx, write.vy, write.vz));
        missile.setDeltaMovement(entVel.x, entVel.y, entVel.z);
        missile.setNoGravity(!write.gravity);
        missile.hasImpulse = true;
        if (Double.isFinite(write.bodyX) && Double.isFinite(write.bodyY) && Double.isFinite(write.bodyZ)) {
            var tag = missile.getPersistentData();
            Vec3 entBody = MunitionKinematics.toEntityDir(
                    missile, new Vec3(write.bodyX, write.bodyY, write.bodyZ));
            tag.putDouble(NBT_BODY_X, entBody.x);
            tag.putDouble(NBT_BODY_Y, entBody.y);
            tag.putDouble(NBT_BODY_Z, entBody.z);
        }
        Vec3 dir = MunitionKinematics.toEntityDir(
                missile, new Vec3(write.bodyX, write.bodyY, write.bodyZ));
        if (dir.lengthSqr() > 1.0e-8) {
            BreadMissileVsSafety.alignLookToDir(missile, dir, false);
        }
        if (write.overshot) {
            SeekerGLimit.markOvershoot(missile);
            MissileBurnout.captureCoastSpeed(missile);
            missile.setNoGravity(!MissileBurnout.wantsGravity(missile));
        }
    }

    private static FlightSample capture(Entity missile, Vec3 desired, MissileFlightProfile profile,
                                        boolean terminal, double distAim) {
        FlightSample s = new FlightSample();
        s.entityId = missile.getId();
        s.uuidMost = missile.getUUID().getMostSignificantBits();
        s.uuidLeast = missile.getUUID().getLeastSignificantBits();
        s.gameTime = missile.level() != null ? missile.level().getGameTime() : missile.tickCount;
        Vec3 worldPos = MunitionKinematics.worldPos(missile);
        s.px = worldPos.x;
        s.py = worldPos.y;
        s.pz = worldPos.z;
        Vec3 vel = MunitionKinematics.worldDelta(missile);
        s.vx = vel.x;
        s.vy = vel.y;
        s.vz = vel.z;
        AamKind kind = AamKind.fromEntity(missile);
        String cn = missile.getClass().getName().toLowerCase();
        boolean bomb = cn.contains("bomb") || cn.contains("jdam") || cn.contains("dynamite")
                || cn.contains("earthpenetrator") || cn.contains("mortar");
        s.aero = !bomb && !profile.useGravity();
        s.maxAoADeg = MAX_AOA_DEG;
        s.inducedK = profile.turnEnergyLoss();
        var tag = missile.getPersistentData();
        if (s.aero && tag.contains(NBT_BODY_X)) {
            Vec3 stored = new Vec3(tag.getDouble(NBT_BODY_X), tag.getDouble(NBT_BODY_Y), tag.getDouble(NBT_BODY_Z));
            Vec3 body = MunitionKinematics.toWorldDir(missile, stored);
            s.bodyX = body.x;
            s.bodyY = body.y;
            s.bodyZ = body.z;
            if (kind.isIr() && vel.lengthSqr() > 1.0e-6) {
                double sp = vel.length();
                double bl = Math.sqrt(body.x * body.x + body.y * body.y + body.z * body.z);
                double align = bl > 1.0e-6
                        ? (body.x * vel.x + body.y * vel.y + body.z * vel.z) / (bl * sp)
                        : 1.0;
                if (align < 0.0) {
                    s.bodyX = vel.x / sp;
                    s.bodyY = vel.y / sp;
                    s.bodyZ = vel.z / sp;
                }
            }
        } else {
            double sp = vel.length();
            if (sp > 1.0e-6) {
                s.bodyX = vel.x / sp;
                s.bodyY = vel.y / sp;
                s.bodyZ = vel.z / sp;
            } else {
                s.bodyX = desired.x;
                s.bodyY = desired.y;
                s.bodyZ = desired.z;
            }
        }
        s.desiredX = desired.x;
        s.desiredY = desired.y;
        s.desiredZ = desired.z;
        s.turnScale = MissileBurnout.turnScale(missile);
        s.engineTicks = MissileBurnout.engineTicks(missile);
        s.powered = MissileBurnout.engineOn(missile);
        s.thrustPerTick = profile.thrustPerTick();
        s.boostTicks = profile.boostTicks();
        s.burnTicks = profile.burnTicks();
        s.boostThrustMultiplier = profile.boostThrustMultiplier();
        s.maxSpeed = profile.maxSpeed();
        s.minSpeed = profile.minSpeed();
        s.aam = kind.isAam();
        s.speedStack = s.aam && kind != AamKind.VLS_SAM ? BreadMissileVsSafety.launchSpeedStackBpt(missile) : 0.0;
        s.poweredDrag = profile.poweredDrag();
        s.coastDrag = profile.coastDrag();
        s.coastCap = s.powered ? 0.0 : MissileBurnout.coastSpeedCap(missile);
        s.turnEnergyLoss = profile.turnEnergyLoss();
        s.structG = profile.structG(terminal);
        s.minControlSpeed = profile.minControlSpeed();
        s.maxTurnDegPerTick = profile.maxTurnDegPerTick();
        s.maxDiveAngleDeg = profile.maxDiveAngleDeg();
        s.overshootRad = kind.isIr()
                ? Math.PI
                : SeekerGLimit.overshootRad(SeekerGLimit.isAi(missile));
        s.terminal = terminal;
        s.ai = SeekerGLimit.isAi(missile);
        s.gravity = profile.useGravity() || MissileBurnout.wantsGravity(missile);
        s.distAim = distAim;
        if (MissileFlightProfiles.forEntity(missile) == null) {
            s.powered = false;
        }
        return s;
    }
}
