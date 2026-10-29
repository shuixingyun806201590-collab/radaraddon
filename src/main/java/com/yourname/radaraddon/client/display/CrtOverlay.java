package com.yourname.radaraddon.client.display;

/**
 * 操作台 CRT 的叠加层（PL-008 D4）：未接视频的"无视频"屏、PPI 上的方位/距离标线。
 * 几何与 {@link SearchPpiPainter#paint} 相同（pad = max(4, size/40)，R = scope/2 − 4）。
 */
public final class CrtOverlay {

    private CrtOverlay() {}

    /** 未接视频：暗屏 + 稀疏噪点 + "NO VIDEO"（TK-007 §6）。噪点按 seed 与时间片确定。 */
    public static void noVideo(PixelCanvas c, PpiPalette pal, long nowMs, long seed) {
        PpiText.begin(c);
        int w = c.width, h = c.height;
        c.clear(pal.bg);
        int rgb = pal.accent & 0xFFFFFF;
        int n = Math.max(12, w * h / 600);
        long slot = nowMs / 90L;
        for (int i = 0; i < n; i++) {
            long k = (seed * 0x9E3779B97F4A7C15L) ^ (slot * 0xC2B2AE3D27D4EB4FL) ^ (i * 0x165667B19E3779F9L);
            k ^= k >>> 31;
            k *= 0xD6E8FEB86659FD93L;
            k ^= k >>> 32;
            int x = (int) ((k & 0xFFFF) * w >>> 16);
            int y = (int) (((k >>> 16) & 0xFFFF) * h >>> 16);
            int a = 0x18 + (int) ((k >>> 32) & 0x3F);
            c.blend(x, y, (a << 24) | rgb);
        }
        PpiText.drawCentered(c, "NO VIDEO", w / 2, h / 2 - PpiText.lineHeight() / 2, pal.muted);
    }

    /** PPI 方位标线（从中心到边）与距离标线（虚线圈）。 */
    public static void ppiMarks(PixelCanvas c, CrtView v) {
        if (!v.hasAzMark() && !v.hasRngMark()) return;
        PpiPalette pal = v.palette();
        int size = c.size;
        int pad = Math.max(4, size / 40);
        int scope = size - pad * 2;
        int cx = pad + scope / 2, cy = pad + scope / 2;
        int R = scope / 2 - 4;
        int col = PpiPalette.a(0xCC, pal.select & 0xFFFFFF);
        if (v.hasAzMark()) {
            double rad = Math.toRadians(v.azMark());
            double cos = Math.cos(rad), sin = Math.sin(rad);
            for (int r = 4; r < R - 2; r += 5) {
                int xa = cx + (int) (cos * r), ya = cy + (int) (sin * r);
                int xb = cx + (int) (cos * Math.min(R - 2, r + 3)), yb = cy + (int) (sin * Math.min(R - 2, r + 3));
                c.blendLine(xa, ya, xb, yb, col);
            }
        }
        if (v.hasRngMark()) {
            int rr = Math.round(Math.max(0f, Math.min(1f, v.rngMark())) * R);
            if (rr > 1) PpiFx.dashedCircle(c, cx, cy, rr, col, 4, 4);
        }
    }
}
