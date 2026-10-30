package com.yourname.radaraddon.client.display;

/**
 * 搜索 PPI 一次绘制的选项（PL-008 D4）。{@link #LEGACY} = 墙屏 / GUI 原画法（GREEN、画杂波、画友军标记）。
 *
 * @param palette  调色板
 * @param clutter  画杂波（CRT {@code mti} 端口为真时不画）
 * @param iffMarks 友军按 IFF 标记（CRT {@code iff} 端口为假时友军当普通回波画）
 */
public record PpiPaintOpts(PpiPalette palette, boolean clutter, boolean iffMarks) {

    public static final PpiPaintOpts LEGACY = new PpiPaintOpts(PpiPalette.GREEN, true, true);

    public PpiPaintOpts {
        if (palette == null) palette = PpiPalette.GREEN;
    }
}
