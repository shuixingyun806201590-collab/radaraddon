package com.yourname.radaraddon.flight;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.MissileFlightProfile;
import com.yourname.radaraddon.MissileFlightProfiles;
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
    static final String NBT_PRE_TICK = "radaraddon_pre_tick";
    static final String NBT_PRE_VX = "radaraddon_pre_vx";
    static final String NBT_PRE_VY = "radaraddon_pre_vy";
    static final String NBT_PRE_VZ = "radaraddon_pre_vz";
    static final String NBT_PRE_HAS_BODY = "radaraddon_pre_has_body";
    static final String NBT_PRE_BX = "radaraddon_pre_bx";
    static final String NBT_PRE_BY = "radaraddon_pre_by";
    static final String NBT_PRE_BZ = "radaraddon_pre_bz";
    static final String NBT_STEP = "radaraddon_flight_step";
    static final String NBT_STEP_WRITE = "radaraddon_flight_write";

    private FlightPublisher() {}

    /** 引信之前套用上一拍中段结果。没有新鲜结果就保持当前速度。 */
    public static void applyPending(Entity missile) {
        consumePending(missile);
    }

    /** 这一拍不转向时仍推进推力或滑翔，避免发动机计数走了速度却不加。 */
    public static void hold(Entity missile) {
        if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(missile)) {
            com.yourname.radaraddon.munition.runtime.CloseMissileCommand.offer(missile, null);
            return;
        }
        if (missile == null || MissileBurnout.inWetAscent(missile)) return;
        rememberMotion(missile);
        if (FlightCore.enabled() && consumePending(missile)) return;
        Vec3 dir = motionForStep(missile);
        if (dir.lengthSqr() < 1.0e-8) {
            if (!MissileBurnout.engineOn(missile)) return;
            dir = missile.getLookAngle();
            if (dir == null || dir.lengthSqr() < 1.0e-8) dir = new Vec3(0.0, 0.0, 1.0);
        }
        MissileFlightProfile profile = MissileFlightProfiles.forEntity(missile);
        apply(missile, FlightCore.integrateNow(MissileTuning.sample(missile,
                capture(missile, dir.normalize(), profile, false, 1.0e9))));
    }

    private static boolean consumePending(Entity missile) {
        if (!FlightCore.enabled() || missile == null) return false;
        rememberMotion(missile);
        long now = gameTime(missile);
        FlightWrite write = FlightCore.bank().takeFresh(
                missile.getUUID().getMostSignificantBits(),
                missile.getUUID().getLeastSignificantBits(),
                now);
        if (write != null) apply(missile, write);
        return write != null && missile.getPersistentData().getLong(NBT_STEP) == now
                && missile.getPersistentData().getLong(NBT_STEP_WRITE) == write.gameTime;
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
        if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(missile)) {
            com.yourname.radaraddon.munition.runtime.CloseMissileCommand.offer(missile, desiredDir);
            return true;
        }
        if (!FlightCore.enabled()) {
            return stepUnlocked(missile, desiredDir, profile, terminal, distAim, speedCap);
        }
        if (missile == null || profile == null || desiredDir == null || desiredDir.lengthSqr() < 1.0e-10) {
            return false;
        }
        if (MissileBurnout.inWetAscent(missile)) return false;
        return stepUnlocked(missile, desiredDir, profile, terminal, distAim, speedCap);
    }

    /** 关 flightCore 时也走同一套积分，避免旧舵面把最低速和固定转角补回来。 */
    public static boolean stepUnlocked(Entity missile, Vec3 desiredDir, MissileFlightProfile profile,
                                       boolean terminal, double distAim, double speedCap) {
        if (missile == null || profile == null || desiredDir == null || desiredDir.lengthSqr() < 1.0e-10) {
            return false;
        }
        rememberMotion(missile);
        FlightSample sample = capture(missile, desiredDir, profile, terminal, distAim);
        if (speedCap > 0.0 && com.yourname.radaraddon.fleet.FleetRound.of(missile) == null) sample.maxSpeed = Math.max(sample.maxSpeed, speedCap);
        apply(missile, FlightCore.integrateNow(MissileTuning.sample(missile, sample)));
        return !SeekerGLimit.overshot(missile);
    }

    /** 弹药防空弹等同 tick 同步积分。高抛和炸弹不走这里。 */
    public static void steerNow(Entity missile, Vec3 desiredDir, MissileFlightProfile profile,
                                boolean terminal, double speedCap) {
        if (missile == null || profile == null || desiredDir == null || desiredDir.lengthSqr() < 1.0e-10) return;
        rememberMotion(missile);
        FlightSample sample = capture(missile, desiredDir, profile, terminal, 1.0e9);
        sample.aero = true;
        sample.aam = false;
        if (speedCap > 0.0) sample.maxSpeed = speedCap;
        apply(missile, FlightCore.integrateNow(MissileTuning.sample(missile, sample)));
    }

    public static void apply(Entity missile, FlightWrite write) {
        if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(missile)) return;
        if (missile == null || write == null) return;
        // Velocity is server-authoritative and synced every tick; a client-side write double-steers the prediction.
        if (missile.level() != null && missile.level().isClientSide()) return;
        if (!Double.isFinite(write.vx) || !Double.isFinite(write.vy) || !Double.isFinite(write.vz)) return;
        long now = gameTime(missile);
        var stepTag = missile.getPersistentData();
        if (!FlightStepGuard.accept(stepTag.getLong(NBT_STEP), stepTag.getLong(NBT_STEP_WRITE), write.gameTime, now)) {
            return;
        }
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
        if (write.gravity && AamKind.fromEntity(missile).isAam()
                && MissileBurnout.engineOn(missile)
                && MissileBurnout.engineTicks(missile) >= 20) {
            double stallSpd = Math.sqrt(write.vx * write.vx + write.vy * write.vy + write.vz * write.vz);
            MissileFlightProfile stallProfile = MissileFlightProfiles.forEntity(missile);
            if (stallProfile != null && stallSpd < stallProfile.minControlSpeed() * 0.95) {
                MissileBurnout.cutMotor(missile);
                missile.setNoGravity(false);
                // #region agent log
                com.yourname.radaraddon.deadlystrike.FoxGuideLog.emit("H9", "FlightPublisher.apply", "cut",
                        "{\"eid\":" + missile.getId() + ",\"spd\":"
                                + String.format(java.util.Locale.ROOT, "%.2f", stallSpd) + "}");
                // #endregion
            }
        }
        missile.getPersistentData().putLong(NBT_STEP, now);
        missile.getPersistentData().putLong(NBT_STEP_WRITE, write.gameTime);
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
        Vec3 vel = motionForStep(missile);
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
        s.dragCoeff = profile.dragCoeff();
        s.inducedCoeff = profile.inducedCoeff();
        var tag = missile.getPersistentData();
        boolean frozen = tag.getLong(NBT_PRE_TICK) == s.gameTime && tag.contains(NBT_PRE_VX);
        boolean frozenBody = frozen && tag.getInt(NBT_PRE_HAS_BODY) == 1;
        if (s.aero && frozenBody) {
            Vec3 stored = new Vec3(tag.getDouble(NBT_PRE_BX), tag.getDouble(NBT_PRE_BY), tag.getDouble(NBT_PRE_BZ));
            Vec3 body = MunitionKinematics.toWorldDir(missile, stored);
            s.bodyX = body.x;
            s.bodyY = body.y;
            s.bodyZ = body.z;
            alignBodyToVelocity(s, body, vel, kind);
        } else if (s.aero && !frozen && tag.contains(NBT_BODY_X)) {
            Vec3 stored = new Vec3(tag.getDouble(NBT_BODY_X), tag.getDouble(NBT_BODY_Y), tag.getDouble(NBT_BODY_Z));
            Vec3 body = MunitionKinematics.toWorldDir(missile, stored);
            s.bodyX = body.x;
            s.bodyY = body.y;
            s.bodyZ = body.z;
            alignBodyToVelocity(s, body, vel, kind);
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
        if (com.yourname.radaraddon.fleet.FleetRound.of(missile) != null)
            desired = com.yourname.radaraddon.fleet.FleetFlight.departureDirection(missile, desired);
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
        s.structG = profile.structG(terminal) * MissileTuning.irGScale(missile);
        s.minControlSpeed = profile.minControlSpeed();
        s.maxTurnDegPerTick = profile.maxTurnDegPerTick();
        s.maxDiveAngleDeg = profile.maxDiveAngleDeg();
        s.overshootRad = kind.isIr()
                ? Math.PI
                : SeekerGLimit.overshootRad(SeekerGLimit.isAi(missile));
        s.terminal = terminal;
        s.ai = SeekerGLimit.isAi(missile) && kind.isAam();
        s.gravity = profile.useGravity() || MissileBurnout.wantsGravity(missile);
        if (missile instanceof com.yourname.radaraddon.fleet.SpikeTvguidedEntity
                || missile instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity)
            s.protectRackDeparture();
        s.distAim = distAim;
        if (MissileFlightProfiles.forEntity(missile) == null) {
            s.powered = false;
        }
        return s;
    }

    private static void alignBodyToVelocity(FlightSample s, Vec3 body, Vec3 vel, AamKind kind) {
        if (!kind.isIr() || vel.lengthSqr() <= 1.0e-6) return;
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

    private static void rememberMotion(Entity missile) {
        if (missile == null) return;
        long now = gameTime(missile);
        var tag = missile.getPersistentData();
        if (tag.getLong(NBT_PRE_TICK) == now && tag.contains(NBT_PRE_VX)) return;
        Vec3 vel = MunitionKinematics.worldDelta(missile);
        if (vel == null) vel = Vec3.ZERO;
        tag.putLong(NBT_PRE_TICK, now);
        tag.putDouble(NBT_PRE_VX, vel.x);
        tag.putDouble(NBT_PRE_VY, vel.y);
        tag.putDouble(NBT_PRE_VZ, vel.z);
        if (tag.contains(NBT_BODY_X)) {
            tag.putInt(NBT_PRE_HAS_BODY, 1);
            tag.putDouble(NBT_PRE_BX, tag.getDouble(NBT_BODY_X));
            tag.putDouble(NBT_PRE_BY, tag.getDouble(NBT_BODY_Y));
            tag.putDouble(NBT_PRE_BZ, tag.getDouble(NBT_BODY_Z));
        } else {
            tag.putInt(NBT_PRE_HAS_BODY, 0);
        }
    }

    private static Vec3 motionForStep(Entity missile) {
        var tag = missile.getPersistentData();
        if (tag.getLong(NBT_PRE_TICK) == gameTime(missile) && tag.contains(NBT_PRE_VX)) {
            return new Vec3(tag.getDouble(NBT_PRE_VX), tag.getDouble(NBT_PRE_VY), tag.getDouble(NBT_PRE_VZ));
        }
        Vec3 live = MunitionKinematics.worldDelta(missile);
        return live == null ? Vec3.ZERO : live;
    }

    private static long gameTime(Entity missile) {
        if (missile.level() != null) return missile.level().getGameTime();
        return missile.tickCount;
    }
}
