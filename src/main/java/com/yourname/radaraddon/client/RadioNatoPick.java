package com.yourname.radaraddon.client;

import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.radionet.RadioNatoCatalog;
import com.yourname.radaraddon.radionet.RadioNatoType;

/** 当前选中的兵牌归属/功能。顶层类，禁止塞进 Overlay。 */
public final class RadioNatoPick {

    public static byte aff = RadioMarkSnap.AFF_HOSTILE;
    public static byte fn = RadioMarkSnap.FN_INF;
    public static byte cat = RadioNatoCatalog.CAT_INF;
    public static int catPage;
    public static int fnPage;

    private RadioNatoPick() {}

    public static int meta(byte source) {
        return RadioMarkSnap.packMeta(aff, fn, source);
    }

    public static String affZh() {
        return switch (aff) {
            case RadioMarkSnap.AFF_FRIEND -> "友军";
            case RadioMarkSnap.AFF_NEUTRAL -> "中立";
            case RadioMarkSnap.AFF_UNKNOWN -> "未知";
            default -> "敌军";
        };
    }

    public static String fnZh() {
        RadioNatoType t = RadioNatoCatalog.byFn(fn);
        return t == null ? "未知单位" : t.zh;
    }

    public static String label() {
        return affZh() + " · " + fnZh();
    }
}
