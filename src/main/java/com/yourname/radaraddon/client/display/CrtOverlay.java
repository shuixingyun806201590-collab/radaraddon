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
    /**
     * MARK 选中的目标：在 PPI 上按它的扫描位置画一个闪烁方框（几何同 {@link #ppiMarks}：量程 = 馈送半径）。
     * 选中的不在本帧扫描结果里（已出量程 / 丢失）就不画。
     */
    public static void ppiSelected(PixelCanvas c, CrtView v, @org.jetbrains.annotations.Nullable SensorFeedCache.SearchFeed feed, long selected, long nowMs) {
        if (selected == 0L || feed == null || feed.results == null || feed.radarWorldPos == null || feed.radius <= 0) return;
        for (com.yourname.radaraddon.vs2.ShipScanResult r : feed.results) {
            if (r == null || r.shipId != selected || r.center == null) continue;
            int size = c.size;
            int pad = Math.max(4, size / 40);
            int scope = size - pad * 2;
            int cx = pad + scope / 2, cy = pad + scope / 2;
            int R = scope / 2 - 4;
            double dx = (r.center.x - feed.radarWorldPos.x) / feed.radius, dz = (r.center.z - feed.radarWorldPos.z) / feed.radius;
            if (dx * dx + dz * dz > 1.0) return;
            int px = cx + (int) Math.round(dx * R), py = cy + (int) Math.round(dz * R);
            int h = Math.max(4, size / 40);
            int col = PpiPalette.a((nowMs / 300) % 2 == 0 ? 0xFF : 0x99, v.palette().select & 0xFFFFFF);
            for (int i = -h; i <= h; i++) {
                c.blend(px + i, py - h, col);
                c.blend(px + i, py + h, col);
                c.blend(px - h, py + i, col);
                c.blend(px + h, py + i, col);
            }
            return;
        }
    }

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
