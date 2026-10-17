package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.MissileDynamics;
import com.yourname.radaraddon.MissileFlightProfile;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.aam.AamSeekerLogic;
import com.yourname.radaraddon.guidance.aam.AamSeekerOutcome;
import com.yourname.radaraddon.guidance.aam.AamSeekerPhaseContext;
import com.yourname.radaraddon.guidance.aam.AamSeekerResult;
import com.yourname.radaraddon.guidance.aam.SeekerTrackError;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * UUID/频道生物目标的空空制导。替代 MCreator trail 直接写 10 格/tick 速度的旧路径。
 */
public final class LivingAamGuidance {

    private static final String PREV_VX = "radaraddon_liv_pvx";
    private static final String PREV_VY = "radaraddon_liv_pvy";
    private static final String PREV_VZ = "radaraddon_liv_pvz";
    public static final String NBT_LOST = "radaraddon_living_lost";

    private LivingAamGuidance() {}

    public static AamSeekerOutcome guide(ServerLevel level, Entity missile, Entity target, AamProfile profile) {
        if (level == null || missile == null || target == null || profile == null
                || !target.isAlive() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return AamSeekerOutcome.LOST;
        }
        Vec3 missilePos = com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile);
        Vec3 targetPos = target.position().add(0.0, target.getBbHeight() * 0.45, 0.0);
        Vec3 targetVel = target.getDeltaMovement().scale(20.0);
        double dist = missilePos.distanceTo(targetPos);
        boolean terminal = dist <= MissileSeekerRuntime.TERMINAL_RANGE;
        if (!terminal && dist >= Math.max(missile.getDeltaMovement().length() * 2.0, 8.0)) {
            com.yourname.radaraddon.flight.FlightPublisher.applyPending(missile);
        }
        AamProfile liveProfile = profile.forLivingTarget();
        AamSeekerResult result = SeekerBrain.evaluate(level, missile, targetPos, targetVel, liveProfile, null,
                AamSeekerPhaseContext.of(terminal));
        if (result.outcome() == AamSeekerOutcome.LOST && liveProfile.isIr()) {
            com.yourname.radaraddon.flight.FlightPublisher.hold(missile);
            return result.outcome();
        }
        if (result.outcome() == AamSeekerOutcome.AIRBURST
                || result.outcome() == AamSeekerOutcome.LOST) {
            lose(missile);
            return result.outcome();
        }

        Vec3 aim = result.aimOverride() != null ? result.aimOverride() : targetPos;
        if (result.searchInflate() > 0.0 && !liveProfile.isIr()) {
            aim = AamSeekerLogic.inflateAim(aim, missile, result.searchInflate(), level);
        }
        aim = SeekerTrackError.apply(level, missile, aim, liveProfile, result);
        MissileSeekerRuntime runtime = MissileSeekerRuntime.get(missile.getUUID());
        if (!runtime.shouldSteerThisTick(level.getGameTime(), dist,
                terminal || runtime.phase == SeekerPhase.LOST_MEMORY)) {
            com.yourname.radaraddon.flight.FlightPublisher.hold(missile);
            return result.outcome();
        }

        Vec3 vel = com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(missile);
        double speed = Math.max(0.05, vel.length());
        MissileFlightProfile flight = MissileFlightProfiles.forEntity(missile);
        GuidanceMode mode = GuidanceMode.fromString(
                missile.getPersistentData().getString("radaraddon_guidance"));
        if (liveProfile.isIr()) {
            mode = GuidanceMode.PURSUIT;
        }
        Vec3 desired;
        if (mode == GuidanceMode.PURSUIT || dist < 6.0) {
            desired = aim.subtract(missilePos);
        } else {
            CompoundTag nbt = missile.getPersistentData();
            Vec3 prev = nbt.contains(PREV_VX)
                    ? new Vec3(nbt.getDouble(PREV_VX), nbt.getDouble(PREV_VY), nbt.getDouble(PREV_VZ))
                    : null;
            Vec3 intercept = MissileGuidanceSystem.computeInterceptPoint(
                    missilePos, Math.max(15.0, speed * 20.0), aim, targetVel);
            ProportionalNavCmd cmd = ProportionalNav.compute(
                    missilePos, vel, aim, targetVel, prev,
                    mode == GuidanceMode.APN, intercept);
            double gMax = MissileDynamics.availableG(missile, flight, speed, terminal,
                    SeekerGLimit.isAi(missile));
            // #region agent log
            if (SeekerGLimit.isAi(missile) && (missile.tickCount % 20) == 0) {
                com.yourname.radaraddon.deadlystrike.FoxGuideLog.emit("H3", "LivingAamGuidance.tick", "steer",
                        "{\"id\":\"" + missile.getUUID() + "\",\"g\":" + (int) gMax
                                + ",\"dist\":" + (int) dist + ",\"sat\":" + SeekerGLimit.saturated(cmd, gMax) + "}");
            }
            // #endregion
            boolean saturated = SeekerGLimit.saturated(cmd, gMax);
            cmd = SeekerGLimit.clamp(cmd, speed, gMax);
            SeekerBrain.markG(missile, saturated);
            desired = cmd.desiredDir();
            nbt.putDouble(PREV_VX, targetVel.x);
            nbt.putDouble(PREV_VY, targetVel.y);
            nbt.putDouble(PREV_VZ, targetVel.z);
        }
        if (desired != null && desired.lengthSqr() > 1.0e-8
                && com.yourname.radaraddon.guidance.aam.AamKind.fromEntity(missile).isAam()) {
            if (AamPassGate.suppress(missile, targetPos, targetVel, false, livingId(target))) {
                com.yourname.radaraddon.flight.FlightPublisher.hold(missile);
                return result.outcome();
            }
            Vec3 los = aim.subtract(missilePos);
            double losLen = los.length();
            double losRad = 0.0;
            if (speed > 1.0e-6 && losLen > 1.0e-6) {
                Vec3 velNow = missile.getDeltaMovement();
                if (velNow != null && velNow.lengthSqr() > 1.0e-8) {
                    double dot = Math.max(-1.0, Math.min(1.0, velNow.normalize().dot(los.normalize())));
                    losRad = Math.acos(dot);
                }
            }
            double gateG = MissileDynamics.availableG(missile, flight, speed, terminal, SeekerGLimit.isAi(missile));
            if (!AamRecover.allow(losRad, SeekerGLimit.overshootRad(SeekerGLimit.isAi(missile)),
                    speed, gateG, losLen)) {
                SeekerGLimit.markOvershoot(missile);
                com.yourname.radaraddon.flight.FlightPublisher.hold(missile);
                lose(missile);
                return result.outcome();
            }
        }
        if (desired == null || desired.lengthSqr() < 1.0e-8
                || !com.yourname.radaraddon.flight.FlightPublisher.steer(
                        missile, desired, flight, terminal, dist)) {
            if (SeekerGLimit.overshot(missile)) lose(missile);
        }
        return result.outcome();
    }

    private static long livingId(Entity target) {
        if (target == null) return 0L;
        long id = target.getUUID().getMostSignificantBits() ^ target.getUUID().getLeastSignificantBits();
        if (id != 0L) return id;
        return target.getId() == 0 ? 1L : target.getId();
    }

    private static void lose(Entity missile) {
        if (missile == null) return;
        CompoundTag nbt = missile.getPersistentData();
        nbt.putBoolean(NBT_LOST, true);
        nbt.remove("target");
        nbt.putBoolean("radaraddon_guided", false);
        MissileSeekerRuntime.get(missile.getUUID()).markLost();
    }
}
