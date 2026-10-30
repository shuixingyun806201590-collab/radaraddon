package com.yourname.radaraddon.guidance.ir;

import java.util.List;
import java.util.function.LongPredicate;

/**
 * BAL1：玩家红外弹看到的"战役 AI 飞机放的热焰弹"视在热乘以 pm_flare（默认 0.7）。只改这一发弹本次扫描的热源列表，
 * 别人放的热焰弹、AI 弹看到的热焰弹都不变。纯逻辑，顶层类。
 */
public final class IrFlareDiscount {
    private IrFlareDiscount() {}

    /** 返回被打折的热焰弹数。 */
    public static int apply(List<IrHeatSource> seen, LongPredicate campaignAircraft, double scale) {
        if (seen == null || campaignAircraft == null || !(scale < 1) || !(scale >= 0)) return 0;
        int n = 0;
        for (IrHeatSource h : seen) {
            if (h.kind != IrHeatSource.FLARE || h.launchShip == 0 || !campaignAircraft.test(h.launchShip)) continue;
            h.apparent *= scale; n++;
        }
        return n;
    }
}
