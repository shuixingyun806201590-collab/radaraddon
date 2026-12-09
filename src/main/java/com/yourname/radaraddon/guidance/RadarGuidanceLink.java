package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.ai.acm.AcmRadarPicture;
import com.yourname.radaraddon.airborne.AirborneCrewBus;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.radar.RadarObservation;
import com.yourname.radaraddon.sensor.RadarFrame;
import com.yourname.radaraddon.sensor.RadarSpan;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import com.yourname.radaraddon.wingman.WingmanContactRegistry;
import com.yourname.radaraddon.wingman.WingmanSensorTick;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Exact launch receiver + per-missile seeker observations; never a global target-truth lookup. */
public final class RadarGuidanceLink {
    public static final String NBT_KIND = "radaraddon_rf_source_kind";
    private static final String NBT_POS = "radaraddon_rf_source_pos";
    private static final String NBT_OWNER = "radaraddon_rf_source_owner";
    private static final String NBT_KEY = "radaraddon_rf_source_key";
    private static final String NBT_TARGET = "radaraddon_rf_source_target";
    private static final int AIRBORNE = 1;
    private static final int ACM = 2;
    private static final int WINGMAN = 3;
    private static final ThreadLocal<WeaponLockHit> PENDING = new ThreadLocal<>();
    private static final ThreadLocal<LoyalWingmanEntity> PENDING_WINGMAN = new ThreadLocal<>();

    private RadarGuidanceLink() {}

    /** Covers the synchronous native spawn/Join window without replacing the native launch owner. */
    public static void beginAirborneLaunch(BlockPos radarPos, long target) {
        PENDING_WINGMAN.remove();
        PENDING.set(new WeaponLockHit(target, com.yourname.radaraddon.GuidanceMode.PROPORTIONAL,
                null, false, TrackFileSource.AIRBORNE_RADAR, radarPos));
    }

    public static void endAirborneLaunch() { PENDING.remove(); PENDING_WINGMAN.remove(); }

    /** Exact assembly launch context; native ContraptionRackAccess still creates and owns the round. */
    public static void beginWingmanLaunch(LoyalWingmanEntity wingman, long target) {
        PENDING_WINGMAN.set(wingman);
        PENDING.set(new WeaponLockHit(target, com.yourname.radaraddon.GuidanceMode.PROPORTIONAL,
                null, false, TrackFileSource.AUTONOMOUS, null));
    }

    public static void endWingmanLaunch() { endAirborneLaunch(); }

    static WeaponLockHit pendingLaunch() { return PENDING.get(); }

    public static RadarObservation bindWingmanLaunch(ServerLevel level, Entity missile,
                                                       LoyalWingmanEntity wingman, long target) {
        if (level == null || missile == null || wingman == null || target == 0L
                || !wingman.isAlive() || wingman.level() != level || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        RadarObservation observation;
        if (bound(missile)) observation = platform(level, missile, target);
        else {
            CompoundTag nbt = missile.getPersistentData();
            nbt.putInt(NBT_KIND, WINGMAN);
            nbt.putLong(NBT_OWNER, WingmanContactRegistry.idOf(wingman.getUUID()));
            observation = WingmanSensorTick.observation(wingman, target);
            stamp(missile, target, observation);
        }
        writeAim(missile, observation);
        return observation;
    }

    public static RadarObservation bindAirborneLaunch(ServerLevel level, Entity missile, BlockPos radarPos, long target) {
        if (level == null || missile == null || target == 0L || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        RadarObservation observation = bound(missile) ? platform(level, missile, target)
                : bindAirborne(level, missile, radarPos, target);
        writeAim(missile, observation);
        return observation;
    }

    public static boolean bound(Entity missile) {
        return missile != null && missile.getPersistentData().getInt(NBT_KIND) != 0;
    }

    public static boolean managed(Entity missile) {
        return bound(missile) || missile != null && MissileSeekerRuntime.get(missile.getUUID()).seekerActive;
    }

    /** Native launch paths retain their entity/contract ownership; only the observation source is attached. */
    public static RadarObservation bindLaunch(ServerLevel level, Entity missile, WeaponLockHit hit) {
        if (level == null || missile == null || hit == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        if (AntiRadiationHelper.isArm(missile) || hit.laserIllum()) return null;
        if (bound(missile)) return platform(level, missile, hit.shipId());
        if (hit.source() == TrackFileSource.AIRBORNE_RADAR) {
            return bindAirborne(level, missile, hit.sensorPos(), hit.shipId());
        }
        if (hit.source() != TrackFileSource.AUTONOMOUS && hit.source() != TrackFileSource.AI_CONTROLLER) return null;
        return ensureBound(level, missile, hit.shipId());
    }

    public static RadarObservation ensureBound(ServerLevel level, Entity missile, long target) {
        if (missile == null) return null;
        return ensureBound(level, missile, target, AamKind.fromEntity(missile).isRadar());
    }

    public static RadarObservation ensureBound(ServerLevel level, Entity missile, long target, boolean radarWeapon) {
        if (level == null || missile == null || target == 0L
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || AntiRadiationHelper.isArm(missile)) return null;
        if (bound(missile)) return platform(level, missile, target);
        WeaponLockHit pending = PENDING.get();
        if (pending != null && pending.shipId() == target) {
            LoyalWingmanEntity wingman = PENDING_WINGMAN.get();
            if (wingman != null) return bindWingmanLaunch(level, missile, wingman, target);
            return bindAirborneLaunch(level, missile, pending.sensorPos(), target);
        }
        if (!radarWeapon) return null;
        long owner = BreadMissileVsSafety.launchShipId(missile);
        if (owner == 0L) return null;
        if (WingmanContactRegistry.isWingmanId(owner)) {
            LoyalWingmanEntity wingman = WingmanContactRegistry.resolveLaunch(level, owner);
            return wingman == null ? null : bindWingmanLaunch(level, missile, wingman, target);
        }
        BlockPos position = AirborneCrewBus.radarOf(owner);
        AirborneRadarBlockEntity radar = receiver(level, position);
        if (radar != null && radar.getRadarLockedShipIds().contains(target))
            return bindAirborne(level, missile, position, target);
        if (AcmRadarPicture.hasReceiver(level, owner)) {
            CompoundTag nbt = missile.getPersistentData();
            RadarObservation observation = AcmRadarPicture.observation(level, owner, target);
            nbt.putInt(NBT_KIND, ACM);
            nbt.putLong(NBT_OWNER, owner);
            stamp(missile, target, observation);
            return observation;
        }
        return null;
    }

    private static RadarObservation bindAirborne(ServerLevel level, Entity missile, BlockPos position, long target) {
        CompoundTag nbt = missile.getPersistentData();
        nbt.putInt(NBT_KIND, AIRBORNE);
        if (position != null) nbt.putLong(NBT_POS, position.asLong());
        AirborneRadarBlockEntity radar = receiver(level, position);
        RadarObservation observation = radar == null ? null : radar.getRadarObservation(target);
        if (observation != null && !radar.isRfReady()) observation = observation.memoryAt(level.getGameTime());
        stamp(missile, target, observation);
        return observation;
    }

    private static void stamp(Entity missile, long target, RadarObservation observation) {
        CompoundTag nbt = missile.getPersistentData();
        nbt.putLong(NBT_TARGET, target);
        nbt.putLong(NBT_KEY, observation == null ? 0L : observation.sourceKey);
        MissileSeekerRuntime.get(missile.getUUID()).lastPlatformObservation = observation;
    }

    private static AirborneRadarBlockEntity receiver(ServerLevel level, BlockPos position) {
        if (position == null) return null;
        var block = ExistingBlockEntities.get(level, position);
        return block instanceof AirborneRadarBlockEntity radar && !radar.isRemoved() ? radar : null;
    }

    /** A removed/rebound receiver can supply only the old bounded memory, never a replacement's track. */
    public static RadarObservation platform(ServerLevel level, Entity missile, long target) {
        if (level == null || missile == null || !bound(missile)) return null;
        CompoundTag nbt = missile.getPersistentData();
        if (target != nbt.getLong(NBT_TARGET)) return null;
        long now = level.getGameTime();
        RadarObservation current = null;
        if (nbt.getInt(NBT_KIND) == AIRBORNE && nbt.contains(NBT_POS)) {
            AirborneRadarBlockEntity radar = receiver(level, BlockPos.of(nbt.getLong(NBT_POS)));
            if (radar != null) {
                current = radar.getRadarObservation(target);
                if (current != null && !radar.isRfReady()) current = current.memoryAt(now);
            }
        } else if (nbt.getInt(NBT_KIND) == ACM) {
            current = AcmRadarPicture.observation(level, nbt.getLong(NBT_OWNER), target);
        } else if (nbt.getInt(NBT_KIND) == WINGMAN) {
            LoyalWingmanEntity wingman = WingmanContactRegistry.resolveLaunch(level, nbt.getLong(NBT_OWNER));
            if (wingman != null) current = WingmanSensorTick.observation(wingman, target);
        }
        MissileSeekerRuntime runtime = MissileSeekerRuntime.get(missile.getUUID());
        long key = nbt.getLong(NBT_KEY);
        if (current != null && current.targetId == target && key != 0L && current.sourceKey == key) {
            runtime.lastPlatformObservation = current;
            return current.usable() ? current : null;
        }
        RadarObservation previous = runtime.lastPlatformObservation;
        if (previous == null || previous.targetId != target || previous.sourceKey != key) return null;
        RadarObservation memory = previous.memoryAt(now);
        return memory.usable() ? memory : null;
    }

    /** Platform datalink and terminal seeker use the same measurement/age contract. */
    public static RadarObservation effective(ServerLevel level, Entity missile, long target) {
        if (level == null || missile == null || target == 0L) return null;
        MissileSeekerRuntime runtime = MissileSeekerRuntime.get(missile.getUUID());
        RadarObservation seeker = runtime.seekerActive ? runtime.seekerTracks.observation(target, level.getGameTime()) : null;
        if (seeker != null && seeker.usable()) return seeker;
        return platform(level, missile, target);
    }

    public static SharedTargetPredictSnap prediction(ServerLevel level, Entity missile, long target) {
        RadarObservation observation = effective(level, missile, target);
        return observation == null ? null : new SharedTargetPredictSnap(position(observation), velocity(observation),
                10.0, 10.0, 10.0, observation.evaluationTick);
    }

    public static long seekerKey(Entity missile) {
        long key = missile.getUUID().getMostSignificantBits()
                ^ Long.rotateLeft(missile.getUUID().getLeastSignificantBits(), 23) ^ 0x5345454b45524c4bL;
        return key == 0L ? 1L : key;
    }

    /** Query returns already noisy measurements. It must never be reweighted from a fake target AABB. */
    public static RadarObservation observeSeeker(ServerLevel level, Entity missile, long target, RadarFrame frame) {
        MissileSeekerRuntime runtime = MissileSeekerRuntime.get(missile.getUUID());
        runtime.seekerActive = true;
        runtime.seekerTracks.setSourceKey(seekerKey(missile));
        runtime.seekerTracks.setCapturePolicy(2, 3);
        runtime.seekerTracks.setRevisitTicks(MissileSeekerRuntime.MID_PERIOD);
        long now = level.getGameTime();
        RadarSpan span = frame == null ? null : frame.spanOf(target);
        if (span != null && span.measurementTick != Long.MIN_VALUE && span.measurementTick <= now
                && (span.pdPass || span.pd >= 0.28f)) {
            runtime.seekerTracks.observe(target, span.cx, span.cy, span.cz, span.vx, span.vy, span.vz,
                    span.measurementTick, false, false, span.pd, span.margin, span.positionErrorMeters, span.velocityErrorMps);
        }
        // prune() releases an expired capture without changing the assigned target identity.
        // requestCapture is idempotent while live, and starts fresh acquisition after that expiry.
        if (runtime.seekerTracks.requestCapture(target, now)) {
            if (runtime.seekerTarget != 0L && runtime.seekerTarget != target)
                runtime.seekerTracks.releaseCapture(runtime.seekerTarget);
            runtime.seekerTarget = target;
        }
        runtime.seekerTracks.prune(now);
        return runtime.seekerTracks.observation(target, now);
    }

    /** Only an already-active ARH may search again without a surviving platform estimate. */
    public static boolean canReacquireActive(Entity missile, long target) {
        if (missile == null || !missile.isAlive() || target == 0L
                || !(missile.level() instanceof ServerLevel level)
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || BreadMissileVsSafety.isSameAsLaunchShip(missile, target)
                || com.yourname.radaraddon.AamDropSafe.isDud(missile)
                || com.yourname.radaraddon.AamDropSafe.inFreefall(missile)
                || com.yourname.radaraddon.AamDropSafe.suppressProximity(missile)
                || SeekerGLimit.overshot(missile)
                || com.yourname.radaraddon.guidance.aam.CountermeasureCloud.isCommitted(missile)) return false;
        if (bound(missile) && missile.getPersistentData().getLong(NBT_TARGET) != target) return false;
        // fromEntity cleans legacy VLS kind tags; an unrelated loss check must not mutate those rounds.
        if (AamKind.isVlsMunitionName(missile.getClass().getName())) return false;
        AamKind kind = AamKind.fromEntity(missile);
        return (kind == AamKind.ARH_FOX3_MED || kind == AamKind.ARH_FOX3_FAR)
                && MissileSeekerRuntime.get(missile.getUUID()).seekerActive;
    }

    /**
     * The MGS observation gate precedes normal seeker evaluation. Once all memories expire,
     * keep this receiver sampling its present field of view; an expired aim is never a new observation.
     */
    public static RadarObservation reacquireActive(ServerLevel level, Entity missile, long target) {
        if (level == null || !canReacquireActive(missile, target) || missile.level() != level) return null;
        MissileSeekerRuntime runtime = MissileSeekerRuntime.get(missile.getUUID());
        long now = level.getGameTime();
        if (runtime.lastSeekerQueryTick < 0L || now < runtime.lastSeekerQueryTick
                || now - runtime.lastSeekerQueryTick >= MissileSeekerRuntime.MID_PERIOD) {
            Vec3 pos = com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile);
            Vec3 vel = com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(missile);
            // AbstractArrow's rendered look uses a different attitude convention; keep the world-space rack bore.
            Vec3 bore = com.yourname.radaraddon.AamDropSafe.getLaunchDir(missile);
            Vec3 dir = vel.lengthSqr() > 1.0e-8 ? vel.normalize() : bore;
            if (dir == null || dir.lengthSqr() < 1.0e-8) return null;
            if (SeekerBrain.enabled()) dir = SeekerBrain.gimbalWorldDir(missile, dir);
            AamProfile profile = AamProfile.of(AamKind.fromEntity(missile));
            // Same loss-search cone and sampling period as AamSeekerLogic's normal active query.
            RadarFrame frame = com.yourname.radaraddon.radar.SensorScanOps.seekerFrame(
                    level, missile, pos, vel.scale(20.0), dir,
                    profile.seekerHalfConeDeg() + 4.0, profile.seekerRange(), target);
            runtime.lastSeekerQueryTick = now;
            RadarObservation observation = observeSeeker(level, missile, target, frame);
            SeekerBrain.noteRf(missile, observation != null && observation.stable());
            return observation;
        }
        return runtime.seekerTracks.observation(target, now);
    }

    public static Vec3 position(RadarObservation observation) {
        return observation == null ? null : new Vec3(observation.x, observation.y, observation.z);
    }

    public static Vec3 velocity(RadarObservation observation) {
        return observation == null ? Vec3.ZERO : new Vec3(observation.vx, observation.vy, observation.vz);
    }

    public static void writeAim(Entity missile, RadarObservation observation) {
        if (missile == null || observation == null || !observation.usable()) return;
        CompoundTag nbt = missile.getPersistentData();
        nbt.putDouble("target_x", observation.x); nbt.putDouble("x_target", observation.x);
        nbt.putDouble("target_y", observation.y); nbt.putDouble("y_target", observation.y);
        nbt.putDouble("target_z", observation.z); nbt.putDouble("z_target", observation.z);
        nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
    }
}
