package com.yourname.radaraddon.client.armortest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 常用 CBC / CBCMS 大口径弹种目录（与 munition_properties JSON 对齐）。
 */
public final class ArmorShellCatalog {

    private static final List<ArmorShellSpec> ALL;

    static {
        List<ArmorShellSpec> list = new ArrayList<>();
        // CBC
        list.add(shell("cbc:ap_shot", "AP 实心弹", "CBC", 2f, 1f, 8f, 0.70f, 0f));
        list.add(shell("cbc:ap_shell", "AP 榴弹", "CBC", 2f, 0.5f, 6f, 0.70f, 5f));
        list.add(shell("cbc:he_shell", "HE 榴弹", "CBC", 1f, 1f, 2f, 0.70f, 8f));
        list.add(shell("cbc:solid_shot", "实心弹", "CBC", 1f, 1f, 8f, 0.70f, 0f));
        list.add(shell("cbc:shrapnel_shell", "榴霰弹", "CBC", 1f, 1f, 2f, 0.70f, 2f));
        // CBCMS 重点穿甲
        list.add(shell("cbcms:shelless_ap_shot", "无壳 AP", "CBCMS", 2.75f, 1f, 5f, 0.5f, 0f));
        list.add(shell("cbcms:apbc_shot", "APBC 实心", "CBCMS", 2.55f, 1f, 14f, 0.5f, 0f));
        list.add(shell("cbcms:apbc_shell", "APBC 榴弹", "CBCMS", 2.55f, 1f, 14f, 0.5f, 5.5f));
        list.add(shell("cbcms:sap_shell", "SAP 半穿甲", "CBCMS", 2.55f, 1f, 7.5f, 0.26f, 6.5f));
        list.add(shell("cbcms:apfsds_shot", "APFSDS", "CBCMS", 1.5f, 1f, 14f, 0.7f, 0f));
        list.add(shell("cbcms:baked_apfsds_shot", "烤 APFSDS", "CBCMS", 1.9f, 1f, 7f, 0.7f, 0f));
        list.add(shell("cbcms:aphe_super_heavy_shell", "超重 APHE", "CBCMS", 2.55f, 1f, 15.5f, 0.64f, 7.5f));
        list.add(shell("cbcms:normal_ap_shot", "双联 AP", "CBCMS", 2.5f, 1f, 8.75f, 0.5f, 0f));
        list.add(shell("cbcms:normal_ap_shell", "双联 APHE", "CBCMS", 2.5f, 1f, 6.5f, 0.7f, 3.5f));
        list.add(shell("cbcms:extended_ap_shot", "加长 AP", "CBCMS", 2.5f, 1f, 8f, 0.5f, 0f));
        list.add(shell("cbcms:shelless_sap_shell", "无壳 SAP", "CBCMS", 1.5f, 1f, 5f, 0.26f, 3f));
        list.add(shell("cbcms:hesh_shell", "HESH", "CBCMS", 1.5f, 1f, 4f, 0.01f, 8f));
        ALL = Collections.unmodifiableList(list);
    }

    private ArmorShellCatalog() {}

    private static ArmorShellSpec shell(String id, String name, String src,
                                        float pen, float tough, float mass, float defl, float boom) {
        return new ArmorShellSpec(id, name, src, pen, tough, mass, defl, boom, -0.05, 0.01);
    }

    public static List<ArmorShellSpec> all() {
        return ALL;
    }

    public static ArmorShellSpec byIndex(int i) {
        if (ALL.isEmpty()) return null;
        int n = ALL.size();
        return ALL.get(Math.floorMod(i, n));
    }

    public static int indexOf(ArmorShellSpec spec) {
        if (spec == null) return 0;
        int i = ALL.indexOf(spec);
        return i < 0 ? 0 : i;
    }
}
