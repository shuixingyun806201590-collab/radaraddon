package com.yourname.radaraddon;

import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.flight.FlightAeroCoeff;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.ir.IrSeekerSpec;
import net.minecraft.world.entity.Entity;

/**
 * 导弹运动学家族参数表（具体型号见 FleetRound）。游戏音速 100 m/s；此处为世界倍率前的基础值。速度单位为格/tick，加速度为格/tick²，结构过载为格/s²。
 */
public final class MissileFlightProfiles {

    private MissileFlightProfiles() {}

    public static final MissileFlightProfile LMUR_305 = p(11.0, .085, 2.8, 1.05, 80.0, false, false,
            45, 360, 2.20, .9992, .9945, .014,
            220.0, 300.0, .50, FlightAeroCoeff.balance(.085, 2.8), .0032);

    public static MissileFlightProfile forEntity(Entity missile) {
        if (missile == null) return fallback();
        var fleet = com.yourname.radaraddon.fleet.FleetRound.of(missile);
        if (fleet != null) return fleet.profile();
        String className = missile.getClass().getName().toLowerCase(java.util.Locale.ROOT);
        AamKind kind = AamKind.fromEntity(missile);
        boolean manpads = missile.getPersistentData().getBoolean("radaraddon_manpads");
        return resolve(className, kind, manpads);
    }

    public static MissileFlightProfile forClass(String className) {
        String n = className == null ? "" : className.toLowerCase(java.util.Locale.ROOT);
        AamKind kind = AamKind.mediumRadarName(n);
        if (kind != AamKind.NONE) return resolve(n, kind, false);
        if (n.contains("portableantiair")) kind = AamKind.IR_FOX2;
        else if (AamKind.isVlsSamName(n)) kind = AamKind.VLS_SAM;
        else if (AamKind.isFarAamName(n)) kind = AamKind.ARH_FOX3_FAR;
        else if (AamKind.isMediumAamName(n)) kind = AamKind.SARH_FOX1;
        else if (AamKind.isAamClassName(n)) kind = AamKind.IR_FOX2;
        else kind = AamKind.NONE;
        return resolve(n, kind, false);
    }

    public static MissileFlightProfile bomb(boolean laser) {
        return p(laser ? 3.0 : 2.0, 0.0, 3.5, 0.4, 85.0, true, false,
                0, 0, 1.0, 0.9990, 0.9920, 0.010, laser ? 110 : 90, laser ? 125 : 100, 0.35,
                FlightAeroCoeff.balance(0.02, 3.5), 0.002);
    }

    public static MissileFlightProfile ordinanceSam() {
        return p(5.5, 0.10, 7.0, 1.45, 88.0, false, false,
                48, 1200, 1.25, 0.9994, 0.99955, 0.045, 175, 220, 1.20,
                FlightAeroCoeff.balance(0.10, 7.0), FlightAeroCoeff.SAM_INDUCED);
    }

    public static MissileFlightProfile ordinanceHigh() {
        return p(2.2, 0.42, 18.0, 0.35, 89.0, true, true,
                48, 1800, 1.10, 0.9997, 0.99975, 0.018, 95, 125, 1.0,
                FlightAeroCoeff.balance(0.42, 18.0), 0.001);
    }

    private static MissileFlightProfile resolve(String className, AamKind kind, boolean manpads) {
        if (className.endsWith("lmur305tvguidedtansheentity") || className.endsWith("lmur_305")) return LMUR_305;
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

        if (bomb) return bomb(false);
        // Tagged dual rounds share the ship projectile. Resolve the tag before the airframe.
        if (kind == AamKind.AA_IR_RADAR || manpads || kind == AamKind.IR_FOX2) {
            IrSeekerSpec ir = IrSeekerSpec.forMissile(kind, className, manpads, true);
            if (ir == IrSeekerSpec.DUAL) {
                return p(7.5, .11, 6.8, 1.45, 85, false, false,
                        40, 380, 1.35, .9991, .991, .110,
                        FlightAeroCoeff.DUAL_G_MID, FlightAeroCoeff.DUAL_G_TERM, 1.10,
                        FlightAeroCoeff.balance(.11, 6.8), FlightAeroCoeff.DUAL_INDUCED);
            }
            if (ir == IrSeekerSpec.MANPADS) {
                return p(5.5, .09, 4.0, 1.35, 82, false, false,
                        30, 160, 1.35, .9992, .990, .110,
                        FlightAeroCoeff.MANPADS_G_MID, FlightAeroCoeff.MANPADS_G_TERM, 1.15,
                        FlightAeroCoeff.balance(.09, 4.0), FlightAeroCoeff.MANPADS_INDUCED);
            }
            if (ir == IrSeekerSpec.SHIP_AA) {
                return p(6.5, .10, 5.8, 1.40, 84, false, false,
                        32, 220, 1.35, .9991, .990, .120,
                        FlightAeroCoeff.SHIP_AA_G_MID, FlightAeroCoeff.SHIP_AA_G_TERM, 1.10,
                        FlightAeroCoeff.balance(.10, 5.8), FlightAeroCoeff.SHIP_AA_INDUCED);
            }
            if (ir == IrSeekerSpec.AIRCRAFT_FLIGHT_1) {
                return p(6.0, .09, CombatRangeConfig.CLOSE_AAM_1_MAX_BPT, 1.40, 84, false, false,
                        30, 180, 1.35, .9990, .990, .150,
                        FlightAeroCoeff.IR_1_G_MID, FlightAeroCoeff.IR_1_G_TERM, 1.10,
                        FlightAeroCoeff.balance(.09, CombatRangeConfig.CLOSE_AAM_1_MAX_BPT), FlightAeroCoeff.IR_1_INDUCED);
            }
            if (ir == IrSeekerSpec.AIRCRAFT_FLIGHT_2) {
                return p(8.5, .11, CombatRangeConfig.IR_AAM_MAX_BPT, 1.45, 85, false, false,
                        35, 210, 1.40, .9990, .990, .130,
                        FlightAeroCoeff.IR_2_G_MID, FlightAeroCoeff.IR_2_G_TERM, 1.05,
                        FlightAeroCoeff.balance(.11, CombatRangeConfig.IR_AAM_MAX_BPT), FlightAeroCoeff.IR_2_INDUCED);
            }
            if (ir == IrSeekerSpec.AIRCRAFT_FLIGHT_3) {
                return p(11.5, .14, CombatRangeConfig.CLOSE_AAM_3_MAX_BPT, 1.45, 85, false, false,
                        28, 150, 1.40, .9990, .990, .160,
                        FlightAeroCoeff.IR_3_G_MID, FlightAeroCoeff.IR_3_G_TERM, 1.05,
                        FlightAeroCoeff.balance(.14, CombatRangeConfig.CLOSE_AAM_3_MAX_BPT), FlightAeroCoeff.IR_3_INDUCED);
            }
        }
        if (kind == AamKind.VLS_SAM) {
            return p(8.0, CombatRangeConfig.VLS_SAM_THRUST, CombatRangeConfig.VLS_SAM_MAX_BPT,
                    1.65, 85.0, false, false,
                    70, 840, 1.20, 0.9994, 0.994, 0.045,
                    FlightAeroCoeff.SAM_G_MID, FlightAeroCoeff.SAM_G_TERM, 1.25,
                    FlightAeroCoeff.balance(CombatRangeConfig.VLS_SAM_THRUST, CombatRangeConfig.VLS_SAM_MAX_BPT),
                    FlightAeroCoeff.SAM_INDUCED);
        }
        if (kind == AamKind.ARH_FOX3_FAR) {
            return p(6.5, CombatRangeConfig.FAR_AAM_THRUST, CombatRangeConfig.FAR_AAM_MAX_BPT,
                    1.55, 88.0, false, false,
                    50, 900, 1.20, 0.9994, 0.994, 0.100,
                    FlightAeroCoeff.AAM_FAR_G_MID, FlightAeroCoeff.AAM_FAR_G_TERM, 1.20,
                    FlightAeroCoeff.balance(CombatRangeConfig.FAR_AAM_THRUST, CombatRangeConfig.FAR_AAM_MAX_BPT),
                    FlightAeroCoeff.AAM_FAR_INDUCED);
        }
        if (kind == AamKind.ARH_FOX3_MED) {
            return p(7.5, CombatRangeConfig.MEDIUM_RADAR_A_THRUST, CombatRangeConfig.MEDIUM_RADAR_A_MAX_BPT,
                    1.50, 86.0, false, false,
                    45, 460, 1.30, 0.9992, 0.993, 0.115,
                    FlightAeroCoeff.AAM_RADAR_A_G_MID, FlightAeroCoeff.AAM_RADAR_A_G_TERM, 1.15,
                    FlightAeroCoeff.balance(CombatRangeConfig.MEDIUM_RADAR_A_THRUST, CombatRangeConfig.MEDIUM_RADAR_A_MAX_BPT),
                    FlightAeroCoeff.AAM_RADAR_A_INDUCED);
        }
        if (kind == AamKind.ARH_FOX3_MED_2) {
            return p(9.0, CombatRangeConfig.MEDIUM_RADAR_D_THRUST, CombatRangeConfig.MEDIUM_RADAR_D_MAX_BPT,
                    1.50, 86.0, false, false,
                    55, 620, 1.30, 0.9992, 0.993, 0.100,
                    FlightAeroCoeff.AAM_RADAR_D_G_MID, FlightAeroCoeff.AAM_RADAR_D_G_TERM, 1.15,
                    FlightAeroCoeff.balance(CombatRangeConfig.MEDIUM_RADAR_D_THRUST, CombatRangeConfig.MEDIUM_RADAR_D_MAX_BPT),
                    FlightAeroCoeff.AAM_RADAR_D_INDUCED);
        }
        if (kind == AamKind.SARH_FOX1) {
            return p(6.8, CombatRangeConfig.AAM_THRUST, CombatRangeConfig.AAM_MAX_BPT,
                    1.50, 86.0, false, false,
                    45, 420, 1.30, 0.9992, 0.993, 0.120,
                    FlightAeroCoeff.AAM_MED_G_MID, FlightAeroCoeff.AAM_MED_G_TERM, 1.15,
                    FlightAeroCoeff.balance(CombatRangeConfig.AAM_THRUST, CombatRangeConfig.AAM_MAX_BPT),
                    FlightAeroCoeff.AAM_MED_INDUCED);
        }
        if (kind == AamKind.IR_FOX2) {
            return p(8.0, CombatRangeConfig.AAM_THRUST, CombatRangeConfig.IR_AAM_MAX_BPT,
                    1.40, 84.0, false, false,
                    35, 320, 1.40, 0.9990, 0.990, 0.130,
                    FlightAeroCoeff.AAM_IR_G_MID, FlightAeroCoeff.AAM_IR_G_TERM, 1.05,
                    FlightAeroCoeff.balance(CombatRangeConfig.AAM_THRUST, CombatRangeConfig.IR_AAM_MAX_BPT),
                    FlightAeroCoeff.AAM_IR_INDUCED);
        }
        if (arm) {
            return p(6.0, 0.065, 5.0, 1.25, 80.0, false, false,
                    55, 760, 1.25, 0.9994, 0.990, 0.030,
                    FlightAeroCoeff.ARM_G_MID, FlightAeroCoeff.ARM_G_TERM, 1.25,
                    FlightAeroCoeff.balance(0.065, 5.0), FlightAeroCoeff.ARM_INDUCED);
        }
        if (agm || className.contains("tvguided")) {
            boolean topAttack = com.yourname.radaraddon.guidance.AgmFamily.topAttack(className);
            return p(8.5, 0.035, 2.4, 1.05, 82.0, false, topAttack,
                    45, 800, 1.25, 0.9992, 0.993, 0.014,
                    FlightAeroCoeff.AGM_G_MID, FlightAeroCoeff.AGM_G_TERM, 2.2,
                    FlightAeroCoeff.balance(0.035, 2.4), FlightAeroCoeff.AGM_INDUCED);
        }
        if (className.contains("groundmissile") || className.contains("groundnuclear")) {
            return p(6.0, 0.04, 3.0, 1.15, 75.0, false, false,
                    70, 1100, 1.20, 0.9994, 0.994, 0.016,
                    FlightAeroCoeff.GROUND_G_MID, FlightAeroCoeff.GROUND_G_TERM, 3.0,
                    FlightAeroCoeff.balance(0.04, 3.0), FlightAeroCoeff.GROUND_INDUCED);
        }
        if (cruise) {
            return p(6.0, 0.0175, 1.6, 1.15,
                    45.0, false, false,
                    80, 2000, 1.25, 0.9995, 0.994, 0.012,
                    FlightAeroCoeff.CRUISE_G_MID, FlightAeroCoeff.CRUISE_G_TERM, 2.0,
                    FlightAeroCoeff.balance(0.0175, 1.6), FlightAeroCoeff.CRUISE_INDUCED);
        }
        if (vls) {
            return p(2.8, 0.06, 4.0, 1.0, 72.0, false, false,
                    70, 800, 1.20, 0.9994, 0.99950, 0.025, 96, 124, 0.90,
                    FlightAeroCoeff.balance(0.06, 4.0), 0.0045);
        }
        if (close) {
            boolean laser = className.contains("antitankmissile");
            return p(laser ? 8.0 : 6.0, 0.055, 3.6, 1.20, 80.0, false, false,
                    40, 360, 1.30, 0.9991, 0.990, 0.045, laser ? 150 : 128, laser ? 185 : 160, 1.20,
                    FlightAeroCoeff.balance(0.055, 3.6), 0.0055);
        }
        if (rocket) {
            boolean laser = className.contains("farrocketlaser") || className.endsWith(".missiletansheentity")
                    || className.equals("missiletansheentity");
            return p(laser ? 5.0 : 2.8, 0.070, 4.5, 0.90, 70.0, false, false,
                    35, 300, 1.35, 0.9990, 0.99600, 0.035, laser ? 145 : 120, laser ? 175 : 145, 0.85,
                    FlightAeroCoeff.balance(0.070, 4.5), 0.0035);
        }
        return fallback();
    }

    private static MissileFlightProfile fallback() {
        return p(3.0, 0.050, 4.0, 1.0, 70.0, false, false,
                40, 700, 1.20, 0.9993, 0.99920, 0.030, 145, 175, 0.90,
                FlightAeroCoeff.balance(0.050, 4.0), 0.004);
    }

    private static MissileFlightProfile p(double turn, double thrust, double maxSpeed, double minSpeed,
                                          double maxDive, boolean gravity, boolean topAttack,
                                          int boostTicks, int burnTicks, double boostMul,
                                          double poweredDrag, double coastDrag, double turnLoss,
                                          double gMid, double gTerminal, double minControlSpeed,
                                          double dragCoeff, double inducedCoeff) {
        return new MissileFlightProfile(turn, thrust, maxSpeed, minSpeed, maxDive, gravity, topAttack,
                boostTicks, burnTicks, boostMul, poweredDrag, coastDrag, turnLoss,
                gMid, gTerminal, minControlSpeed, dragCoeff, inducedCoeff);
    }
}

