package com.yourname.radaraddon;

import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.guidance.aam.AamKind;
import net.minecraft.world.entity.Entity;

/**
 * 导弹运动学唯一参数表。速度单位为格/tick，加速度为格/tick²，结构过载为格/s²。
 */
public final class MissileFlightProfiles {

    private MissileFlightProfiles() {}

    public static MissileFlightProfile forEntity(Entity missile) {
        if (missile == null) return fallback();
        String className = missile.getClass().getName().toLowerCase();
        AamKind kind = AamKind.fromEntity(missile);
        boolean manpads = missile.getPersistentData().getBoolean("radaraddon_manpads");
        return resolve(className, kind, manpads);
    }

    public static MissileFlightProfile forClass(String className) {
        String n = className == null ? "" : className.toLowerCase();
        AamKind kind;
        if (AamKind.isVlsSamName(n)) kind = AamKind.VLS_SAM;
        else if (AamKind.isFarAamName(n)) kind = AamKind.ARH_FOX3_FAR;
        else if (AamKind.isMediumAamName(n)) kind = AamKind.SARH_FOX1;
        else if (AamKind.isAamClassName(n)) kind = AamKind.IR_FOX2;
        else kind = AamKind.NONE;
        return resolve(n, kind, false);
    }

    public static MissileFlightProfile ordinanceSam() {
        return p(5.5, 0.10, 6.85, 1.45, 88.0, false, false,
                48, 1200, 1.25, 0.9994, 0.99955, 0.045, 175, 220, 1.20);
    }

    public static MissileFlightProfile ordinanceHigh() {
        return p(2.2, 0.12, 32.0, 0.35, 89.0, true, true,
                48, 1800, 1.10, 0.9997, 0.99975, 0.018, 95, 125, 1.0);
    }

    private static MissileFlightProfile resolve(String className, AamKind kind, boolean manpads) {
        boolean bomb = className.contains("bomb") || className.contains("jdam")
                || className.contains("earthpenetrator") || className.contains("highresistance")
                || className.contains("mediumbomb") || className.contains("dynamite");
        boolean agm = className.contains("agm") || className.contains("top_attack");
        boolean cruise = className.contains("cruise");
        boolean arm = className.contains("armmissile");
        boolean close = className.contains("closemissile") || className.contains("antitank");
        boolean vls = AamKind.isVlsMunitionName(className);
        boolean rocket = className.contains("rocket")
                || (className.contains("tanshe") && kind == AamKind.NONE && !arm && !close
                && !agm && !cruise && !bomb);

        if (bomb) {
            return p(2.0, 0.0, 3.5, 0.4, 85.0, true, false,
                    0, 0, 1.0, 0.9990, 0.9920, 0.010, 90, 100, 0.35);
        }
        if (manpads) {
            return p(8.0, 0.075, 3.25, 1.35, 82.0, false, false,
                    30, 300, 1.35, 0.9992, 0.990, 0.070, 205, 235, 1.15);
        }
        if (kind == AamKind.VLS_SAM) {
            return p(8.0, CombatRangeConfig.VLS_SAM_THRUST, CombatRangeConfig.VLS_SAM_MAX_BPT,
                    1.65, 85.0, false, false,
                    70, 840, 1.20, 0.9994, 0.994, 0.045, 175, 220, 1.25);
        }
        if (kind == AamKind.ARH_FOX3_FAR) {
            return p(8.0, CombatRangeConfig.FAR_AAM_THRUST, CombatRangeConfig.FAR_AAM_MAX_BPT,
                    1.55, 88.0, false, false,
                    50, 900, 1.20, 0.9994, 0.994, 0.040, 150, 200, 1.20);
        }
        if (kind == AamKind.SARH_FOX1 || kind == AamKind.ARH_FOX3_MED) {
            return p(8.0, CombatRangeConfig.AAM_THRUST, CombatRangeConfig.AAM_MAX_BPT,
                    1.50, 86.0, false, false,
                    45, 650, 1.30, 0.9992, 0.993, 0.050, 170, 215, 1.15);
        }
        if (kind == AamKind.AA_IR_RADAR) {
            return p(8.0, CombatRangeConfig.AAM_THRUST, CombatRangeConfig.IR_AAM_MAX_BPT,
                    1.45, 85.0, false, false,
                    40, 600, 1.35, 0.9991, 0.991, 0.060, 190, 235, 1.10);
        }
        if (kind == AamKind.IR_FOX2) {
            return p(8.0, CombatRangeConfig.AAM_THRUST, CombatRangeConfig.IR_AAM_MAX_BPT,
                    1.40, 84.0, false, false,
                    35, 320, 1.40, 0.9990, 0.990, 0.070, 215, 255, 1.05);
        }
        if (arm) {
            return p(6.0, 0.055, 4.2, 1.25, 80.0, false, false,
                    55, 760, 1.25, 0.9994, 0.990, 0.030, 120, 150, 1.25);
        }
        if (agm || className.contains("tvguided")) {
            boolean topAttack = className.contains("agm2") || className.contains("agm_2")
                    || className.contains("top_attack");
            return p(6.0, 0.045, 3.8, 1.05, 75.0, false, topAttack,
                    45, 500, 1.25, 0.9992, 0.993, 0.018, 160, 200, 2.5);
        }
        if (className.contains("groundmissile") || className.contains("groundnuclear")) {
            return p(6.0, 0.050, 4.0, 1.15, 75.0, false, false,
                    70, 800, 1.20, 0.9994, 0.994, 0.016, 150, 190, 3.0);
        }
        if (cruise) {
            return p(6.0, 0.035, 3.2, 1.15,
                    45.0, false, false,
                    80, 1000, 1.25, 0.9995, 0.994, 0.012, 105, 130, 2.0);
        }
        if (vls) {
            return p(2.8, 0.070, 4.5, 1.0, 72.0, false, false,
                    70, 800, 1.20, 0.9994, 0.99950, 0.025, 105, 135, 0.90);
        }
        if (close) {
            return p(6.0, 0.060, 4.0, 1.20, 80.0, false, false,
                    40, 360, 1.30, 0.9991, 0.990, 0.045, 155, 185, 1.20);
        }
        if (rocket) {
            return p(2.8, 0.070, 4.5, 0.90, 70.0, false, false,
                    35, 300, 1.35, 0.9990, 0.99600, 0.035, 120, 145, 0.85);
        }
        return fallback();
    }

    private static MissileFlightProfile fallback() {
        return p(3.0, 0.050, 4.0, 1.0, 70.0, false, false,
                40, 700, 1.20, 0.9993, 0.99920, 0.030, 145, 175, 0.90);
    }

    private static MissileFlightProfile p(double turn, double thrust, double maxSpeed, double minSpeed,
                                          double maxDive, boolean gravity, boolean topAttack,
                                          int boostTicks, int burnTicks, double boostMul,
                                          double poweredDrag, double coastDrag, double turnLoss,
                                          double gMid, double gTerminal, double minControlSpeed) {
        return new MissileFlightProfile(turn, thrust, maxSpeed, minSpeed, maxDive, gravity, topAttack,
                boostTicks, burnTicks, boostMul, poweredDrag, coastDrag, turnLoss,
                gMid, gTerminal, minControlSpeed);
    }
}
