package com.yourname.radaraddon.cannon.lance;

import java.util.List;

/**
 * 光矛模块拼接（美术 modular_layout.json）：从闭口机匣往炮口方向一格一节：
 * 机匣 1 + 散热节 R（≥1）+ 直管 G（≥0，散热节与直管可混排）+ 炮口 1，中间不许夹其它方块。
 * 炮身几何长度 = 3.25 + R + G 格（1/1→5.25，4/1→8.25，8/1→12.25，2/0→5.25，2/3→8.25）。
 * 炮口出光点：炮口方块中心再往前 0.55 格（模型前框突出 0.04）。纯 Java。
 */
public final class LanceLayout {
    public static final double MUZZLE_EXIT_FROM_CENTER = 0.55;

    public final boolean valid;
    public final String reason;
    public final int radiators;
    public final int guides;
    /** 炮口方块距机匣方块的格数（= R + G + 1）。 */
    public final int muzzleIndex;

    private LanceLayout(boolean valid, String reason, int radiators, int guides, int muzzleIndex) {
        this.valid = valid;
        this.reason = reason;
        this.radiators = radiators;
        this.guides = guides;
        this.muzzleIndex = muzzleIndex;
    }

    public static LanceLayout invalid(String reason) {
        return new LanceLayout(false, reason, 0, 0, -1);
    }

    /** @param chain 从机匣起沿炮口方向的模块，null 表示不是光矛模块（CBC 钢管等）。 */
    public static LanceLayout of(List<LanceModuleKind> chain) {
        if (chain == null || chain.isEmpty() || chain.get(0) != LanceModuleKind.RECEIVER) {
            return invalid("no_receiver");
        }
        int r = 0;
        int g = 0;
        for (int i = 1; i < chain.size(); i++) {
            LanceModuleKind k = chain.get(i);
            if (k == null) return invalid("foreign_block");
            switch (k) {
                case RADIATOR:
                    r++;
                    break;
                case GUIDE:
                    g++;
                    break;
                case MUZZLE:
                    if (i != chain.size() - 1) return invalid("muzzle_not_last");
                    if (r < 1) return invalid("no_radiator");
                    return new LanceLayout(true, "", r, g, i);
                case RECEIVER:
                default:
                    return invalid("second_receiver");
            }
        }
        return invalid("no_muzzle");
    }

    /** 炮身几何长度（格）。 */
    public static double modelLength(int radiators, int guides) {
        return 3.25 + radiators + guides;
    }

    /** 出光点在炮轴上距机匣方块中心的距离（格）。 */
    public double muzzleExitDistance() {
        return muzzleIndex + MUZZLE_EXIT_FROM_CENTER;
    }

    /** 第 i 节散热节（0 起，从机匣往前数）的方块索引；散热节都在直管之前时 = i+1。 */
    public static int radiatorIndex(List<LanceModuleKind> chain, int i) {
        int n = -1;
        for (int k = 1; k < chain.size(); k++) {
            if (chain.get(k) == LanceModuleKind.RADIATOR && ++n == i) return k;
        }
        return -1;
    }
}
