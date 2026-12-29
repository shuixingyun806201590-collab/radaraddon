package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.guidance.SeekerBrain;
import com.yourname.radaraddon.guidance.GuidanceContractSpec;
import com.yourname.radaraddon.guidance.RadarGuidanceLink;
import com.yourname.radaraddon.radar.RadarObservation;
import com.yourname.radaraddon.radar.SensorIlluminateIndex;
import com.yourname.radaraddon.sensor.IlluminateKind;
import com.yourname.radaraddon.sensor.IlluminatePulse;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 雷达空空导引头：FOV、半主动照射、箔条诱饵叠、窄陷波、ECM、数据链质量。
 * 红外弹由 guidance/ir 导引头负责（IR-R1/R2）；{@link #sunDirection} 仍供其使用。
 */
public final class AamSeekerLogic {

    /** 窄陷波：闭合速度上限（块/tick） */
    public static final double NOTCH_CLOSING_MAX = 0.55;
    /** 窄陷波：速度与视线夹角须在 90°±此值内 */
    public static final double NOTCH_BEAM_TOL_DEG = 12.0;
    /** 陷波需连续维持的 tick */
    public static final int NOTCH_HOLD_TICKS = 8;

    private AamSeekerLogic() {}

    public static AamSeekerResult evaluate(ServerLevel level, Entity missile, Vec3 targetPos, Vec3 targetVel,
                                  AamProfile profile, GuidanceContractSpec contract,
                                  AamSeekerPhaseContext phase) {
        if (profile == null || profile.kind() == AamKind.NONE) return AamSeekerResult.ok();
        // 挂架自由落体 / 近炸保险期：不做 pitbull 锥判，避免出膛朝向未对准就 LOST
        if (com.yourname.radaraddon.AamDropSafe.inFreefall(missile)
                || com.yourname.radaraddon.AamDropSafe.suppressProximity(missile)) {
            long sid = contract != null ? contract.shipId()
                    : missile.getPersistentData().getLong("target_ship");
            boolean illum = sid != 0 && isStillIlluminated(level, sid, missile);
            return illum ? AamSeekerResult.ok() : AamSeekerResult.okInertial(12.0);
        }
        Vec3 pos = com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile);
        Vec3 vel = com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(missile);
        if (vel.lengthSqr() < 1e-8 && AamDropSafe.getLaunchDir(missile) == null) return AamSeekerResult.ok();
        // 冷发射窗口：FOV/锥判用挂架光轴，不跟下坠速度低头
        Vec3 bore = AamDropSafe.getLaunchDir(missile);
        Vec3 dir;
        if (bore != null && (AamDropSafe.inFreefall(missile)
                || missile.tickCount <= AamDropSafe.freefallTicks(missile) + 25)) {
            dir = bore;
        } else if (vel.lengthSqr() > 1e-8) {
            dir = vel.normalize();
        } else {
            dir = bore;
        }
        if (dir == null) return AamSeekerResult.ok();
        if (SeekerBrain.enabled()) {
            dir = SeekerBrain.gimbalWorldDir(missile, dir);
        }

        DecoySim stuck = CountermeasureCloud.committedSim(level, missile);
        if (stuck != null && stuck.alive()) {
            return AamSeekerResult.seduced(stuck.pos());
        }
        var tag = missile.getPersistentData();
        if (CountermeasureCloud.isCommitted(missile)) {
            CountermeasureCloud.clearCommit(missile);
            tag.putLong("ir_seduced_coast", level.getGameTime());
        }
        long age = tag.contains("ir_seduced_coast") ? level.getGameTime() - tag.getLong("ir_seduced_coast") : -1;
        if (age > 20) {
            tag.remove("ir_seduced_coast");
            return AamSeekerResult.lost();
        }
        AamSeekerResult result = acquire(level, missile, targetPos, targetVel, profile, contract, phase, pos, vel, dir);
        if (age >= 0) {
            if (result.outcome() == AamSeekerOutcome.LOST) return AamSeekerResult.okInertial(16.0);
            if (result.datalinkFresh() || result.outcome() != AamSeekerOutcome.OK) tag.remove("ir_seduced_coast");
        }
        return result;
    }

    private static AamSeekerResult acquire(ServerLevel level, Entity missile, Vec3 targetPos, Vec3 targetVel,
            AamProfile profile, GuidanceContractSpec contract, AamSeekerPhaseContext phase, Vec3 pos, Vec3 vel, Vec3 dir) {
        long shipId = contract != null ? contract.shipId()
                : missile.getPersistentData().getLong("target_ship");
        if (profile.isRadar() && shipId != 0) {
            Vec3 decoy = com.yourname.radaraddon.ew.EwPodIndex.decoyAim(level, shipId, pos, targetPos, targetVel);
            if (decoy != null) {
                double cl = com.yourname.radaraddon.ew.EwBurnThrough.closing(pos, targetPos, vel, targetVel);
                float p = com.yourname.radaraddon.ew.EwPodIndex.spoofMissileChance(level, shipId, cl, pos.distanceTo(targetPos));
                if (p > 0f && level.random.nextFloat() < p) {
                    if (pos.distanceTo(targetPos) < 32.0 && level.random.nextFloat() < 0.42f) {
                        return AamSeekerResult.airburst();
                    }
                    return AamSeekerResult.seduced(decoy);
                }
            }
        }
        double dist = pos.distanceTo(targetPos);

        // The datalink belongs to the exact launch receiver; its remembered plot is never a new sample.
        RadarObservation platform = RadarGuidanceLink.platform(level, missile, shipId);
        boolean linked = RadarGuidanceLink.bound(missile);
        boolean illuminated = linked ? platform != null && platform.stable()
                : shipId != 0 && isStillIlluminated(level, shipId, missile);
        boolean arh = profile.kind() == AamKind.ARH_FOX3_FAR
                || (profile.isRadar() && !profile.requiresIllumination());
        double searchInflate = platform != null && !platform.stable()
                ? Math.min(80.0, platform.positionErrorMeters) : 0.0;
        if (arh && !illuminated && searchInflate == 0.0) searchInflate = 18.0 + Math.min(40.0, dist * 0.04);
        boolean ownTrackStable = false;

        int age = missile.tickCount;
        boolean staggerOk = AamSalvoCoordinator.staggerReady(missile, age);

        // pitbull：半主动全程；主动需距离+齐射延迟
        boolean pitbull = profile.mediumActive()
                ? profile.mediumSeekerReady(dist, staggerOk,
                        com.yourname.radaraddon.guidance.MissileSeekerRuntime.get(missile.getUUID()).seekerActive)
                : profile.requiresIllumination()
                    || (staggerOk && (dist <= profile.pitbullRange() + searchInflate * 0.5 || phase.forceTerminal()));

        if (!pitbull && arh) {
            if (linked && platform == null) return AamSeekerResult.lost();
            return illuminated ? AamSeekerResult.ok() : AamSeekerResult.okInertial(searchInflate);
        }
        if (profile.requiresIllumination() && !illuminated) {
            com.yourname.radaraddon.guidance.MissileSeekerRuntime.get(missile.getUUID()).seekerTracks.loseObservations();
            return linked && platform != null && platform.usable()
                    ? AamSeekerResult.okInertial(Math.max(searchInflate, 16.0)) : AamSeekerResult.lost();
        }

        if (pitbull) {
            Vec3 toT = targetPos.subtract(pos);
            double liveHalf = IrUncage.liveHalfCone(missile, profile);
            if (toT.lengthSqr() > 1e-8 && !SeekerBrain.enabled()) {
                double halfCone = liveHalf + (searchInflate > 0 ? 4.0 : 0);
                double ang = angleDeg(dir, toT);
                String cn = missile.getClass().getName().toLowerCase();
                boolean shipAa = cn.contains("antiairmissiletanshe");
                if (ang > halfCone) {
                    int out = missile.getPersistentData().getInt("aam_out_cone") + 1;
                    missile.getPersistentData().putInt("aam_out_cone", out);
                    if (shipAa) {
                        if (out > profile.memoryLostTicks()) return AamSeekerResult.lost();
                    } else {
                        // 雷达弹（SARH/ARH）：锥外不硬丢锁。
                        // 硬 LOST 会导致 MGS continue 永不进 guideMissile，
                        // 而 trail 仍认 radarGuided → 只剩 ServerEvents 写坐标、弹体悬停。
                        if (out > profile.memoryHoldTicks()) {
                            return AamSeekerResult.okInertial(Math.max(searchInflate, 22.0));
                        }
                    }
                } else {
                    missile.getPersistentData().putInt("aam_out_cone", 0);
                }
            }
            if (profile.isRadar()) {
                com.yourname.radaraddon.guidance.MissileSeekerRuntime rt =
                        com.yourname.radaraddon.guidance.MissileSeekerRuntime.get(missile.getUUID());
                boolean coast = SeekerBrain.enabled() && !rt.inFov
                        && rt.memoryTicks >= profile.memoryHoldTicks();
                if (!coast) {
                    double cone = profile.seekerHalfConeDeg() + (searchInflate > 0 ? 4.0 : 0);
                    long now = level.getGameTime();
                    RadarObservation observation;
                    if (rt.lastSeekerQueryTick < 0L || now < rt.lastSeekerQueryTick
                            || now - rt.lastSeekerQueryTick >= com.yourname.radaraddon.guidance.MissileSeekerRuntime.MID_PERIOD) {
                        var frame = com.yourname.radaraddon.radar.SensorScanOps.seekerFrame(
                                level, missile, pos, vel.scale(20.0), dir, cone, profile.seekerRange(), shipId);
                        rt.lastSeekerQueryTick = now;
                        observation = RadarGuidanceLink.observeSeeker(level, missile, shipId, frame);
                    } else {
                        observation = rt.seekerTracks.observation(shipId, now);
                    }
                    ownTrackStable = observation != null && observation.stable();
                    SeekerBrain.noteRf(missile, ownTrackStable);
                    if (!ownTrackStable) {
                        // No truth fallback: preserve only this receiver's measured coast or the platform's estimate.
                        if (observation == null && linked && platform == null) return AamSeekerResult.lost();
                        double error = observation == null ? 16.0 : Math.min(80.0, observation.positionErrorMeters);
                        return AamSeekerResult.okInertial(Math.max(searchInflate, error));
                    }
                    targetPos = RadarGuidanceLink.position(observation);
                    targetVel = RadarGuidanceLink.velocity(observation);
                }

            }
        }

        // Only the legacy IR-only path here. Dedicated IR receivers retain ownership of their own tracks.
        if (profile.kind().isIrOnly() && pitbull) {
            double liveHalf = IrUncage.liveHalfCone(missile, profile);
            List<CountermeasureDecoy> flares = CountermeasureCloud.inSeeker(
                    level, pos, dir, targetPos, liveHalf,
                    profile.seekerRange(), CountermeasureCloud.TYPE_FLARE);
            CountermeasureDecoy pick = null;
            double flareApp = 0.0;
            double pickApp = 0.0;
            for (CountermeasureDecoy f : flares) {
                if (f == null || f.pos() == null) continue;
                double a = IrHeatIndex.apparent(IrHeatIndex.FLARE_HEAT, pos.distanceTo(f.pos()));
                flareApp += a;
                if (a > pickApp) {
                    pickApp = a;
                    pick = f;
                }
            }
            double shipHeat = shipId != 0 ? IrHeatIndex.heatOfShip(level, shipId) : 0.0;
            double aspectW = IrHeatIndex.aspectWeight(targetVel, pos.subtract(targetPos));
            double effShipHeat = shipHeat * aspectW;
            IrHeatMemo heatMemo = IrHeatIndex.memoOfShip(shipId);
            float hullW = heatMemo != null && heatMemo.hullWidth > 0.0f ? heatMemo.hullWidth : 4.0f;
            float hullH = heatMemo != null && heatMemo.hullHeight > 0.0f ? heatMemo.hullHeight : 2.5f;

            com.yourname.radaraddon.guidance.optical.SeekerOpticalProfile optProfile =
                    com.yourname.radaraddon.guidance.optical.AnalyticalSeekerStateCache.profileForAamEntity(missile, profile.kind());
            com.yourname.radaraddon.guidance.optical.AnalyticalSeekerState st =
                    com.yourname.radaraddon.guidance.optical.AnalyticalSeekerStateCache.of(missile);
            Vec3 tgtVelSafe = targetVel != null ? targetVel : Vec3.ZERO;
            Vec3 decVelApprox = tgtVelSafe.scale(0.35).add(0.0, -0.25, 0.0);
            com.yourname.radaraddon.guidance.optical.AnalyticalOpticalSeeker.resolveDual(
                    level, pos, dir, targetPos, tgtVelSafe, effShipHeat, hullW, hullH,
                    pick != null ? pick.pos() : null, decVelApprox, pick != null ? IrHeatIndex.FLARE_HEAT : 0.0,
                    optProfile, st.template, false, st.sample);

            if (st.sample.valid) {
                if (pick != null && !st.sample.hasFlag(com.yourname.radaraddon.guidance.modular.SensorSample.FLAG_FLARE_SUSPECT)) {
                    Vec3 resolvedAim = new Vec3(st.sample.aimX, st.sample.aimY, st.sample.aimZ);
                    double shiftToDecoy = resolvedAim.distanceTo(targetPos);
                    double decoyDistToTgt = pick.pos().distanceTo(targetPos);
                    boolean pulledByFlare = decoyDistToTgt > 0.5 && shiftToDecoy > Math.min(2.5, decoyDistToTgt * 0.45);
                    if (pulledByFlare && IrHeatIndex.flareBeatsShip(effShipHeat, dist, flareApp)) {
                        CountermeasureCloud.commit(missile, pick.id());
                        return AamSeekerResult.seduced(resolvedAim);
                    }
                }
                if (st.sample.hasFlag(com.yourname.radaraddon.guidance.modular.SensorSample.FLAG_SMOKE_LOW_T)
                        && st.sample.confidence < 0.25f) {
                    return AamSeekerResult.okInertial(8.0);
                }
            }
        }


        // Chaff deception is distinct from the kernel's Doppler and noise-jamming terms.
        if (profile.isRadar() && pitbull) {
            // Noise jamming and Doppler loss are already in the one receiver-target RF margin.
            // Chaff/spoof selection remains a separate deception process.
            List<CountermeasureDecoy> chaffs = CountermeasureCloud.inSeeker(
                    level, pos, dir, targetPos, profile.seekerHalfConeDeg() + 6.0,
                    profile.seekerRange(), CountermeasureCloud.TYPE_CHAFF);
            CountermeasureDecoy chaffPick = pickDecoy(chaffs, pos, targetPos);
            double ghz = ChaffDipole.seekerGhz(level, missile, profile.kind(), shipId);
            double dipole = ChaffDipole.response(ghz);
            double pChaff = 0;
            if (chaffPick != null && ChaffDipole.worthRolling(dipole)) {
                float sigma = ChaffDipole.echoSigma(level, shipId, pos, ghz);
                double scale = dipole * ChaffDipole.contest(dipole, sigma);
                pChaff = StackedSeduceChance.stacked(
                        Math.max(0.22, profile.notchLoseChance()) * scale, chaffs.size());
                if (nearTargetLos(pos, targetPos, chaffPick.pos())) {
                    pChaff = Math.max(pChaff, 0.55 * scale);
                }
            }
            // BAL1: the roll below repeats every tick (4 decoys ~38 %/tick: a player's round never got through a campaign AI's salvo);
            // a player's round at a live campaign aircraft rolls once per decoy, at pm_chaff of the chance (PlayerAirFuze.chaffSeduces).
            if (chaffPick != null && pChaff > 0
                    && com.yourname.radaraddon.campaign.PlayerAirFuze.chaffSeduces(level, missile, shipId, chaffPick.id(), pChaff)) {
                CountermeasureCloud.commit(missile, chaffPick.id());
                return AamSeekerResult.seduced(chaffPick.pos());
            }
        }


        Vec3 toOpen = targetPos.subtract(pos);
        if (toOpen.lengthSqr() > 1e-6 && vel.lengthSqr() > 1e-8 && dist > 8.0) {
            double closingBpt = vel.dot(toOpen.normalize());
            if (closingBpt < -0.08) {
                int open = missile.getPersistentData().getInt("aam_opening") + 1;
                missile.getPersistentData().putInt("aam_opening", open);
                if (open > 8) {
                    return AamSeekerResult.lost();
                }
            } else {
                missile.getPersistentData().putInt("aam_opening", 0);
            }
        }

        return ownTrackStable || illuminated || !arh ? AamSeekerResult.ok() : AamSeekerResult.okInertial(searchInflate);
    }

    /** 太阳方向（世界空间，白天朝上偏南简化）。 */
    @Nullable
    public static Vec3 sunDirection(ServerLevel level) {
        if (level == null) return null;
        float day = level.getTimeOfDay(1f); // 0 dawn … 0.25 noon … 0.5 dusk … 0.75 midnight
        if (day >= 0.5f) return null; // 夜间不追太阳
        // 自东向西：dawn→noon→dusk
        double yaw = Math.PI * (0.5 - day * 2.0); // dawn:+90°…noon:0…dusk:-90° 近似
        double elev = Math.sin(day * Math.PI * 2.0) * 0.85; // 正午最高
        double cp = Math.cos(elev);
        return new Vec3(-Math.sin(yaw) * cp, Math.sin(elev), Math.cos(yaw) * cp).normalize();
    }

    /**
     * 这枚弹的目标仍有制导源：雷达照射，或（AR-1b）本机光电头瞄锁的光电跟踪 + 数据链
     * （{@link com.yourname.radaraddon.guidance.EoGuidanceSupport}，不发射频）。
     */
    public static boolean isStillIlluminated(ServerLevel level, long shipId, @Nullable Entity missile) {
        if (RadarGuidanceLink.bound(missile)) {
            RadarObservation observation = RadarGuidanceLink.platform(level, missile, shipId);
            return observation != null && observation.stable();
        }
        if (isStillIlluminated(level, shipId)) return true;
        if (shipId == 0 || level == null || missile == null) return false;
        return com.yourname.radaraddon.guidance.EoGuidanceSupport.supports(level.dimension().location().toString(),
                shipId, com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(missile), level.getGameTime());
    }

    public static boolean isStillIlluminated(ServerLevel level, long shipId) {
        if (shipId == 0 || level == null) return false;
        IlluminatePulse p = SensorIlluminateIndex.highest(level, shipId);
        if (p != null && (p.kind == IlluminateKind.SARH || p.kind == IlluminateKind.TRACK
                || p.kind == IlluminateKind.PITBULL)) {
            return true;
        }
        var ill = RadarRegistry.getIlluminators(level, shipId);
        return ill != null && !ill.isEmpty();
    }

    @Nullable
    private static Vec3 illuminatorOrigin(ServerLevel level, long shipId) {
        if (shipId == 0 || level == null) return null;
        for (BlockPos bpos : RadarRegistry.getIlluminators(level, shipId)) {
            if (bpos == null) continue;
            return com.yourname.radaraddon.vs2.VsShipCache.getRadarWorldPos(level, bpos);
        }
        return null;
    }

    private static double angleDeg(Vec3 a, Vec3 b) {
        if (a.lengthSqr() < 1e-12 || b.lengthSqr() < 1e-12) return 180;
        double c = Math.max(-1, Math.min(1, a.normalize().dot(b.normalize())));
        return Math.toDegrees(Math.acos(c));
    }

    private static boolean inCone(Vec3 forward, Vec3 to, double halfConeDeg) {
        return angleDeg(forward, to) <= halfConeDeg;
    }

    @Nullable
    private static CountermeasureDecoy pickDecoy(List<CountermeasureDecoy> decoys, Vec3 missilePos,
                                                      @Nullable Vec3 targetPos) {
        if (decoys == null || decoys.isEmpty() || missilePos == null) return null;
        CountermeasureDecoy best = null;
        double bestScore = Double.MAX_VALUE;
        for (CountermeasureDecoy d : decoys) {
            if (d == null || d.pos() == null) continue;
            double distSq = d.pos().distanceToSqr(missilePos);
            double los = 0;
            if (targetPos != null) {
                los = d.pos().distanceToSqr(targetPos) * 0.15;
            }
            double score = distSq + los;
            if (score < bestScore) {
                bestScore = score;
                best = d;
            }
        }
        return best;
    }

    /** 诱饵几乎挡在导弹→目标视线里（飞机刚抛的典型几何）。 */
    private static boolean nearTargetLos(Vec3 missilePos, Vec3 targetPos, Vec3 decoyPos) {
        if (missilePos == null || targetPos == null || decoyPos == null) return false;
        Vec3 toT = targetPos.subtract(missilePos);
        Vec3 toD = decoyPos.subtract(missilePos);
        if (toT.lengthSqr() < 1e-6 || toD.lengthSqr() < 1e-6) return true;
        return angleDeg(toT, toD) <= 22.0;
    }

    public static boolean inSeekerCone(Vec3 missilePos, Vec3 missileVel, Vec3 targetPos, double halfConeDeg) {
        if (missileVel.lengthSqr() < 1e-8) return false;
        return inCone(missileVel, targetPos.subtract(missilePos), halfConeDeg);
    }

    /** 惯性段：在真目标附近加噪声，模拟更大搜索体积 */
    public static Vec3 inflateAim(Vec3 aim, Entity missile, double inflate, ServerLevel level) {
        if (aim == null || inflate <= 0 || missile == null) return aim;
        long seed = missile.getUUID().getMostSignificantBits() ^ (level.getGameTime() / 10);
        java.util.Random r = new java.util.Random(seed);
        return aim.add(
                (r.nextDouble() - 0.5) * 2 * inflate,
                (r.nextDouble() - 0.5) * inflate * 0.4,
                (r.nextDouble() - 0.5) * 2 * inflate);
    }
}
