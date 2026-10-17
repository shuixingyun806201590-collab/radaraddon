package com.yourname.radaraddon.bench;

import java.util.Locale;
import java.util.Set;

/**
 * PL-008 A0：按 {@code ShipDamageEvent.sourceEntityType}（实体注册名）分武器大类。
 * AAM：本轮钩子见过的空空弹实体类型，或名字像本模组空空弹；GUN：自动炮/子弹类；其余（含空串，
 * 例如 CIWS/RCWS hitscan、沉没事件的 null 来源）为 OTHER。
 */
public final class BenchAcmWeapon {
    public static final String AAM = "AAM";
    public static final String GUN = "GUN";
    public static final String OTHER = "OTHER";

    private static final String[] AAM_NAMES = {
            "closemissile", "farmissile", "missile_2tanshe", "missile2tanshe",
            "antiairmissile", "portableantiair", "mediummissile", "medium_missile"
    };
    private static final String[] GUN_NAMES = {
            "autocannon", "bullet", "machine_gun", "machinegun", "gatling", "minigun"
    };

    private BenchAcmWeapon() {}

    public static String classify(String sourceType, Set<String> knownAamTypes) {
        if (sourceType == null || sourceType.isEmpty()) return OTHER;
        if (knownAamTypes != null && knownAamTypes.contains(sourceType)) return AAM;
        String n = sourceType.toLowerCase(Locale.ROOT);
        // 垂发/对地导弹不算空空弹（与 AamKind.isVlsMunitionName 同口径；防空垂发 groundmissile_3 不在空战场景里）
        if (n.contains("groundmissile") || n.contains("groundnuclear")) return OTHER;
        for (String s : AAM_NAMES) if (n.contains(s)) return AAM;
        for (String s : GUN_NAMES) if (n.contains(s)) return GUN;
        return OTHER;
    }
}
