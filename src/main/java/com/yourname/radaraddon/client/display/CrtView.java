package com.yourname.radaraddon.client.display;

/**
 * 操作台 CRT 一次绘制的显示参数（PL-008 D4；由 {@code ConsoleCrtParams.resolve} 按"接线优先、否则核心同步值"算出）。
 *
 * @param palette 调色板（默认 {@link PpiPalette#AMBER}）
 * @param azMark  方位标线，PPI 数学角（0 = 东、90 = 南，与 {@code scanAngle}/{@code set.sector_ctr} 同角制）；NaN = 不画
 * @param rngMark 距离标线 0..1（× 量程）；NaN = 不画
 * @param mti     杂波抑制：真 = 不画杂波
 * @param iff     画友军 IFF 标记
 * @param level   亮度系数（{@link CrtPhosphor#level}，0.4..1）
 */
public record CrtView(PpiPalette palette, float azMark, float rngMark, boolean mti, boolean iff, float level) {

    public CrtView {
        if (palette == null) palette = PpiPalette.AMBER;
        if (!Float.isFinite(level)) level = CrtPhosphor.level(0.8f);
    }

    public boolean hasAzMark() {
        return Float.isFinite(azMark);
    }

    public boolean hasRngMark() {
        return Float.isFinite(rngMark);
    }

    public PpiPaintOpts ppiOpts() {
        return new PpiPaintOpts(palette, !mti, iff);
    }
}
