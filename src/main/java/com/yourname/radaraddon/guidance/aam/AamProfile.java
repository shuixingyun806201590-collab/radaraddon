package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.guidance.ir.IrSeekerSpec;

/**
 * 空空弹性能档案 — 对齐 DCS/WT 简化模型：
 * 视场锥、陷波窗、ECM、照射需求、pitbull 距离。红外弹的导引头参数在 guidance/ir/IrSeekerSpec（IR-R2 删去了红外热焰诱偏概率字段）。
 */
public record AamProfile(
        AamKind kind,
        /** 飞行中导引头半锥角（度）；挂架截获见 {@link #railHalfConeDeg()} */
        double seekerHalfConeDeg,
        /** 最大导引头作用距离（格） */
        double seekerRange,
        /** 陷波丢锁概率，用于同一次雷达查询的相对陷波损失 */
        double notchLoseChance,
        /** 电子干扰丢锁概率，用于同一次雷达查询的相对噪声惩罚 */
        double ecmLoseChance,
        /** 半主动：全程需要发射平台照射 */
        boolean requiresIllumination,
        /** 主动弹：进入该距离开导引头（pitbull） */
        double pitbullRange,
        /** 近炸/空爆：脱靶超过该距离自毁（IR 尤其） */
        double selfDestructMiss,
        /** 爆炸力相对面包默认的倍率（SARH 更大） */
        float warheadScale,
        /** 导引头万向节机械限位（度） */
        double gimbalLimitDeg,
        /** 导引头每 tick 最大跟踪角速度（度） */
        double gimbalSlewDeg,
        /** 出锥后进入惯导前的短记忆 */
        int memoryHoldTicks,
        /** 出锥后判定丢锁/空爆的上限 */
        int memoryLostTicks,
        String displayName
) {
    public boolean isIr() { return kind.isIr(); }
    public boolean isRadar() { return kind.isRadar(); }

    /** A wider search cone or a terminal steering cue must not switch on a medium seeker early. */
    public boolean mediumActive() {
        return kind == AamKind.ARH_FOX3_MED || kind == AamKind.ARH_FOX3_MED_2;
    }

    public boolean mediumSeekerReady(double distance, boolean staggerReady, boolean alreadyActive) {
        return mediumActive() && (alreadyActive || staggerReady && distance <= pitbullRange);
    }

    /**
     * 频道锁生物由频道本身提供连续照射；仍保留同弹种 FOV、诱饵、ECM 与过靶规则。
     */
    public AamProfile forLivingTarget() {
        if (!requiresIllumination) return this;
        return new AamProfile(kind, seekerHalfConeDeg, seekerRange,
                notchLoseChance, ecmLoseChance,
                false, seekerRange, selfDestructMiss, warheadScale,
                gimbalLimitDeg, gimbalSlewDeg, memoryHoldTicks, memoryLostTicks, displayName);
    }

    /**
     * 未发射：挂架/HUD 截获半锥，比飞行中宽。出膛后仍用 {@link #seekerHalfConeDeg}。
     */
    public double railHalfConeDeg() {
        return switch (kind) {
            case IR_FOX2 -> seekerHalfConeDeg;
            case AA_IR_RADAR -> 45.0;
            case SARH_FOX1, ARH_FOX3_MED -> 62.0;
            case ARH_FOX3_MED_2 -> 68.0;
            case ARH_FOX3_FAR -> 58.0;
            case VLS_SAM -> 36.0;
            default -> seekerHalfConeDeg;
        };
    }

    /** IR sight and launcher use the same search cone, even when the seeker slews. */
    public static AamProfile forRack(AamKind kind, int rackKind) {
        if (kind != AamKind.IR_FOX2) return of(kind);
        IrSeekerSpec spec = IrSeekerSpec.forRack(rackKind);
        if (!spec.isAircraftRack()) return of(kind);
        String name = switch (rackKind) {
            case 88 -> "近距离格斗导弹三型";
            case 16, 81, 82 -> "近距离格斗导弹二型";
            default -> "近距离空空格斗导弹";
        };
        return new AamProfile(kind, spec.searchHalfDeg, spec.range, 0, 0, false, 0, 12, 1.0f,
                spec.gimbalDeg, spec.trackRateDegPerTick, spec.memoryTicks, 25, name);
    }

    // Immutable, fixed-size table. Guidance and the terminal receiver query reuse the same row.
    private static final AamProfile[] PROFILES = buildProfiles();

    private static AamProfile[] buildProfiles() {
        AamKind[] kinds = AamKind.values();
        AamProfile[] rows = new AamProfile[kinds.length];
        for (AamKind k : kinds) rows[k.ordinal()] = build(k);
        return rows;
    }

    public static AamProfile of(AamKind kind) {
        return PROFILES[kind.ordinal()];
    }

    private static AamProfile build(AamKind kind) {
        return switch (kind) {
            case IR_FOX2 -> new AamProfile(
                    kind, 25.0, CombatRangeConfig.CLOSE_AAM_LOCK,
                    0.0, 0.0,
                    false, 0.0, 12.0, 1.0f,
                    45.0, 12.0, 10, 25,
                    "近距离空空格斗导弹");
            case AA_IR_RADAR -> new AamProfile(
                    kind, 25.0, CombatRangeConfig.AA_DUAL_LOCK,
                    0.10, 0.05,
                    false, 0.0, 12.0, 1.0f,
                    42.0, 9.0, 10, 28,
                    "防空 红外+雷达");
            case VLS_SAM -> new AamProfile(
                    kind, 22.0, CombatRangeConfig.VLS_SAM_LOCK,
                    0.08, 0.05,
                    false, 0.0, 14.0, 0.55f,
                    35.0, 6.0, 12, 32,
                    "垂发防空");
            case SARH_FOX1 -> new AamProfile(
                    kind, 18.0, CombatRangeConfig.MEDIUM_AAM_LOCK,
                    0.12, 0.07,
                    true, 0.0, 18.0, 1.45f,
                    32.0, 5.5, 10, 20,
                    "FOX-1 SARH 中距");
            case ARH_FOX3_MED -> new AamProfile(
                    kind, 18.0, CombatRangeConfig.MEDIUM_AAM_LOCK,
                    0.11, 0.06,
                    false, CombatRangeConfig.MEDIUM_RADAR_A_PITBULL, 18.0, 1.15f,
                    35.0, 6.0, 12, 24,
                    "早期主动中距");
            case ARH_FOX3_MED_2 -> new AamProfile(
                    kind, 22.0, CombatRangeConfig.MEDIUM_RADAR_D_LOCK,
                    0.07, 0.035,
                    false, CombatRangeConfig.MEDIUM_RADAR_D_PITBULL, 18.0, 1.25f,
                    42.0, 7.5, 16, 32,
                    "先进双链抗扰主动中距");
            case ARH_FOX3_FAR -> new AamProfile(
                    kind, 16.0, CombatRangeConfig.FAR_AAM_FLY,
                    0.10, 0.05,
                    false, CombatRangeConfig.FAR_AAM_ACTIVE_AFTER, 20.0, 1.25f,
                    30.0, 5.0, 14, 26,
                    "FOX-3 ARH 远距");
            default -> new AamProfile(
                    AamKind.NONE, 45.0, 500.0,
                    0, 0, false, 0, 30, 1f,
                    45.0, 10.0, 12, 24, "非空空");
        };
    }
}
