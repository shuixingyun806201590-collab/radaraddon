package com.yourname.radaraddon.guidance.aam;

import net.minecraft.world.entity.Entity;

/**
 * 空空弹种（北约 FOX 呼叫）。
 * <ul>
 *   <li>FOX-2 IR：近距红外 — 易被热焰诱饵；无雷达制导</li>
   *   <li>AA_IR_RADAR：舰载防空红外+雷达双模（portableantiairmissile_2）</li>
   *   <li>VLS_SAM：陆基垂发防空（groundmissile_3）— 包线对齐远距空空；加速对齐远距空空，自身极速高于空空、低于火控 SAM</li>
   *   <li>FOX-1 SARH：中距半主动 — 火控/机载持续锁目标则正常制导；脱锁立即丢目标</li>
 *   <li>FOX-3 ARH：中、远距主动 — 惯性/数据链中制导，火控脱锁后仍可飞向目标</li>
 * </ul>
 */
public enum AamKind {
    NONE,
    IR_FOX2,
    /** 舰载防空：红外诱饵敏感 + 可用火控雷达锁舰 */
    AA_IR_RADAR,
    /** 陆基垂发防空：雷达 FOV+过载；飞距对齐远距空空，加速与远距空空相同，自身极速更高 */
    VLS_SAM,
    SARH_FOX1,
    /** 早期主动中距。 */
    ARH_FOX3_MED,
    ARH_FOX3_FAR,
    /** 先进双链抗扰主动中距。追加在旧枚举之后，保留已有序号。 */
    ARH_FOX3_MED_2;

    public static final String NBT_KIND = "radaraddon_aam_kind";

    /** 垂发 {@code Groundmissile*tansheEntity} 类名里带 {@code missile2}，绝不能当中距空空。 */
    public static boolean isVlsMunitionName(String cn) {
        if (cn == null || cn.isEmpty()) return false;
        String n = cn.toLowerCase(java.util.Locale.ROOT);
        return n.contains("groundmissile") || n.contains("groundnuclear") || n.contains("ground_nuclear");
    }

    /** kind 12：{@code Groundmissile3tansheEntity} / {@code groundmissile_3tanshe}。 */
    public static boolean isVlsSamName(String cn) {
        if (cn == null || cn.isEmpty()) return false;
        String n = cn.toLowerCase(java.util.Locale.ROOT);
        return n.contains("groundmissile3") || n.contains("groundmissile_3");
    }

    /** kind 11 集束。 */
    public static boolean isVlsClusterName(String cn) {
        if (cn == null || cn.isEmpty()) return false;
        String n = cn.toLowerCase(java.util.Locale.ROOT);
        if (isVlsSamName(n)) return false;
        return n.contains("groundmissile2") || n.contains("groundmissile_2");
    }

    /** 远距空空 {@code Farmissile*tansheEntity}。 */
    public static boolean isFarAamName(String cn) {
        if (cn == null || isVlsMunitionName(cn)) return false;
        return cn.toLowerCase(java.util.Locale.ROOT).contains("farmissile");
    }

    /** Registry paths used by class-free flight previews. */
    public static AamKind mediumRadarName(String n) {
        if (n == null) return NONE;
        return switch (n) {
            case "medium_radar_a", "radaraddon:medium_radar_a" -> ARH_FOX3_MED;
            case "medium_radar_d", "medium_radar_d_missile",
                    "radaraddon:medium_radar_d", "radaraddon:medium_radar_d_missile" -> ARH_FOX3_MED_2;
            default -> NONE;
        };
    }

    /** 中距空空 {@code Missile2tansheEntity} / {@code missile_2tanshe}，不含垂发。 */
    public static boolean isMediumAamName(String cn) {
        if (isVlsMunitionName(cn) || cn == null) return false;
        String n = cn.toLowerCase(java.util.Locale.ROOT);
        if (n.contains("closemissile") || n.contains("farmissile")) return false;
        return mediumRadarName(n) != NONE || n.contains("missile2") || n.contains("missile_2tanshe")
                || n.contains("mediummissile")
                || n.contains("medium_missile")
                || (n.contains("medium") && n.contains("missile"));
    }

    /** Includes all three close-range launchers, regardless of the entity/registry spelling. */
    public static boolean isCloseAamName(String cn) {
        return cn != null && cn.toLowerCase(java.util.Locale.ROOT).contains("closemissile");
    }

    public static boolean isAamClassName(String cn) {
        if (cn == null) return false;
        if (isVlsSamName(cn)) return true;
        if (isVlsMunitionName(cn)) return false;
        String n = cn.toLowerCase(java.util.Locale.ROOT);
        return isCloseAamName(n)
                || isFarAamName(n)
                || n.contains("antiairmissiletanshe")
                || n.contains("portableantiair")
                || isMediumAamName(n);
    }

    public static AamKind fromEntity(Entity e) {
        if (e == null) return NONE;
        if(e instanceof com.yourname.radaraddon.fleet.FleetCruisemissileEntity f&&f.round().airToAir())return ARH_FOX3_FAR;
        if(e instanceof com.yourname.radaraddon.fleet.FleetCruisemissileEntity f&&f.round().sam())return VLS_SAM;
        // Old launches could save a SARH tag on an active round before the first guidance tick.
        if (e instanceof MediumAamSource source) {
            AamKind physical = source.mediumKind();
            if (physical == ARH_FOX3_MED || physical == ARH_FOX3_MED_2) return physical;
        }
        String cn0 = e.getClass().getName();
        if (isVlsSamName(cn0)) {
            String taggedSam = e.getPersistentData().getString(NBT_KIND);
            if (taggedSam != null && !taggedSam.isEmpty()) {
                try {
                    AamKind k = valueOf(taggedSam);
                    if (k == VLS_SAM) return VLS_SAM;
                } catch (Exception ignored) {
                }
            }
            return VLS_SAM;
        }
        // 必须先于 NBT：旧 tick 可能把垂发-2 错标成 SARH_FOX1
        if (isVlsMunitionName(cn0)) {
            e.getPersistentData().remove(NBT_KIND);
            return NONE;
        }
        String tagged = e.getPersistentData().getString(NBT_KIND);
        if (tagged != null && !tagged.isEmpty()) {
            try {
                return valueOf(tagged);
            } catch (IllegalArgumentException unknownKind) {
                // An unrecognised save tag falls back to the native projectile class.
            }
        }
        String cn = e.getClass().getName().toLowerCase(java.util.Locale.ROOT);
        if (isCloseAamName(cn)) return IR_FOX2;
        if (isFarAamName(cn)) return ARH_FOX3_FAR;
        if (isMediumAamName(cn)) {
            return SARH_FOX1;
        }
        if (cn.contains("antiairmissiletanshe") || cn.contains("portableantiair")) {
            return IR_FOX2;
        }
        return NONE;
    }

    public void tag(Entity e) {
        if (e != null) e.getPersistentData().putString(NBT_KIND, name());
    }

    public boolean isAam() {
        return this != NONE;
    }

    public boolean isArh() {
        return this == ARH_FOX3_MED || this == ARH_FOX3_MED_2 || this == ARH_FOX3_FAR;
    }

    public boolean isRadar() {
        return this == SARH_FOX1 || isArh()
                || this == AA_IR_RADAR || this == VLS_SAM;
    }

    public boolean isIr() {
        return this == IR_FOX2 || this == AA_IR_RADAR;
    }

    /** 纯红外：火控可不绑雷达锁舰；仍可红外锥内自主截获 */
    public boolean isIrOnly() {
        return this == IR_FOX2;
    }
}
