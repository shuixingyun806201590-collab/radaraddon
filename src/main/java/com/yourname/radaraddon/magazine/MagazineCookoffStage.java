package com.yourname.radaraddon.magazine;

/**
 * 弹药库殉爆阶段（M2）。
 */
public enum MagazineCookoffStage {
    /** 完好 */
    INTACT,
    /** 受伤但未危急 */
    DAMAGED,
    /** HP≤50%：冒烟 */
    CRITICAL,
    /** HP≤25%：倒计时殉爆 */
    COOKING,
    /** 已殉爆（结构待拆） */
    DETONATED;

    public static MagazineCookoffStage fromHeat(int heat, boolean cooking, boolean detonated) {
        if (detonated) return DETONATED;
        if (cooking) return COOKING;
        if (heat >= MagazineConfig.HEAT_FUSE) return COOKING;
        if (heat >= 40) return CRITICAL;
        if (heat > 0) return DAMAGED;
        return INTACT;
    }
}
