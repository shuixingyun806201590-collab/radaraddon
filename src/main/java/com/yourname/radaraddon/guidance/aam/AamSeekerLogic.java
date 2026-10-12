package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.guidance.SeekerBrain;
import com.yourname.radaraddon.guidance.GuidanceContractSpec;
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
 * 空空导引头：FOV、半主动照射、红外/太阳、递减诱饵叠、窄陷波、ECM、数据链质量。
 */
public final class AamSeekerLogic {

    public static final double SUN_SEDUCE_CHANCE = 0.25;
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
            boolean illum = sid != 0 && isStillIlluminated(level, sid);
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
        if (CountermeasureCloud.isCommitted(missile)) {
            CountermeasureCloud.clearCommit(missile);
            return AamSeekerResult.lost();
        }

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

        // 数据链：ARH 远距 — 本机仍锁则更新准；脱锁则惯性 + 末段搜索膨胀
        boolean illuminated = shipId != 0 && isStillIlluminated(level, shipId);
        boolean arh = profile.kind() == AamKind.ARH_FOX3_FAR
                || (profile.isRadar() && !profile.requiresIllumination());
        double searchInflate = 0;
        if (arh && !illuminated) {
            searchInflate = 18.0 + Math.min(40.0, dist * 0.04);
        }

        boolean jammed = shipId != 0 && JammingRegistry.isJamming(level, shipId, pos, profile.seekerRange());
        Vec3 plat = illuminatorOrigin(level, shipId);
        Vec3 midObserver = plat != null ? plat : pos;
        float platSnr = com.yourname.radaraddon.radar.SearchEchoQuality.ofAir(
                midObserver, targetPos, targetVel, midObserver.distanceTo(targetPos), jammed, level).snr();
        platSnr *= com.yourname.radaraddon.radar.RadarWaveQuality.lockEchoMul(level, shipId);
        if (platSnr < com.yourname.radaraddon.radar.SearchEchoQuality.GUIDE_MIN) {
            searchInflate += (com.yourname.radaraddon.radar.SearchEchoQuality.GUIDE_MIN - platSnr) * 48.0;
        }

        int age = missile.tickCount;
        boolean staggerOk = AamSalvoCoordinator.staggerReady(missile, age);

        // pitbull：半主动全程；主动需距离+齐射延迟
        boolean pitbull = profile.requiresIllumination()
                || profile.isIr()
                || (staggerOk && (dist <= profile.pitbullRange() + searchInflate * 0.5 || phase.forceTerminal()));

        if (!pitbull && arh) {
            // 中制导：数据链要平台探测率够；不够则惯导（弹上雷达还没开）
            boolean datalink = illuminated && platSnr >= com.yourname.radaraddon.radar.SearchEchoQuality.GUIDE_MIN * 0.55f;
            return datalink ? AamSeekerResult.ok() : AamSeekerResult.okInertial(searchInflate);
        }

        if (dist > profile.seekerRange() + searchInflate && pitbull && !profile.isIr()) {
            return AamSeekerResult.lost();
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
                    // 红外尾追：视场暂时出锥不脱锁，继续跟当前位置。
                    if (profile.isIr()) {
                        missile.getPersistentData().putInt("aam_out_cone", 0);
                    } else if (shipAa) {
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
            if (profile.isRadar() && !profile.isIr()) {
                com.yourname.radaraddon.guidance.MissileSeekerRuntime rt =
                        com.yourname.radaraddon.guidance.MissileSeekerRuntime.get(missile.getUUID());
                boolean coast = SeekerBrain.enabled() && !rt.inFov
                        && rt.memoryTicks >= profile.memoryHoldTicks();
                if (!coast) {
                    double cone = profile.seekerHalfConeDeg() + (searchInflate > 0 ? 4.0 : 0);
                    boolean seen = com.yourname.radaraddon.radar.SensorScanOps.pitbullSees(
                            level, pos, dir, cone, profile.seekerRange(), shipId, missile);
                    if (!seen) {
                        return AamSeekerResult.okInertial(Math.max(searchInflate, 16.0));
                    }
                }
            }
            if (profile.isIr()) {
                boolean manpads = missile.getPersistentData().getBoolean("radaraddon_manpads");
                if (!com.yourname.radaraddon.radar.SensorScanOps.irClear(level, pos, targetPos)) {
                    if (manpads) {
                        int blocked = missile.getPersistentData().getInt("radaraddon_ir_block") + 1;
                        missile.getPersistentData().putInt("radaraddon_ir_block", blocked);
                        if (blocked > 10) return AamSeekerResult.lost();
                        return AamSeekerResult.ok();
                    }
                    return AamSeekerResult.okInertial(Math.max(searchInflate, 18.0));
                }
                if (manpads) {
                    missile.getPersistentData().putInt("radaraddon_ir_block", 0);
                }
            }
        }

        if (profile.requiresIllumination() && !illuminated) {
            return AamSeekerResult.lost();
        }

        // 红外通道（含双模弹的红外半段）不读雷达散射截面。雷达半段仍走照射雷达的回波圈。
        if (profile.isIr() && pitbull) {
            double liveHalf = IrUncage.liveHalfCone(missile, profile);
            Vec3 sunDir = sunDirection(level);
            boolean sunRoll = level.getGameTime() % 20L == 0L;
            if (sunRoll && sunDir != null && inCone(dir, sunDir, 4.0)) {
                if (level.random.nextDouble() < 0.25) {
                    return AamSeekerResult.seduced(pos.add(sunDir.scale(80)));
                }
            }
            List<CountermeasureDecoy> flares = CountermeasureCloud.inSeeker(
                    level, pos, dir, targetPos, liveHalf,
                    profile.seekerRange(), CountermeasureCloud.TYPE_FLARE);
            if (profile.kind().isIrOnly()) {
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
                if (pick != null && IrHeatIndex.flareBeatsShip(shipHeat, dist, flareApp)) {
                    CountermeasureCloud.commit(missile, pick.id());
                    return AamSeekerResult.seduced(pick.pos());
                }
            } else {
                CountermeasureDecoy pick = pickDecoy(flares, pos, targetPos);
                if (pick != null) {
                    double pFlare = StackedSeduceChance.stacked(profile.flareSeduceChance(), flares.size());
                    if (nearTargetLos(pos, targetPos, pick.pos())) {
                        pFlare = Math.max(pFlare, 0.72);
                    }
                    if (level.random.nextDouble() < pFlare) {
                        CountermeasureCloud.commit(missile, pick.id());
                        return AamSeekerResult.seduced(pick.pos());
                    }
                }
            }
        }

        // —— 雷达：窄陷波 + 箔条诱偏（合一诱饵当箔条）+ ECM ——
        if (profile.isRadar() && pitbull) {
            Vec3 los = targetPos.subtract(pos);
            boolean pureNotch = false;
            if (los.lengthSqr() > 1e-6 && targetVel != null && targetVel.lengthSqr() > 0.04) {
                Vec3 losN = los.normalize();
                double closing = -targetVel.dot(losN);
                double beamAng = angleDeg(targetVel, losN);
                // 纯横飞：闭合极小 且 速度几乎垂直于视线（80–100°）
                pureNotch = Math.abs(closing) <= NOTCH_CLOSING_MAX
                        && Math.abs(beamAng - 90.0) <= NOTCH_BEAM_TOL_DEG;
            }
            int hold = missile.getPersistentData().getInt("aam_notch_hold");
            if (pureNotch) {
                hold++;
            } else {
                hold = 0;
            }
            missile.getPersistentData().putInt("aam_notch_hold", hold);
            boolean notchReady = hold >= NOTCH_HOLD_TICKS;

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
            if (chaffPick != null && pChaff > 0 && level.random.nextDouble() < pChaff) {
                CountermeasureCloud.commit(missile, chaffPick.id());
                return AamSeekerResult.seduced(chaffPick.pos());
            }
            double pNotch = notchReady ? profile.notchLoseChance() * 1.6 : 0;
            double pEcm = 0;
            if (shipId != 0 && profile.ecmLoseChance() > 0
                    && JammingRegistry.isJamming(level, shipId, pos, profile.seekerRange())) {
                pEcm = profile.ecmLoseChance();
            }
            double pLose = StackedSeduceChance.combine(pNotch, pEcm);
            if (!profile.isIr() && pLose > 0 && level.random.nextDouble() < pLose) {
                return AamSeekerResult.lost();
            }
        }

        // 雷达回波抽样只用于雷达弹。红外没有信噪比，不能按这个概率自己脱锁。
        if (!profile.isIr()) {
            Vec3 seekerFrom = (arh && pitbull) ? pos : (plat != null ? plat : pos);
            com.yourname.radaraddon.radar.SearchEchoQuality.Echo seekEcho =
                    com.yourname.radaraddon.radar.SearchEchoQuality.ofAir(
                            seekerFrom, targetPos, targetVel, seekerFrom.distanceTo(targetPos), jammed, level);
            double pDet = com.yourname.radaraddon.radar.SearchEchoQuality.breakChance(seekEcho.snr(), arh);
            if (seekEcho.maneuver()) {
                pDet = Math.max(pDet, arh ? 0.045 : 0.09);
            }
            if (pDet > 0 && level.random.nextDouble() < pDet) {
                if (arh) {
                    return AamSeekerResult.okInertial(Math.max(searchInflate, 28.0));
                }
                return AamSeekerResult.lost();
            }
        }

        if (profile.isIr() && dist < 8.0) {
            Vec3 toT = targetPos.subtract(pos);
            String cn = missile.getClass().getName().toLowerCase();
            boolean shipAa = cn.contains("antiairmissiletanshe");
            double missGate = shipAa ? 4.0 : profile.selfDestructMiss() * 0.35;
            if (toT.lengthSqr() > 1e-6 && vel.dot(toT.normalize()) < -0.1
                    && dist > missGate) {
                return AamSeekerResult.airburst();
            }
        }

        Vec3 toOpen = targetPos.subtract(pos);
        if (toOpen.lengthSqr() > 1e-6 && vel.lengthSqr() > 1e-8 && dist > 8.0) {
            double closingBpt = vel.dot(toOpen.normalize());
            if (closingBpt < -0.08 && !profile.isIr()) {
                int open = missile.getPersistentData().getInt("aam_opening") + 1;
                missile.getPersistentData().putInt("aam_opening", open);
                if (open > 8) {
                    return AamSeekerResult.lost();
                }
            } else {
                missile.getPersistentData().putInt("aam_opening", 0);
            }
        }

        if (profile.isIr()) {
            return AamSeekerResult.ok();
        }
        return illuminated || !arh ? AamSeekerResult.ok() : AamSeekerResult.okInertial(searchInflate);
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
