package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.core.BlockPos;

/**
 * 操作台 CRT 的 E 显（仰角–距离，PL-008 A4；SAM Simulator 火控舱的仰角指示器）：横轴距离（左 0 右量程），
 * 纵轴仰角 0..{@link #MAX_EL}°（下 0 上满）。只画方位标线 ±{@link #WINDOW}° 内的回波（未接方位标线 = 全向），
 * 距离标线画竖线，仰角栅格每 5°。余辉同 B 显：回波按"刚扫过多久"变暗。画面数据只来自 {@link SensorFeedCache}。
 */
public final class EScopePainter {

    /** 纵轴满刻度仰角 */
    public static final float MAX_EL = 30f;
    /** 方位窗口半宽（接了方位标线时） */
    public static final float WINDOW = 15f;

    private EScopePainter() {}

    /** 目标相对雷达的仰角（度）。 */
    public static double elevation(double dx, double dy, double dz) {
        return Math.toDegrees(Math.atan2(dy, Math.max(1e-6, Math.hypot(dx, dz))));
    }

    public static void paint(PixelCanvas c, SensorFeedCache.SearchFeed f, BlockPos key, CrtView v, long nowMs) {
        PpiPalette pal = v.palette();
        PpiText.begin(c);
        int w = c.width, h = c.height;
        c.clear(pal.bg);
        int m = Math.max(3, Math.min(w, h) / 20);
        int textH = PpiText.lineHeight() + 2;
        int x0 = m, x1 = w - m - 1, yTop = m + textH, yBot = h - m - textH;
        int pw = x1 - x0 + 1, ph = yBot - yTop;
        if (pw < 8 || ph < 8) return;
        c.fill(x0 - 1, yTop - 1, x1 + 2, yBot + 2, pal.diskEdge);
        String standby = AScopePainter.standbyText(f);
        if (standby != null) {
            PpiText.drawCentered(c, standby, w / 2, (yTop + yBot) / 2 - 3, pal.text);
            return;
        }
        int radius = Math.max(1, f.radius);
        int rgb = pal.accent & 0xFFFFFF;
        // 栅格：仰角每 5°，距离五等分
        for (int e = 5; e < MAX_EL; e += 5) {
            int gy = yBot - Math.round(e / MAX_EL * ph);
            for (int x = x0; x <= x1; x += 3) c.blend(x, gy, PpiPalette.a(0x55, pal.grid));
        }
        for (int i = 1; i < 5; i++) {
            int gx = x0 + pw * i / 5;
            for (int y = yTop; y <= yBot; y += 3) c.blend(gx, y, PpiPalette.a(0x55, pal.grid));
        }
        // 地平线（0°）
        c.hLine(x0, x1, yBot, PpiPalette.a(0xAA, pal.grid));
        double sweep = SearchPpiPainter.scanAngleOf(f);
        CrtPhosphor phos = pal.phosphor;
        if (f.results != null && f.radarWorldPos != null) {
            for (ShipScanResult r : f.results) {
                if (r == null) continue;
                if (f.jammed && !r.iffFriend) continue;
                double dx = r.center.x - f.radarWorldPos.x, dy = r.center.y - f.radarWorldPos.y, dz = r.center.z - f.radarWorldPos.z;
                double rng = Math.hypot(dx, dz);
                if (rng > radius) continue;
                double az = Math.toDegrees(Math.atan2(dz, dx));
                if (v.hasAzMark() && Math.abs(AScopePainter.norm(az - v.azMark())) > WINDOW) continue;
                double el = elevation(dx, dy, dz);
                if (el < -1 || el > MAX_EL) continue;
                int cx = x0 + (int) Math.round(rng / radius * (pw - 1));
                int cy = yBot - (int) Math.round(Math.max(0, el) / MAX_EL * ph);
                double age = BScopePainter.ageBehind(az, sweep, 1, 36.0);
                int alpha = Math.max(0x40, Math.round(0xFF * BScopePainter.echoFade(phos, age)));
                // 回波 = 横向短亮条（距离分辨好、仰角波束宽）
                BScopePainter.blendRect(c, cx - 1, cy - 2, cx + 2, cy + 2, (alpha << 24) | rgb);
                if (r.iffFriend && v.iff()) BScopePainter.blendRect(c, cx - 3, cy - 5, cx + 4, cy - 4, PpiPalette.a(alpha, pal.friend));
            }
        }
        if (v.hasRngMark()) {
            int mx = x0 + Math.round(Math.max(0f, Math.min(1f, v.rngMark())) * (pw - 1));
            for (int y = yTop; y <= yBot; y += 4) BScopePainter.blendRect(c, mx, y, mx + 1, y + 2, PpiPalette.a(0xCC, pal.select));
        }
        if (f.jammed) PpiFx.drawJamSnow(c, (x0 + x1) / 2, (yTop + yBot) / 2, Math.min(pw, ph) / 2, nowMs);
        String head = v.hasAzMark() ? String.format("E  AZ %03.0f", AScopePainter.wrap360(v.azMark())) : "E  ALL";
        PpiText.draw(c, head, x0, m, pal.text);
        String rs = radius + "M";
        PpiText.draw(c, rs, x1 - PpiText.measure(rs), m, pal.muted);
        PpiText.drawTiny(c, "0", x0, yBot + 3, pal.muted);
        PpiText.drawTiny(c, "EL " + (int) MAX_EL, x0 + 2, yTop + 1, pal.muted);
    }
}
