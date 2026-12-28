package com.yourname.radaraddon.guidance.modular;

import com.yourname.radaraddon.guidance.GuidanceLostPolicy;
import com.yourname.radaraddon.guidance.GuidanceMidcourse;
import com.yourname.radaraddon.guidance.GuidanceTerminal;
import com.yourname.radaraddon.guidance.optical.SeekerOpticalProfile;

/**
 * 数据驱动三段制导配方（MIDCOURSE -> HANDOVER 懒唤醒 -> TERMINAL 仲裁）。
 * 与现有 GuidanceContract / GuidanceMidcourse / GuidanceTerminal / GuidanceLostPolicy 对齐，
 * 预留未来导弹拼装与玩家自定义制导配方入口。
 */
public final class GuidanceRecipe {

    public final String id;
    public final GuidanceMidcourse midcourse;
    public final double handoverDistMeters;
    public final int handoverMinFlightTicks;
    public final float handoverMinConfidence;
    public final GuidanceTerminal primaryTerminal;
    public final GuidanceTerminal secondaryTerminal;
    public final SeekerOpticalProfile opticalProfile;
    public final TerminalArbitrationMode arbitrationMode;
    public final GuidanceLostPolicy lostPolicy;

    /**
     * 预置验证配方：战区防空复合弹（类似 IRIS-T SLM）。
     * RADAR_DATALINK 中制导 -> dist <= 600 m 懒唤醒交接 -> RADAR + IIR_64x64 CROSS_CHECK。
     */
    public static final GuidanceRecipe COMPOSITE_THEATER_SAM = new GuidanceRecipe(
            "composite_theater_sam",
            GuidanceMidcourse.INERTIAL_DATALINK,
            600.0,
            10,
            0.35f,
            GuidanceTerminal.APN,
            GuidanceTerminal.PROPORTIONAL,
            SeekerOpticalProfile.IIR_64,
            TerminalArbitrationMode.CROSS_CHECK,
            GuidanceLostPolicy.MEMORY_THEN_LOST
    );

    public GuidanceRecipe(
            String id,
            GuidanceMidcourse midcourse,
            double handoverDistMeters,
            int handoverMinFlightTicks,
            float handoverMinConfidence,
            GuidanceTerminal primaryTerminal,
            GuidanceTerminal secondaryTerminal,
            SeekerOpticalProfile opticalProfile,
            TerminalArbitrationMode arbitrationMode,
            GuidanceLostPolicy lostPolicy) {
        this.id = id;
        this.midcourse = midcourse;
        this.handoverDistMeters = handoverDistMeters;
        this.handoverMinFlightTicks = handoverMinFlightTicks;
        this.handoverMinConfidence = handoverMinConfidence;
        this.primaryTerminal = primaryTerminal;
        this.secondaryTerminal = secondaryTerminal;
        this.opticalProfile = opticalProfile;
        this.arbitrationMode = arbitrationMode;
        this.lostPolicy = lostPolicy;
    }

    /** 中制导交接门控：在距离与飞行时间达标前懒唤醒末端传感器，避免全程空跑。 */
    public boolean shouldWakeTerminal(double distMeters, int flightTicks, float midcourseConfidence) {
        if (flightTicks < handoverMinFlightTicks) {
            return false;
        }
        return distMeters <= handoverDistMeters || midcourseConfidence < handoverMinConfidence;
    }

    /**
     * 零堆分配末端仲裁：将主/辅两路 SensorSample 融合写入 out。
     * CROSS_CHECK 模式下，单路出现 NOTCHED 或 FLARE_SUSPECT 时动态降权并由另一路接管。
     */
    public void arbitrate(SensorSample primary, SensorSample secondary, SensorSample out) {
        out.reset();
        boolean pOk = primary != null && primary.valid;
        boolean sOk = secondary != null && secondary.valid;

        if (arbitrationMode == TerminalArbitrationMode.SINGLE || secondary == null) {
            if (pOk) {
                out.set(primary.aimX, primary.aimY, primary.aimZ, primary.confidence, primary.angErr, primary.flags);
            }
            return;
        }

        if (arbitrationMode == TerminalArbitrationMode.FALLBACK) {
            SensorSample chosen = pOk ? primary : (sOk ? secondary : null);
            if (chosen != null) {
                out.set(chosen.aimX, chosen.aimY, chosen.aimZ, chosen.confidence, chosen.angErr, chosen.flags);
            }
            return;
        }

        // CROSS_CHECK 双模交叉校验
        if (!pOk && !sOk) {
            return;
        }
        if (pOk && !sOk) {
            out.set(primary.aimX, primary.aimY, primary.aimZ, primary.confidence * 0.9f, primary.angErr, primary.flags);
            return;
        }
        if (!pOk) {
            out.set(secondary.aimX, secondary.aimY, secondary.aimZ, secondary.confidence * 0.9f, secondary.angErr, secondary.flags);
            return;
        }

        float pWeight = primary.confidence;
        if (primary.hasFlag(SensorSample.FLAG_NOTCHED) || primary.hasFlag(SensorSample.FLAG_ECM_NOISE)) {
            pWeight *= 0.18f;
        }
        float sWeight = secondary.confidence;
        if (secondary.hasFlag(SensorSample.FLAG_FLARE_SUSPECT)) {
            sWeight *= 0.40f;
        }
        if (secondary.hasFlag(SensorSample.FLAG_SMOKE_LOW_T)) {
            sWeight *= 0.45f;
        }

        float sum = pWeight + sWeight;
        if (sum <= 1.0e-5f) {
            return;
        }
        float wp = pWeight / sum;
        float ws = sWeight / sum;
        double ax = primary.aimX * wp + secondary.aimX * ws;
        double ay = primary.aimY * wp + secondary.aimY * ws;
        double az = primary.aimZ * wp + secondary.aimZ * ws;
        float fusedConf = Math.min(0.98f, wp * primary.confidence + ws * secondary.confidence
                + 0.06f * Math.min(primary.confidence, secondary.confidence));
        float fusedErr = primary.angErr * wp + secondary.angErr * ws;
        int mergedFlags = primary.flags | secondary.flags;
        out.set(ax, ay, az, fusedConf, fusedErr, mergedFlags);
    }
}
