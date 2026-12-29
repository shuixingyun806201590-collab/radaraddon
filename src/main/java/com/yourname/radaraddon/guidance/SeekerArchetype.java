package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.ordnance.OrdinanceKind;
import org.jetbrains.annotations.Nullable;

/**
 * 挂架与弹上导引头共用显示分类，须在基础挂架归并前识别主动中距。
 */
public enum SeekerArchetype {
    IR_DOGFIGHT("格斗红外"),
    SARH_MID("中距半主动"),
    ARH_FAR("远距主动"),
    ANTISHIP_CRUISE("对舰巡航"),
    PG_STRIKE("对地精确"),
    HEAVY_BALLISTIC("重型弹道"),
    OTHER(""),
    ARH_MID("早期主动中距"),
    ARH_MID_2("先进双链抗扰主动中距");

    public final String label;

    SeekerArchetype(String label) {
        this.label = label;
    }

    public static SeekerArchetype ofRack(byte kind) {
        if (kind == com.yourname.radaraddon.fleet.FleetRackKinds.MEDIUM_RADAR_A) return ARH_MID;
        if (kind == com.yourname.radaraddon.fleet.FleetRackKinds.MEDIUM_RADAR_D) return ARH_MID_2;
        // Fleet SAMs shared kind 5 (anti-ship) or 12 before FCR-W1; they are active-radar interceptors.
        if (com.yourname.radaraddon.fleet.FleetRackKinds.isSam(kind)) return ARH_FAR;
        kind = com.yourname.radaraddon.fleet.FleetRackKinds.base(kind);
        return switch (kind) {
            case 13, 16, 21, com.yourname.radaraddon.fleet.FleetRackKinds.CLOSE_3 -> IR_DOGFIGHT;
            case 20 -> SARH_MID;
            case 14, 17 -> ARH_FAR;
            case 5, 28 -> ANTISHIP_CRUISE;
            case 0, 1, 3, 4, 6, 7, 8, 9, 15, 18, 19, 30, 33, 47 -> PG_STRIKE;
            case 35 -> HEAVY_BALLISTIC;
            default -> OTHER;
        };
    }

    public static SeekerArchetype ofAam(@Nullable AamKind k) {
        if (k == null) return OTHER;
        return switch (k) {
            case IR_FOX2, AA_IR_RADAR -> IR_DOGFIGHT;
            case SARH_FOX1, VLS_SAM -> SARH_MID;
            case ARH_FOX3_MED -> ARH_MID;
            case ARH_FOX3_MED_2 -> ARH_MID_2;
            case ARH_FOX3_FAR -> ARH_FAR;
            default -> OTHER;
        };
    }

    public static SeekerArchetype ofOrdinance(@Nullable OrdinanceKind k) {
        if (k == null) return HEAVY_BALLISTIC;
        if (k == OrdinanceKind.GUIDE_SARH) return SARH_MID;
        if (k == OrdinanceKind.GUIDE_ARH) return ARH_FAR;
        if (k == OrdinanceKind.GUIDE_LASER) return PG_STRIKE;
        return HEAVY_BALLISTIC;
    }

    public static String labelRack(byte kind, int count) {
        String base = LaserPodRackScan.zhName(kind, count);
        if (com.yourname.radaraddon.fleet.FleetRackKinds.isFleet(kind)
                || com.yourname.radaraddon.fleet.FleetRackKinds.isCloseIr(kind)) return base; // distinguish seeker tiers in STORES
        SeekerArchetype a = ofRack(kind);
        if (a == OTHER || a.label.isEmpty()) return base;
        if (base != null && base.contains(a.label)) return base;
        return a.label;
    }
}
