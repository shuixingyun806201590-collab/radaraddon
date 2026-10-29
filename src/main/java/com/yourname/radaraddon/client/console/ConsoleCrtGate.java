package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.client.display.PpiDetail;

/**
 * CRT 画不画、多大、多久重画（PL-008 D4；门控照 {@code SensorDisplayRenderer}，TK-007 §6）。纯函数，测试直接调。
 * <ul>
 *   <li>&gt; 96 格不画；看的是屏背面不画；视锥外且 &gt; 16 格不画（视锥外 ≤ 16 格只画上次画面，不重画、不登记观众）</li>
 *   <li>LOD = {@link PpiDetail#fromDistSq}（18 / 48 格）三档：贴图边长 ×1 / ×0.75 / ×0.5，重画间隔 100 / 150 / 300 ms</li>
 *   <li>贴图：屏面 = 部件格数 − 0.4（两侧各 0.2 格边框），每格 160 px，单边 ≤ 384（TK-007 §1.4），8 px 对齐</li>
 * </ul>
 *
 * @param draw    画屏幕
 * @param animate 在视锥内：允许重画、登记观众
 */
public record ConsoleCrtGate(boolean draw, boolean animate, PpiDetail lod, int texW, int texH, long repaintMs) {

    public static final double MAX_DIST_SQ = 96.0 * 96.0;
    public static final double OFF_VIEW_DIST_SQ = 16.0 * 16.0;
    public static final float SCREEN_INSET = 0.2f;
    public static final int PX_PER_CELL = 160;
    public static final int MAX_SIDE = 384;
    private static final ConsoleCrtGate SKIP = new ConsoleCrtGate(false, false, PpiDetail.LOW, 0, 0, 0L);

    public static ConsoleCrtGate decide(double distSq, boolean frontFacing, boolean inView, int partW, int partH) {
        if (!(distSq <= MAX_DIST_SQ)) return SKIP;
        if (!frontFacing) return SKIP;
        if (!inView && distSq > OFF_VIEW_DIST_SQ) return SKIP;
        PpiDetail lod = PpiDetail.fromDistSq(distSq);
        return new ConsoleCrtGate(true, inView, lod, texSide(partW, lod), texSide(partH, lod), repaintMs(lod));
    }

    public static int texSide(int cells, PpiDetail lod) {
        float screen = Math.max(0.2f, cells - 2f * SCREEN_INSET);
        int full = Math.min(MAX_SIDE, Math.round(screen * PX_PER_CELL));
        float k = lod == PpiDetail.HIGH ? 1f : (lod == PpiDetail.MED ? 0.75f : 0.5f);
        int side = Math.round(full * k / 8f) * 8;
        return Math.max(32, Math.min(MAX_SIDE, side));
    }

    public static long repaintMs(PpiDetail lod) {
        return lod == PpiDetail.HIGH ? 100L : (lod == PpiDetail.MED ? 150L : 300L);
    }
}
