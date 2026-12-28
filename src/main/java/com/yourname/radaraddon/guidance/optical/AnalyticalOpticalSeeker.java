package com.yourname.radaraddon.guidance.optical;

import com.yourname.radaraddon.eo.EoDiagnostics;
import com.yourname.radaraddon.eo.OpticalChannel;
import com.yourname.radaraddon.eo.OpticalEnvironment;
import com.yourname.radaraddon.eo.OpticalObscurants;
import com.yourname.radaraddon.guidance.modular.SensorSample;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 服务端解析式光学/红外导引头（O(候选数)，零 N*N 像素缓冲，零 BFS，零逐像素射线）。
 * 复用 OpticalSeekerAdapter 的 10 Hz 错峰节拍与 EoDiagnostics.addSeeker 纳秒埋点。
 */
public final class AnalyticalOpticalSeeker {

    private AnalyticalOpticalSeeker() {}

    /** 实体 ID 错峰节拍判断（与 OpticalSeekerAdapter OBSERVATION_TICKS = 2 对齐）。 */
    public static boolean shouldSampleTick(long gameTime, int entityId, SeekerOpticalProfile profile) {
        int interval = Math.max(1, profile.refreshIntervalTicks);
        return Math.floorMod(gameTime + entityId, interval) == 0;
    }

    /**
     * 解析角分辨率合并与特征模板匹配（目标 + 最多 1 个主干扰候选的无分配快速路径）。
     * - 视角差 < deltaTheta：强制合并为能量加权质心（复现粗网格马赛克糊成一团效应）；
     * - 视角差 >= deltaTheta：进入门控窗与特征模板匹配，标记并剔除 FLARE_SUSPECT；
     * - 仅在候选对象级调用 OpticalSmokeField 穿透衰减，未加载区块按空气处理。
     */
    public static void resolveDual(
            ServerLevel level,
            Vec3 seekerPos,
            Vec3 boreDir,
            Vec3 targetPos,
            Vec3 targetVel,
            double targetEnergy,
            float targetW,
            float targetH,
            Vec3 decoyPos,
            Vec3 decoyVel,
            double decoyEnergy,
            SeekerOpticalProfile profile,
            TargetFeatureTemplate template,
            boolean roiLocked,
            SensorSample out) {
        long startNs = System.nanoTime();
        try {
            out.reset();
            if (targetVel == null) targetVel = Vec3.ZERO;
            if (decoyVel == null) decoyVel = Vec3.ZERO;
            if (level == null || seekerPos == null || boreDir == null || targetPos == null || profile == null) {
                return;
            }
            Vec3 bore = boreDir.lengthSqr() > 1.0e-8 ? boreDir.normalize() : new Vec3(0, 0, 1);
            Vec3 toTgt = targetPos.subtract(seekerPos);
            double distTgt = toTgt.length();
            if (distTgt < 1.0e-4) {
                return;
            }
            Vec3 dirTgt = toTgt.scale(1.0 / distTgt);
            double tgtAngDeg = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, bore.dot(dirTgt)))));
            if (tgtAngDeg > profile.halfConeDeg()) {
                out.flags |= SensorSample.FLAG_LOS_BLOCKED;
                return;
            }

            int flags = SensorSample.FLAG_NONE;
            double smokeTrans = 1.0;
            if (profile.useSmokeAttenuation) {
                smokeTrans = OpticalObscurants.transmission(level, seekerPos, targetPos, profile.channel);
                if (smokeTrans < 0.45) {
                    flags |= SensorSample.FLAG_SMOKE_LOW_T;
                }
            }

            double envContrast = 1.0;
            if (profile.useDaylightContrast && profile.channel == OpticalChannel.TV) {
                double daylight = OpticalEnvironment.daylight(level.getDayTime());
                envContrast = 0.18 + 0.82 * OpticalEnvironment.clamp(daylight);
            }

            double effTargetEnergy = (targetEnergy / (Math.max(8.0, distTgt) * Math.max(8.0, distTgt)))
                    * smokeTrans * envContrast;
            if (effTargetEnergy <= 1.0e-6) {
                out.flags = flags | SensorSample.FLAG_LOS_BLOCKED;
                return;
            }

            // 若无活跃热诱，直接输出目标并刷新参考模板
            if (decoyPos == null || decoyEnergy <= 0.0) {
                if (profile.useTemplateMatch && template != null) {
                    template.capture(targetW, targetH, 0.35f, (float) envContrast,
                            targetVel.x, targetVel.y, targetVel.z, effTargetEnergy, level.getGameTime());
                }
                float conf = (float) Math.min(0.98, Math.max(0.10, smokeTrans * envContrast));
                out.set(targetPos.x, targetPos.y, targetPos.z, conf, (float) tgtAngDeg, flags);
                return;
            }

            Vec3 toDec = decoyPos.subtract(seekerPos);
            double distDec = Math.max(8.0, toDec.length());
            Vec3 dirDec = toDec.normalize();
            double sepDeg = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dirTgt.dot(dirDec)))));
            double deltaTheta = profile.angularResolutionDeg(roiLocked);

            double decSmoke = profile.useSmokeAttenuation
                    ? OpticalObscurants.transmission(level, seekerPos, decoyPos, profile.channel) : 1.0;
            double effDecoyEnergy = (decoyEnergy / (distDec * distDec)) * decSmoke * envContrast;

            // 1) 解析角分辨率合并：sepDeg < deltaTheta -> 强制合并为单一能量加权质心
            if (sepDeg + 1e-9 < deltaTheta) {
                double total = effTargetEnergy + effDecoyEnergy;
                double wt = effTargetEnergy / total;
                double wd = effDecoyEnergy / total;
                double mx = targetPos.x * wt + decoyPos.x * wd;
                double my = targetPos.y * wt + decoyPos.y * wd;
                double mz = targetPos.z * wt + decoyPos.z * wd;
                float conf = (float) Math.min(0.92, Math.max(0.20, smokeTrans * envContrast * 0.85));
                out.set(mx, my, mz, conf, (float) tgtAngDeg, flags);
                return;
            }

            // 2) 成功分离：先做模板匹配标记 FLARE_SUSPECT，再结合门控窗决策
            boolean flareSuspect = false;
            if (profile.useTemplateMatch && template != null) {
                flareSuspect = template.isFlareSuspect(0.8f, 0.8f, 0.90f,
                        decoyVel.x, decoyVel.y, decoyVel.z, effDecoyEnergy);
                if (flareSuspect) {
                    flags |= SensorSample.FLAG_FLARE_SUSPECT;
                }
            }

            // Gen 1 (无模板匹配且大宽门控)：热诱能量更强时被抢锁
            boolean decoyInsideGate = sepDeg <= profile.gateHalfAngleDeg;
            if (!profile.useTemplateMatch && decoyInsideGate && effDecoyEnergy > effTargetEnergy * 1.15) {
                float conf = (float) Math.min(0.90, smokeTrans * envContrast);
                out.set(decoyPos.x, decoyPos.y, decoyPos.z, conf, (float) sepDeg, flags);
                return;
            }

            // Gen 2 门控切离 / Gen 3 & 4 模板剔除热诱 -> 稳锁原目标
            if (profile.useTemplateMatch && template != null && !flareSuspect) {
                template.capture(targetW, targetH, 0.35f, (float) envContrast,
                        targetVel.x, targetVel.y, targetVel.z, effTargetEnergy, level.getGameTime());
            }
            float confPenalty = flareSuspect ? 0.72f : 1.0f;
            float conf = (float) Math.min(0.98, Math.max(0.12, smokeTrans * envContrast * confPenalty));
            out.set(targetPos.x, targetPos.y, targetPos.z, conf, (float) tgtAngDeg, flags);
        } finally {
            if (level != null) {
                EoDiagnostics.addSeeker(level, System.nanoTime() - startNs);
            }
        }
    }

    /** 预留 kind 33 (EoTvSessions) 玩家手操转自动锁定移交接口：冻结当前目标参考模板。 */
    public static void handoffFromManualTv(
            TargetFeatureTemplate template,
            float targetW,
            float targetH,
            Vec3 targetVel,
            double contrast,
            long gameTime) {
        if (template == null || targetVel == null) {
            return;
        }
        template.capture(targetW, targetH, 0.35f, (float) OpticalEnvironment.clamp(contrast),
                targetVel.x, targetVel.y, targetVel.z, 1.0, gameTime);
    }
}
