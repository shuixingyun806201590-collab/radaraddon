package com.yourname.radaraddon.guidance.optical;

import com.yourname.radaraddon.eo.OpticalChannel;

/**
 * 解析式多代际光学/红外导引头档位配置。
 * 服务端逻辑不分配 N*N 像素缓冲，仅使用解析角分辨率 deltaTheta = fovDeg / effectiveN 判定合并与分离。
 */
public final class SeekerOpticalProfile {

    /** Gen 1 (等效 N=4)：粗角分辨率合并 + 能量质心 -> MANPADS / kind 13 / kind 21 基础 IR */
    public static final SeekerOpticalProfile GEN1_IR_4 = new SeekerOpticalProfile(
            "gen1_ir_4", 4, 4, 24.0, 4, 12.0, false, false, false, OpticalChannel.THERMAL);

    /** Gen 2 (等效 N=16)：IrUncage (25->6 deg) + 局部跟踪门控窗 -> kind 16 / kind 21 AA_IR_RADAR */
    public static final SeekerOpticalProfile GEN2_IR_16 = new SeekerOpticalProfile(
            "gen2_ir_16", 16, 16, 12.0, 2, 3.2, false, true, false, OpticalChannel.THERMAL);

    /** Gen 3 (等效 N=32 IIR)：特征模板匹配 + OpticalSmokeField 对象级衰减 -> kind 7/8/18/19 AGM INFRARED */
    public static final SeekerOpticalProfile GEN3_IIR_32 = new SeekerOpticalProfile(
            "gen3_iir_32", 32, 64, 10.0, 2, 2.4, true, true, false, OpticalChannel.THERMAL);

    /** Gen 4 (等效 N=64 宽搜 / ROI 等效 128+ 电视成像)：昼夜对比度 + 模板匹配 -> kind 7/8/18/19 TV & 预留 kind 33 */
    public static final SeekerOpticalProfile GEN4_TV_64 = new SeekerOpticalProfile(
            "gen4_tv_64", 64, 128, 10.0, 2, 2.0, true, true, true, OpticalChannel.TV);

    /** 战区防空复合弹高分热成像通道 (IIR_64x64) */
    public static final SeekerOpticalProfile IIR_64 = new SeekerOpticalProfile(
            "iir_64", 64, 128, 10.0, 2, 2.2, true, true, false, OpticalChannel.THERMAL);

    public final String id;
    public final int effectiveN;
    public final int roiEffectiveN;
    public final double fovDeg;
    public final int refreshIntervalTicks;
    public final double gateHalfAngleDeg;
    public final boolean useTemplateMatch;
    public final boolean useSmokeAttenuation;
    public final boolean useDaylightContrast;
    public final OpticalChannel channel;

    public SeekerOpticalProfile(
            String id,
            int effectiveN,
            int roiEffectiveN,
            double fovDeg,
            int refreshIntervalTicks,
            double gateHalfAngleDeg,
            boolean useTemplateMatch,
            boolean useSmokeAttenuation,
            boolean useDaylightContrast,
            OpticalChannel channel) {
        this.id = id;
        this.effectiveN = Math.max(2, effectiveN);
        this.roiEffectiveN = Math.max(this.effectiveN, roiEffectiveN);
        this.fovDeg = fovDeg;
        this.refreshIntervalTicks = Math.max(1, refreshIntervalTicks);
        this.gateHalfAngleDeg = gateHalfAngleDeg;
        this.useTemplateMatch = useTemplateMatch;
        this.useSmokeAttenuation = useSmokeAttenuation;
        this.useDaylightContrast = useDaylightContrast;
        this.channel = channel;
    }

    /** 解析角分辨率 deltaTheta = FOV / N（单位：度）。 */
    public double angularResolutionDeg(boolean roiLocked) {
        int n = roiLocked ? roiEffectiveN : effectiveN;
        return fovDeg / (double) n;
    }

    /** 半锥视场角（度），用于参数化 OpticalSeekerAdapter.withinCone()。 */
    public double halfConeDeg() {
        return fovDeg * 0.5;
    }

    /** 按现有弹种 kind 与导引模式映射到对应代际档位。 */
    public static SeekerOpticalProfile forMissileKind(int kind, boolean tvMode, boolean dualModeAa) {
        if (tvMode || kind == 33) {
            return GEN4_TV_64;
        }
        if (kind == 7 || kind == 8 || kind == 18 || kind == 19) {
            return GEN3_IIR_32;
        }
        if (kind == 16 || (kind == 21 && dualModeAa)) {
            return GEN2_IR_16;
        }
        // MANPADS / kind 13 一型 / kind 21 基础 IR
        return GEN1_IR_4;
    }
}
