package com.yourname.radaraddon.client.display;

/**
 * 搜索 PPI 调色板（PL-008 D4：从 {@link SearchPpiPainter} 抽出的全部颜色常量）。
 * <ul>
 *   <li>{@link #GREEN}：墙屏 / 方块 GUI 现值，<b>逐个等于抽取前的字面量</b>（旧屏像素不变，test_console_crt 对比）</li>
 *   <li>{@link #AMBER}：操作台 CRT 默认（A2 α 低疲劳琥珀）；{@link #CRT_GREEN}：CRT 可选绿色（α 曲线换绿荧光）</li>
 * </ul>
 * CRT 两套由 {@link #crt} 从"荧光色 + 底色 + 余辉参数"推出，A2 改选只改 {@code AMBER} 那一行的数值。
 * 带 {@link #phosphor} 的调色板：扫描扇按两段余辉、尾迹角按衰减到 2% 的时间，不画旧 CRT 线，最后由
 * {@link CrtPhosphor#finish} 成像；{@code phosphor == null}（GREEN）走原画法。
 */
public final class PpiPalette {

    public final String id;
    // ---- TK-007 §6 字段表（A2 填数值）
    public final int bg, diskEdge, disk, diskCore, grid, accent, text, muted, warn;
    /** 航迹点拖尾保留时长（{@link PpiTrailStore}，现值 2500，沿用） */
    public final long trailMs;
    /** 扫描头光斑 alpha（0..1）；GREEN 记录旧常量 0x48，旧画法仍用字面量 */
    public final float glowAlpha;
    /** 扫描扇头部 alpha（0..1）；GREEN 记录旧常量 0x94（0x04+0x90），旧画法仍用字面量 */
    public final float sweepAlpha;
    // ---- 抽自 SearchPpiPainter / PpiFx 的内联色
    /** 距离环 / 十字 / 扇区线的 RGB（alpha 由画法给） */
    public final int ringRgb;
    public final int shipHeading, friend, twsAccent, select;
    /** TWS 闸门字 / 扇区刻度 RGB */
    public final int gateRgb;
    /** 速度短线 / TWS 角框 RGB */
    public final int stubRgb;
    public final int tagTitle, tagBg;
    public final int lookDownClutterRgb, terrainShadow, prfRing, prfText;
    /** HUD 底条 RGB */
    public final int hudBgRgb;
    public final int bezelOuter, bezelMid, bezelInner;
    /** 扫描线按频段着色（墙屏）；false = 用 accent */
    public final boolean bandSweep;
    /** 光点用船色（墙屏）；false = 单色荧光 */
    public final boolean shipColors;
    /** null = 旧画法（t³ 扇 + OptClientSettings CRT 线） */
    public final CrtPhosphor phosphor;

    public static final PpiPalette GREEN = new PpiPalette("green",
            0xFF030A08, 0xFF061610, 0xFF081C14, 0xFF0C2820, 0xFF1A4A32,
            0xFF3CFF6A, 0xFFC8FFE0, 0xFF4A8870, 0xFFFF6644,
            2500L, 0x48 / 255f, 0x94 / 255f,
            0x3CFF9A, 0xFF6688AA, 0xFF00F4FF, 0xFF66FFCC, 0xFFFFEE66,
            0x66FFAA, 0xAAFFEE, 0xFFE8FFEE, 0xCC020805,
            0x9A8866, 0x2A1A1408, 0x883CFFFF, 0xFF88EEFF,
            0x04100A, 0xFF010604, 0xFF06140E, 0xFF0A1C14,
            true, true, null);

    /** A2 α 低疲劳琥珀：荧光 #FFA826、底 #0E0B07、a 0.35 τ1 0.08 s τ2 1.6 s、尾迹 0.55、峰 0.85、扫描线 12%、玻璃 6%、辉光 1 px */
    public static final PpiPalette AMBER = crt("amber",
            new CrtPhosphor(0xFFA826, 0x0E0B07, 0.35f, 0.08f, 1.6f, 0.55f, 0.85f, 0.12f, 0.06f, 1));

    /** CRT 可选绿色：α 曲线，荧光 #5CE87A、底 #060B07（A2 绿色备选） */
    public static final PpiPalette CRT_GREEN = crt("crt_green",
            new CrtPhosphor(0x5CE87A, 0x060B07, 0.35f, 0.08f, 1.6f, 0.55f, 0.85f, 0.12f, 0.06f, 1));

    public PpiPalette(String id, int bg, int diskEdge, int disk, int diskCore, int grid,
                      int accent, int text, int muted, int warn,
                      long trailMs, float glowAlpha, float sweepAlpha,
                      int ringRgb, int shipHeading, int friend, int twsAccent, int select,
                      int gateRgb, int stubRgb, int tagTitle, int tagBg,
                      int lookDownClutterRgb, int terrainShadow, int prfRing, int prfText,
                      int hudBgRgb, int bezelOuter, int bezelMid, int bezelInner,
                      boolean bandSweep, boolean shipColors, CrtPhosphor phosphor) {
        this.id = id;
        this.bg = bg;
        this.diskEdge = diskEdge;
        this.disk = disk;
        this.diskCore = diskCore;
        this.grid = grid;
        this.accent = accent;
        this.text = text;
        this.muted = muted;
        this.warn = warn;
        this.trailMs = trailMs;
        this.glowAlpha = glowAlpha;
        this.sweepAlpha = sweepAlpha;
        this.ringRgb = ringRgb & 0xFFFFFF;
        this.shipHeading = shipHeading;
        this.friend = friend;
        this.twsAccent = twsAccent;
        this.select = select;
        this.gateRgb = gateRgb & 0xFFFFFF;
        this.stubRgb = stubRgb & 0xFFFFFF;
        this.tagTitle = tagTitle;
        this.tagBg = tagBg;
        this.lookDownClutterRgb = lookDownClutterRgb & 0xFFFFFF;
        this.terrainShadow = terrainShadow;
        this.prfRing = prfRing;
        this.prfText = prfText;
        this.hudBgRgb = hudBgRgb & 0xFFFFFF;
        this.bezelOuter = bezelOuter;
        this.bezelMid = bezelMid;
        this.bezelInner = bezelInner;
        this.bandSweep = bandSweep;
        this.shipColors = shipColors;
        this.phosphor = phosphor;
    }

    /**
     * CRT 调色板：所有画面色 = 底色与荧光色按亮度插值（成像时只看强度，色相由荧光决定）。
     * 亮度分级参照 A2 示意：网格 0.28、次要字 0.5、正文 0.85、选中/友军 1.0。
     */
    public static PpiPalette crt(String id, CrtPhosphor p) {
        int ph = p.phosphorRgb, bgc = p.bgRgb;
        return new PpiPalette(id,
                opaque(bgc), lvl(bgc, ph, 0.02f), lvl(bgc, ph, 0.035f), lvl(bgc, ph, 0.05f), lvl(bgc, ph, 0.28f),
                opaque(ph), lvl(bgc, ph, 0.85f), lvl(bgc, ph, 0.5f), opaque(ph),
                2500L, 0.28f, p.tailMax,
                lvl(bgc, ph, 0.7f) & 0xFFFFFF, lvl(bgc, ph, 0.45f), opaque(ph), lvl(bgc, ph, 0.9f), opaque(ph),
                lvl(bgc, ph, 0.8f) & 0xFFFFFF, lvl(bgc, ph, 0.75f) & 0xFFFFFF, lvl(bgc, ph, 0.95f), 0xCC000000 | bgc,
                lvl(bgc, ph, 0.45f) & 0xFFFFFF, 0x2A000000 | bgc, 0x88000000 | (lvl(bgc, ph, 0.6f) & 0xFFFFFF), lvl(bgc, ph, 0.7f),
                bgc, opaque(bgc), lvl(bgc, ph, 0.01f), lvl(bgc, ph, 0.025f),
                false, false, p);
    }

    /** {@code (alpha << 24) | rgb} */
    public static int a(int alpha, int rgb) {
        return (alpha << 24) | (rgb & 0x00FFFFFF);
    }

    private static int opaque(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    /** 不透明色：bg + t·(fg − bg)，逐通道 */
    static int lvl(int bg, int fg, float t) {
        int r = mix((bg >> 16) & 255, (fg >> 16) & 255, t);
        int g = mix((bg >> 8) & 255, (fg >> 8) & 255, t);
        int b = mix(bg & 255, fg & 255, t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int mix(int a, int b, float t) {
        return Math.max(0, Math.min(255, Math.round(a + (b - a) * t)));
    }

    @Override
    public String toString() {
        return "PpiPalette[" + id + "]";
    }
}
