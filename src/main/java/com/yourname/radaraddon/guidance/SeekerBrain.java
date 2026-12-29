package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.aam.AamSeekerLogic;
import com.yourname.radaraddon.guidance.aam.AamSeekerOutcome;
import com.yourname.radaraddon.guidance.aam.AamSeekerPhaseContext;
import com.yourname.radaraddon.guidance.aam.AamSeekerResult;
import com.yourname.radaraddon.guidance.aam.IrUncage;
import com.yourname.radaraddon.guidance.aam.SeekerTrackError;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SeekerLampPacket;
import com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight;
import com.yourname.radaraddon.ordnance.OrdinanceGuidance;
import com.yourname.radaraddon.ordnance.OrdinanceKind;
import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import com.yourname.radaraddon.radar.SensorIlluminateIndex;
import com.yourname.radaraddon.sensor.IlluminateKind;
import com.yourname.radaraddon.sensor.IlluminatePulse;
import com.yourname.radaraddon.vs2.ShipAimSelector;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 导引头大脑：万向节视场、灯语、中制导航迹推送。RF 查询走已有 SensorWorldBank 快照。
 * {@code -Dradaraddon.seekerBrain=false} 回到改前逻辑（P0 热路径 fail-closed 仍生效）。
 */
public final class SeekerBrain {

    public static final String PROP = "radaraddon.seekerBrain";
    private static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty(PROP, "true"));
    private static final int SNAP_STALE = 10;
    private static final int LAMP_PERIOD = 4;
    private static final int MAX_LAMPS = 16;
    private static final double SLEW_RADAR = 6.0;
    private static final float GIMBAL_RADAR = 35.0f;

    private SeekerBrain() {}

    public static boolean enabled() {
        return ENABLED;
    }

    public static int snapStaleTicks() {
        return SNAP_STALE;
    }

    public static AamSeekerResult evaluate(ServerLevel level, Entity missile, Vec3 targetPos, Vec3 targetVel,
                                           AamProfile profile, GuidanceContractSpec contract,
                                           AamSeekerPhaseContext phase) {
        try {
            if (level == null || missile == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
                return AamSeekerResult.ok();
            }
            if (enabled() && profile != null && profile.kind() != AamKind.NONE && targetPos != null) {
                slewGimbal(missile, targetPos, profile);
            }
            AamSeekerResult raw = AamSeekerLogic.evaluate(level, missile, targetPos, targetVel, profile, contract, phase);
            // #region agent log
            dbgFoxSeek(missile, raw, targetPos, profile);
            // #endregion
            if (enabled()) {
                raw = applyGimbalMemory(missile, profile, raw);
            }
            stampLamps(level, missile, profile, contract, phase, raw);
            if (enabled()) {
                pushTrack(level, missile, contract, raw);
            }
            return raw;
        } catch (Throwable t) {
            try {
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[SeekerBrain] eval coast {}", missile, t);
            } catch (Throwable ignored) {
            }
            return AamSeekerResult.okInertial(24.0);
        }
    }

    public static void evalOrdinance(OrdinanceMissileEntity missile, CompoundTag nbt) {
        if (missile == null || nbt == null) {
            return;
        }
        if (!(missile.level() instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            return;
        }
        OrdinanceKind guide = OrdinanceGuidance.guideOf(missile);
        if (guide == null || guide == OrdinanceKind.GUIDE_LASER) {
            return;
        }
        // CIC/FCR 弹道中段自己转向。CORE 走 FOX3 HOLD 会把弹冻在发射轴上。
        byte pf = nbt.getByte(OrdinanceBallisticFlight.NBT_PF);
        if (pf == com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_SAM
                || pf == com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_HIGH
                || pf == com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_LOW
                || pf == com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_ALBM
                || pf == com.yourname.radaraddon.ordnance.OrdinanceFirePlan.PROF_AUTO) {
            return;
        }
        AamKind kind = guide == OrdinanceKind.GUIDE_SARH ? AamKind.SARH_FOX1 : AamKind.ARH_FOX3_FAR;
        AamProfile profile = AamProfile.of(kind);
        boolean haveAim = nbt.contains("target_x") || nbt.contains("x_target");
        Vec3 tgt = missile.position();
        if (haveAim) {
            double x = nbt.contains("target_x") ? nbt.getDouble("target_x") : nbt.getDouble("x_target");
            double y = nbt.contains("target_y") ? nbt.getDouble("target_y") : nbt.getDouble("y_target");
            double z = nbt.contains("target_z") ? nbt.getDouble("target_z") : nbt.getDouble("z_target");
            tgt = new Vec3(x, y, z);
        }
        Vec3 tgtVel = Vec3.ZERO;
        long sid = nbt.getLong("target_ship");
        RadarGuidanceLink.ensureBound(sl, missile, sid, true);
        boolean measuredRf = RadarGuidanceLink.managed(missile);
        long tid = nbt.getLong(TrackFile.NBT_TRACK_ID);
        TrackFileSnap track = !measuredRf && tid != 0L ? TrackFile.get(sl, tid).orElse(null) : null;
        if (!measuredRf && track == null && sid != 0L) {
            track = TrackFile.byShip(sl, sid).orElse(null);
        }
        if (track != null) {
            tgt = track.pos();
            tgtVel = track.vel() != null ? track.vel() : Vec3.ZERO;
            haveAim = true;
            if (tid == 0L) {
                nbt.putLong(TrackFile.NBT_TRACK_ID, track.trackId());
            }
        }
        if (measuredRf) {
            var observation = RadarGuidanceLink.effective(sl, missile, sid);
            haveAim = observation != null && observation.usable();
            if (haveAim) {
                tgt = RadarGuidanceLink.position(observation);
                tgtVel = RadarGuidanceLink.velocity(observation);
            }
        }
        if (!haveAim && guide == OrdinanceKind.GUIDE_ARH) {
            haveAim = acquireArh(sl, missile, nbt, profile);
            if (haveAim) {
                tgt = new Vec3(nbt.getDouble("target_x"), nbt.getDouble("target_y"), nbt.getDouble("target_z"));
                sid = nbt.getLong("target_ship");
            }
        }
        if (!haveAim) {
            if (guide == OrdinanceKind.GUIDE_SARH) {
                nbt.putBoolean(OrdinanceGuidance.NBT_HOLD, true);
            }
            return;
        }
        if (sid != 0L && !RadarGuidanceLink.managed(missile)) {
            tgt = ShipAimSelector.resolve(sl, missile, sid, tgt);
            tgtVel = ShipAimSelector.pointVelocity(sl, missile, sid, tgtVel);
        }
        GuidanceContractSpec contract = new GuidanceContractSpec(
                nbt.getLong(TrackFile.NBT_TRACK_ID), sid,
                com.yourname.radaraddon.GuidanceMode.PROPORTIONAL,
                GuidanceMidcourse.INERTIAL_DATALINK,
                guide == OrdinanceKind.GUIDE_SARH ? GuidanceTerminal.PROPORTIONAL : GuidanceTerminal.APN,
                GuidanceLostPolicy.MEMORY_THEN_LOST,
                guide == OrdinanceKind.GUIDE_SARH, false, null, true);
        double dist = tgt != null ? missile.position().distanceTo(tgt) : 1.0e9;
        boolean term = dist <= profile.pitbullRange() || dist <= MissileSeekerRuntime.TERMINAL_RANGE;
        AamSeekerResult r = evaluate(sl, missile, tgt, tgtVel, profile, contract, AamSeekerPhaseContext.of(term));
        if (guide == OrdinanceKind.GUIDE_SARH
                && (r.outcome() == AamSeekerOutcome.LOST || !r.datalinkFresh())) {
            nbt.putBoolean(OrdinanceGuidance.NBT_HOLD, true);
            return;
        }
        if (r.outcome() == AamSeekerOutcome.SEDUCED && r.aimOverride() != null) {
            writeAim(nbt, r.aimOverride());
            return;
        }
        if (r.outcome() == AamSeekerOutcome.LOST) {
            nbt.putBoolean(OrdinanceGuidance.NBT_HOLD, true);
            return;
        }
        if (tgt != null && r.outcome() == AamSeekerOutcome.OK) {
            var observation = RadarGuidanceLink.effective(sl, missile, sid);
            if (RadarGuidanceLink.managed(missile) && observation != null && observation.usable()) {
                tgt = RadarGuidanceLink.position(observation);
            } else if (r.searchInflate() > 0) {
                tgt = AamSeekerLogic.inflateAim(tgt, missile, r.searchInflate(), sl);
            }
            tgt = SeekerTrackError.apply(sl, missile, tgt, profile, r);
            writeAim(nbt, tgt);
        }
    }

    public static Vec3 gimbalWorldDir(Entity missile, Vec3 fallbackFwd) {
        if (missile == null) {
            return fallbackFwd;
        }
        MissileSeekerRuntime rt = MissileSeekerRuntime.get(missile.getUUID());
        Vec3 fwd = fallbackFwd != null && fallbackFwd.lengthSqr() > 1.0e-8
                ? fallbackFwd.normalize() : new Vec3(0, 0, 1);
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 right = fwd.cross(up);
        if (right.lengthSqr() < 1.0e-8) {
            right = fwd.cross(new Vec3(1, 0, 0));
        }
        if (right.lengthSqr() < 1.0e-8) {
            return fwd;
        }
        right = right.normalize();
        up = right.cross(fwd).normalize();
        double az = Math.toRadians(rt.gimbalAzDeg);
        double el = Math.toRadians(rt.gimbalElDeg);
        double ce = Math.cos(el);
        return fwd.scale(ce * Math.cos(az)).add(right.scale(ce * Math.sin(az))).add(up.scale(Math.sin(el)));
    }

    public static void slewGimbal(Entity missile, Vec3 targetPos, AamProfile profile) {
        if (missile == null || targetPos == null) {
            return;
        }
        Vec3 vel = com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(missile);
        Vec3 fwd = vel.lengthSqr() > 1.0e-8 ? vel.normalize() : new Vec3(0, 0, 1);
        Vec3 to = targetPos.subtract(com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile));
        if (to.lengthSqr() < 1.0e-8) {
            return;
        }
        Vec3 los = to.normalize();
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 right = fwd.cross(up);
        if (right.lengthSqr() < 1.0e-8) {
            right = fwd.cross(new Vec3(1, 0, 0));
        }
        if (right.lengthSqr() < 1.0e-8) {
            return;
        }
        right = right.normalize();
        up = right.cross(fwd).normalize();
        double x = los.dot(fwd);
        double y = los.dot(right);
        double z = los.dot(up);
        float wantAz = (float) Math.toDegrees(Math.atan2(y, x));
        float wantEl = (float) Math.toDegrees(Math.asin(Mth.clamp(z, -1.0, 1.0)));
        MissileSeekerRuntime rt = MissileSeekerRuntime.get(missile.getUUID());
        rt.loadGimbal(missile);
        double slew = profile != null ? profile.gimbalSlewDeg() : SLEW_RADAR;
        rt.gimbalAzDeg = approachDeg(rt.gimbalAzDeg, wantAz, slew);
        rt.gimbalElDeg = approachDeg(rt.gimbalElDeg, wantEl, slew);
        float lim = profile != null ? (float) profile.gimbalLimitDeg() : GIMBAL_RADAR;
        rt.gimbalAzDeg = Mth.clamp(rt.gimbalAzDeg, -lim, lim);
        rt.gimbalElDeg = Mth.clamp(rt.gimbalElDeg, -lim, lim);
        rt.storeGimbal(missile);
        Vec3 gim = gimbalWorldDir(missile, fwd);
        double ang = Math.toDegrees(Math.acos(Mth.clamp(gim.normalize().dot(los), -1.0, 1.0)));
        double cone = profile != null ? IrUncage.liveHalfCone(missile, profile) : 18.0;
        double bodyAng = Math.toDegrees(Math.acos(Mth.clamp(x, -1.0, 1.0)));
        rt.losDot = x;
        if (profile != null && profile.isIr()) {
            rt.inFov = bodyAng <= profile.gimbalLimitDeg();
        } else {
            rt.inFov = ang <= cone;
        }
        rt.noteFov(rt.inFov, profile != null ? profile.memoryHoldTicks() : MissileSeekerRuntime.MEM_HOLD);
    }

    public static void noteRf(Entity missile, boolean seen) {
        if (missile == null) {
            return;
        }
        MissileSeekerRuntime rt = MissileSeekerRuntime.get(missile.getUUID());
        rt.lastRfSeen = seen;
        if (missile.level() instanceof ServerLevel sl) {
            rt.lastRfTick = sl.getGameTime();
        }
    }

    public static boolean lastRfSeen(Entity missile, boolean fallback) {
        if (missile == null) {
            return false;
        }
        return MissileSeekerRuntime.get(missile.getUUID()).lastRfSeen;
    }

    public static SeekerViewSnap viewOf(Entity missile, @Nullable AamProfile profile) {
        if (missile == null) {
            return new SeekerViewSnap(0, 0, 18f, false);
        }
        MissileSeekerRuntime rt = MissileSeekerRuntime.get(missile.getUUID());
        float cone = profile != null ? (float) IrUncage.liveHalfCone(missile, profile) : 18f;
        return new SeekerViewSnap(rt.gimbalAzDeg, rt.gimbalElDeg, cone, rt.inFov);
    }

    public static void markG(Entity missile, boolean sat) {
        if (missile == null) {
            return;
        }
        MissileSeekerRuntime.get(missile.getUUID()).gSaturated = sat;
    }

    public static void broadcastLamps(MinecraftServer server) {
        if (server == null || !enabled()) {
            return;
        }
        for (ServerLevel sl : server.getAllLevels()) {
            if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
                continue;
            }
            if ((sl.getGameTime() % LAMP_PERIOD) != 0) {
                continue;
            }
            List<SeekerLampSnap> all = collect(sl);
            if (all.isEmpty()) {
                continue;
            }
            for (ServerPlayer p : sl.players()) {
                if (p == null) {
                    continue;
                }
                List<SeekerLampSnap> near = new ArrayList<>();
                for (SeekerLampSnap s : all) {
                    Entity e = sl.getEntity(s.entityId);
                    if (e == null) {
                        continue;
                    }
                    if (!playerShouldSee(p, sl, e)) {
                        continue;
                    }
                    near.add(s);
                    if (near.size() >= MAX_LAMPS) {
                        break;
                    }
                }
                if (!near.isEmpty()) {
                    RadarAddonNetwork.sendToClient(p, new SeekerLampPacket(near));
                }
            }
        }
    }

    private static List<SeekerLampSnap> collect(ServerLevel sl) {
        List<SeekerLampSnap> out = new ArrayList<>();
        for (var snap : ActiveMissileIndex.all(sl)) {
            Entity e = com.yourname.radaraddon.ActiveMissileIndex.resolve(sl, snap.id());
            if (e == null || !e.isAlive()) {
                continue;
            }
            MissileSeekerRuntime rt = MissileSeekerRuntime.get(e.getUUID());
            if (rt.lamps == 0 && !rt.gSaturated) {
                continue;
            }
            byte flags = rt.gSaturated ? (byte) (rt.lamps | SeekerLampSnap.G) : rt.lamps;
            out.add(new SeekerLampSnap(e.getId(), flags));
            if (out.size() >= 48) {
                break;
            }
        }
        return out;
    }

    private static boolean acquireArh(ServerLevel sl, OrdinanceMissileEntity missile, CompoundTag nbt,
                                     AamProfile profile) {
        Vec3 origin = new Vec3(nbt.getDouble(OrdinanceBallisticFlight.NBT_OX),
                nbt.getDouble(OrdinanceBallisticFlight.NBT_OY),
                nbt.getDouble(OrdinanceBallisticFlight.NBT_OZ));
        double gate = profile != null ? profile.pitbullRange() : 400.0;
        if (missile.position().distanceTo(origin) < gate) {
            return false;
        }
        Vec3 dir = missile.getDeltaMovement();
        if (dir.lengthSqr() < 1.0e-8) {
            dir = OrdinanceBallisticFlight.launchDir(missile);
        }
        if (dir == null || dir.lengthSqr() < 1.0e-8) {
            return false;
        }
        dir = dir.normalize();
        if (enabled()) {
            dir = gimbalWorldDir(missile, dir);
        }
        double cone = profile != null ? profile.seekerHalfConeDeg() : 16.0;
        long skip = com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(missile);
        Vec3 worldPos = com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile);
        Vec3 worldVel = com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(missile).scale(20.0);
        var frame = com.yourname.radaraddon.radar.SensorScanOps.seekerFrame(sl, missile, worldPos,
                worldVel, dir, cone, profile == null ? 400.0 : profile.seekerRange(), 0L);
        double best = Double.POSITIVE_INFINITY;
        long pick = 0L;
        for (var span : frame.spans) {
            if (span == null || span.friend || span.shipId == 0L || span.shipId == skip
                    || (!span.pdPass && span.pd < 0.28f)) continue;
            double distance = span.distance(worldPos.x, worldPos.y, worldPos.z);
            if (distance < best && com.yourname.radaraddon.combat.NavalTargets.allowedArh(sl,missile,span.shipId)) {
                best = distance;
                pick = span.shipId;
            }
        }
        if (pick == 0L) return false;
        var observation = RadarGuidanceLink.observeSeeker(sl, missile, pick, frame);
        if (observation == null || !observation.usable()) return false;
        MissileSeekerRuntime.get(missile.getUUID()).lastSeekerQueryTick = sl.getGameTime();
        nbt.putLong("target_ship", pick);
        RadarGuidanceLink.writeAim(missile, observation);
        return true;
    }

    private static boolean playerShouldSee(ServerPlayer p, ServerLevel sl, Entity e) {
        if (NetworkGuards.isPlayerNear(p, sl, e.blockPosition(), 96.0)) {
            return true;
        }
        long sid = com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(e);
        if (sid != 0L) {
            Vec3 launchPos = com.yourname.radaraddon.radar.RadarContactResolve.pos(sl, sid);
            if (launchPos != null && p.position().distanceToSqr(launchPos) <= 96.0 * 96.0) {
                return true;
            }
        }
        var menu = p.containerMenu;
        if (menu != null) {
            String n = menu.getClass().getSimpleName();
            return n.contains("NavalFc") || n.contains("AirborneFcr") || n.contains("FireControl")
                    || n.contains("Tracking");
        }
        return false;
    }

    private static void stampLamps(ServerLevel level, Entity missile, AamProfile profile,
                                   GuidanceContractSpec contract, AamSeekerPhaseContext phase,
                                   AamSeekerResult raw) {
        MissileSeekerRuntime rt = MissileSeekerRuntime.get(missile.getUUID());
        long sid = contract != null ? contract.shipId() : missile.getPersistentData().getLong("target_ship");
        IlluminatePulse pulse = SensorIlluminateIndex.highest(level, sid);
        boolean stt = pulse != null && (pulse.kind == IlluminateKind.SARH || pulse.kind == IlluminateKind.TRACK
                || pulse.kind == IlluminateKind.PITBULL);
        boolean pb = pulse != null && pulse.kind == IlluminateKind.PITBULL;
        if (RadarGuidanceLink.managed(missile)) {
            var platform = RadarGuidanceLink.platform(level, missile, sid);
            var seeker = rt.seekerTracks.observation(sid, level.getGameTime());
            stt = platform != null && platform.stable();
            pb = rt.seekerActive && seeker != null && seeker.stable();
        }
        if (profile != null && !profile.mediumActive() && (profile.isIr() || phase != null && phase.forceTerminal())) {
            pb = pb || (raw != null && raw.outcome() == AamSeekerOutcome.OK && raw.datalinkFresh());
        }
        boolean dl = raw != null && raw.datalinkFresh() && !pb;
        if (!rt.inFov) {
            pb = false;
            dl = false;
            int lostTicks = profile != null ? profile.memoryLostTicks() : MissileSeekerRuntime.MEM_LOST;
            if (rt.memoryTicks >= lostTicks) {
                stt = false;
            }
        }
        rt.lamps = SeekerLampSnap.pack(dl, stt, pb, rt.gSaturated);
    }

    /** 出锥：短记忆 → 惯导 → 丢锁。红外过久空爆。 */
    private static AamSeekerResult applyGimbalMemory(Entity missile, AamProfile profile, AamSeekerResult raw) {
        if (raw == null) {
            return AamSeekerResult.lost();
        }
        if (raw.outcome() == AamSeekerOutcome.SEDUCED || raw.outcome() == AamSeekerOutcome.AIRBURST
                || raw.outcome() == AamSeekerOutcome.LOST) {
            return raw;
        }
        if (com.yourname.radaraddon.AamDropSafe.inFreefall(missile)
                || com.yourname.radaraddon.AamDropSafe.suppressProximity(missile)) {
            return raw;
        }
        MissileSeekerRuntime rt = MissileSeekerRuntime.get(missile.getUUID());
        if (rt.inFov) {
            return raw;
        }
        int mem = rt.memoryTicks;
        int hold = profile != null ? profile.memoryHoldTicks() : MissileSeekerRuntime.MEM_HOLD;
        int lost = profile != null ? profile.memoryLostTicks() : MissileSeekerRuntime.MEM_LOST;
        boolean ir = profile != null && profile.isIr();
        if (ir) {
            return raw;
        }
        if (!ir && mem > lost) {
            rt.markLost();
            return AamSeekerResult.lost();
        }
        if (mem <= hold) return raw;
        double inf = raw.searchInflate() > 0 ? raw.searchInflate() : 22.0;
        return AamSeekerResult.okInertial(inf);
    }

    private static void pushTrack(ServerLevel level, Entity missile, GuidanceContractSpec contract, AamSeekerResult raw) {
        if (raw == null || !raw.datalinkFresh() || missile == null) {
            return;
        }
        MissileSeekerRuntime rt = MissileSeekerRuntime.get(missile.getUUID());
        long gt = level.getGameTime();
        if (rt.lastTrackPushTick >= 0 && gt - rt.lastTrackPushTick < MissileSeekerRuntime.MID_PERIOD) {
            return;
        }
        rt.lastTrackPushTick = gt;
        long sid = contract != null ? contract.shipId() : missile.getPersistentData().getLong("target_ship");
        if (RadarGuidanceLink.managed(missile)) {
            RadarGuidanceLink.writeAim(missile, RadarGuidanceLink.effective(level, missile, sid));
            return;
        }
        TrackFile.byShip(level, sid).ifPresent(t -> {
            Vec3 p = t.predictedPos(gt);
            CompoundTag nbt = missile.getPersistentData();
            nbt.putDouble("x_target", p.x);
            nbt.putDouble("y_target", p.y);
            nbt.putDouble("z_target", p.z);
            nbt.putLong(TrackFile.NBT_TRACK_ID, t.trackId());
        });
    }

    private static void writeAim(CompoundTag nbt, Vec3 aim) {
        nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
        nbt.putDouble("target_x", aim.x);
        nbt.putDouble("target_y", aim.y);
        nbt.putDouble("target_z", aim.z);
        nbt.putDouble("x_target", aim.x);
        nbt.putDouble("y_target", aim.y);
        nbt.putDouble("z_target", aim.z);
    }

    private static float approachDeg(float cur, float want, double step) {
        float d = Mth.wrapDegrees(want - cur);
        if (Math.abs(d) <= step) {
            return want;
        }
        return cur + (float) Math.copySign(step, d);
    }

    private static void dbgFoxSeek(Entity missile, AamSeekerResult raw, Vec3 targetPos, AamProfile profile) {
        if (missile == null || raw == null || !missile.getPersistentData().getBoolean("ai_controlled")) {
            return;
        }
        AamKind kind = profile == null ? AamKind.NONE : profile.kind();
        if (kind != AamKind.IR_FOX2 && kind != AamKind.ARH_FOX3_FAR && kind != AamKind.AA_IR_RADAR) {
            return;
        }
        String out = raw.outcome() == null ? "null" : raw.outcome().name();
        String prev = missile.getPersistentData().getString("dbg_seek_out");
        int age = missile.tickCount;
        boolean change = !out.equals(prev);
        if (!change && age > 2 && (age % 20) != 0) {
            return;
        }
        missile.getPersistentData().putString("dbg_seek_out", out);
        Vec3 pos = missile.position();
        double dist = targetPos == null ? -1.0 : pos.distanceTo(targetPos);
        Vec3 vel = missile.getDeltaMovement();
        double vdot = 0.0;
        if (targetPos != null && vel.lengthSqr() > 1.0e-8 && pos.distanceToSqr(targetPos) > 1.0e-8) {
            vdot = vel.normalize().dot(targetPos.subtract(pos).normalize());
        }
        String hid = "SEDUCED".equals(out) ? "G2" : ("LOST".equals(out) ? "G3" : (com.yourname.radaraddon.AamDropSafe.inFreefall(missile) ? "G4" : "G5"));
        try {
            long now = System.currentTimeMillis();
            String line = "{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"" + hid
                    + "\",\"location\":\"SeekerBrain.evaluate\",\"message\":\"seek\",\"data\":{\"id\":\""
                    + missile.getUUID() + "\",\"age\":" + age + ",\"kind\":\"" + kind
                    + "\",\"out\":\"" + out + "\",\"sid\":"
                    + missile.getPersistentData().getLong("target_ship") + ",\"dist\":"
                    + Math.round(dist) + ",\"vdot\":" + Math.round(vdot * 100.0)
                    + ",\"cm\":" + com.yourname.radaraddon.guidance.aam.CountermeasureCloud.isCommitted(missile)
                    + ",\"ff\":" + com.yourname.radaraddon.AamDropSafe.inFreefall(missile)
                    + ",\"lost\":" + missile.getPersistentData().getBoolean(com.yourname.radaraddon.guidance.LivingAamGuidance.NBT_LOST)
                    + "},\"timestamp\":" + now + ",\"runId\":\"fox-guide\"}\n";
            if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.write(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
                    line.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
    }
}
