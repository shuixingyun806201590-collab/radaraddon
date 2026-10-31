package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.client.display.PpiDetail;

/**
 * CRT 画不画、多大、多久重画（PL-008 D4；门控照 {@code SensorDisplayRenderer}，TK-007 §6）。纯函数，测试直接调。
 * <ul>
 *   <li>&gt; 96 格不画；看的是屏背面不画；视锥外且 &gt; 16 格不画（视锥外 ≤ 16 格只画上次画面，不重画、不登记观众）</li>
 *   <li>LOD = {@link PpiDetail#fromDistSq}（18 / 48 格）三档：贴图边长 ×1 / ×0.75 / ×0.5，重画间隔 100 / 150 / 300 ms</li>
 *   <li>贴图：屏面 = 部件格数 − 0.4（两侧各 0.2 格边框），每格 160 px，单边 ≤ 384（TK-007 §1.4），8 px 对齐</li>
 *   <li>FC-3 近看档：≤ {@link #CLOSE_DIST} 格且<b>正对着看</b>（视线离屏中心 ≤ ~16°，{@link #GAZE_DOT}）→ {@code zoom} = 2，
 *       每格 320 px、单边 ≤ {@link #MAX_SIDE_CLOSE}；像素字随之 ×2（{@code PpiText.setZoom}），字的实际大小不变，线条 / 噪声 / 回波细一倍。
 *       只给盯着的那块屏（帧数：640² 成像一块约 6 ms，贴近一台台子时旁边几块不必跟着升档）</li>
 * </ul>
 *
 * @param draw    画屏幕
 * @param animate 在视锥内：允许重画、登记观众
 * @param zoom    像素倍率（1 常规，2 近看）
 */
public record ConsoleCrtGate(boolean draw, boolean animate, PpiDetail lod, int texW, int texH, long repaintMs, int zoom) {

    public static final double MAX_DIST_SQ = 96.0 * 96.0;
    public static final double OFF_VIEW_DIST_SQ = 16.0 * 16.0;
    public static final float SCREEN_INSET = 0.2f;
    public static final int PX_PER_CELL = 160;
    public static final int MAX_SIDE = 384;
    /** 近看档距离（格）与单边上限 */
    public static final double CLOSE_DIST = 5.0;
    public static final int MAX_SIDE_CLOSE = 640;
    /** 视线方向 · 到屏中心方向 ≥ 此值算"正对着看"（cos 16°） */
    public static final float GAZE_DOT = 0.96f;
    private static final ConsoleCrtGate SKIP = new ConsoleCrtGate(false, false, PpiDetail.LOW, 0, 0, 0L, 1);

    /** 旧签名：在视锥内即算正对着看（测试 / 无视线信息时）。 */
    public static ConsoleCrtGate decide(double distSq, boolean frontFacing, boolean inView, int partW, int partH) {
        return decide(distSq, frontFacing, inView, inView, partW, partH);
    }

    /** @param gazed 正对着看（视线离屏中心 ≤ ~16°）：近看档只给它 */
    public static ConsoleCrtGate decide(double distSq, boolean frontFacing, boolean inView, boolean gazed, int partW, int partH) {
        if (!(distSq <= MAX_DIST_SQ)) return SKIP;
        if (!frontFacing) return SKIP;
        if (!inView && distSq > OFF_VIEW_DIST_SQ) return SKIP;
        PpiDetail lod = PpiDetail.fromDistSq(distSq);
        int zoom = inView && gazed && distSq <= CLOSE_DIST * CLOSE_DIST ? 2 : 1;
        return new ConsoleCrtGate(true, inView, lod, texSide(partW, lod, zoom), texSide(partH, lod, zoom), repaintMs(lod), zoom);
    }

    public static int texSide(int cells, PpiDetail lod) {
        return texSide(cells, lod, 1);
    }

    public static int texSide(int cells, PpiDetail lod, int zoom) {
        int z = Math.max(1, Math.min(2, zoom));
        int max = z == 1 ? MAX_SIDE : MAX_SIDE_CLOSE;
        float screen = Math.max(0.2f, cells - 2f * SCREEN_INSET);
        int full = Math.min(max, Math.round(screen * PX_PER_CELL * z));
        float k = lod == PpiDetail.HIGH ? 1f : (lod == PpiDetail.MED ? 0.75f : 0.5f);
        int side = Math.round(full * k / 8f) * 8;
        return Math.max(32, Math.min(max, side));
    }

    public static long repaintMs(PpiDetail lod) {
        return lod == PpiDetail.HIGH ? 100L : (lod == PpiDetail.MED ? 150L : 300L);
    }
}
