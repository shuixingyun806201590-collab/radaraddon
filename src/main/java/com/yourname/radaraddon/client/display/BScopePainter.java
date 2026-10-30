package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.sensor.ClutterSample;
import com.yourname.radaraddon.sensor.RadarSpan;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * 操作台 CRT 的 B 显（方位–距离，PL-008 D4，TK-007 §6）：横轴方位、纵轴距离（下 0 上量程）。
 * 扇扫（TWS）只画扇区 {@code scanAngle ± 75°}；圆扫画整圈，中心在方位标线（未接则正北）。
 * 余辉：每列按"落后扫描线多少秒"取 {@code tailMax·I(age)} 压一层底辉；回波刚扫过最亮，之后按同一曲线变暗。
 * 方位角制同 PPI（数学角 0 = 东、90 = 南）。画面数据只来自 {@link SensorFeedCache}。
 */
public final class BScopePainter {

    /** 与 SearchPpiPainter 的扇区宽度一致（D3b 端口化后改读同步值） */
    static final float TWS_HALF = 75f;
    /** 正北（PPI 数学角） */
    static final float NORTH = 270f;
    /** 底辉强度（A2 示意 0.30） */
    private static final float WASH = 0.30f;

    private BScopePainter() {}

    /** 画面方位窗口：{中心, 半宽}。 */
    public static float[] window(SensorFeedCache.SearchFeed f, CrtView v) {
        if (f.mode == SearchRadarBlockEntity.RadarMode.TWS) return new float[]{wrap(f.scanAngle), TWS_HALF};
        return new float[]{v.hasAzMark() ? wrap(v.azMark()) : NORTH, 180f};
    }

    /** 方位 → 列（窗口外返回 -1）。 */
    public static int column(double az, float center, float half, int x0, int w) {
        double d = AScopePainter.norm(az - center);
        if (Math.abs(d) > half) return -1;
        return x0 + (int) Math.round((d + half) / (2.0 * half) * (w - 1));
    }

    /**
     * 扫描线落后角 → 年龄（秒）。{@code dir} = 天线转向（+1 方位增大 / -1）。
     */
    public static double ageBehind(double az, double sweepAz, int dir, double dps) {
        double behind = dir >= 0 ? wrap(sweepAz - az) : wrap(az - sweepAz);
        return behind / Math.max(1e-3, dps);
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
        float[] win = window(f, v);
        float center = win[0], half = win[1];
        double sweep = SearchPpiPainter.scanAngleOf(f);
        Minecraft mc = Minecraft.getInstance();
        float rate = com.yourname.radaraddon.radar.RadarAntennaMotion.liveRateDegPerTick(mc.level, f.pos);
        int dir = rate < 0f ? -1 : 1;
        double dps = Math.abs(rate) * 20.0;
        if (dps < 1.0) dps = 36.0;
        CrtPhosphor phos = pal.phosphor;
        int rgb = pal.accent & 0xFFFFFF;

        // 网格
        for (int i = 1; i < 6; i++) {
            int gx = x0 + pw * i / 6;
            for (int y = yTop; y <= yBot; y += 3) c.blend(gx, y, PpiPalette.a(0x55, pal.grid));
        }
        for (int i = 1; i < 5; i++) {
            int gy = yBot - ph * i / 5;
            for (int x = x0; x <= x1; x += 3) c.blend(x, gy, PpiPalette.a(0x55, pal.grid));
        }
        // 余辉底辉：每列一层
        if (phos != null) {
            for (int x = x0; x <= x1; x++) {
                double az = center - half + (x - x0) / (double) Math.max(1, pw - 1) * 2.0 * half;
                int a = Math.round(phos.tailAlpha(ageBehind(az, sweep, dir, dps)) * WASH);
                if (a > 1) {
                    for (int y = yTop; y <= yBot; y += 1) c.blend(x, y, (a << 24) | rgb);
                }
            }
        }
        // 杂波
        if (!v.mti() && f.clutter != null) {
            float binDeg = 360f / ClutterSample.AZ_BINS;
            for (ClutterSample cs : f.clutter) {
                double az = (cs.az() + 0.5) * binDeg;
                int cx = column(az, center, half, x0, pw);
                if (cx < 0) continue;
                int cy = yBot - (int) ((cs.rng() + 0.5) / ClutterSample.RNG_BINS * ph);
                int a = Math.max(0x10, Math.min(0x90, cs.pwr() / 2));
                a = Math.round(a * echoFade(phos, ageBehind(az, sweep, dir, dps)));
                int bw = Math.max(1, (int) (binDeg / (2.0 * half) * pw / 2));
                for (int dx = -bw; dx <= bw; dx++) c.blend(cx + dx, cy, (a << 24) | rgb);
            }
        }
        // 回波
        java.util.HashSet<Long> spanned = new java.util.HashSet<>();
        if (f.spans != null) {
            for (RadarSpan s : f.spans) {
                if (s == null) continue;
                spanned.add(s.shipId);
                if (f.jammed && !s.friend) continue;
                double a0 = s.minAz, a1 = s.maxAz;
                if (a1 < a0) a1 += 360.0;
                double mid = (a0 + a1) * 0.5;
                int cx = column(mid, center, half, x0, pw);
                if (cx < 0) continue;
                int halfW = Math.max(2, (int) Math.round((a1 - a0) / (2.0 * half) * pw * 0.5));
                int yA = yBot - (int) (Math.min(1f, s.maxRange / radius) * ph);
                int yB = yBot - (int) (Math.min(1f, s.minRange / radius) * ph);
                if (yB - yA < 2) yA = yB - 2;
                float fade = echoFade(phos, ageBehind(mid, sweep, dir, dps));
                int alpha = Math.max(0x30, Math.round(0xFF * fade * (s.pdPass ? 1f : 0.6f)));
                blendRect(c, cx - halfW, yA, cx + halfW + 1, yB + 1, (alpha << 24) | rgb);
                if (s.friend && v.iff()) {
                    blendRect(c, cx - halfW - 2, yA - 3, cx + halfW + 3, yA - 2, PpiPalette.a(alpha, pal.friend));
                }
            }
        }
        if (f.results != null && f.radarWorldPos != null) {
            for (ShipScanResult r : f.results) {
                if (r == null || spanned.contains(r.shipId)) continue;
                if (f.jammed && !r.iffFriend) continue;
                double rx = r.center.x - f.radarWorldPos.x, rz = r.center.z - f.radarWorldPos.z;
                double rng = Math.hypot(rx, rz);
                if (rng > radius) continue;
                double az = Math.toDegrees(Math.atan2(rz, rx));
                int cx = column(az, center, half, x0, pw);
                if (cx < 0) continue;
                int cy = yBot - (int) (rng / radius * ph);
                int alpha = Math.max(0x30, Math.round(0xFF * echoFade(phos, ageBehind(az, sweep, dir, dps))));
                blendRect(c, cx - 2, cy - 1, cx + 3, cy + 1, (alpha << 24) | rgb);
                if (r.iffFriend && v.iff()) blendRect(c, cx - 4, cy - 4, cx + 5, cy - 3, PpiPalette.a(alpha, pal.friend));
            }
        }
        // 扫描线
        int sx = column(sweep, center, half, x0, pw);
        if (sx >= 0) c.vLine(sx, yTop, yBot, 0xFF000000 | rgb);
        // 标线
        if (v.hasAzMark()) {
            int mx = column(v.azMark(), center, half, x0, pw);
            if (mx >= 0) {
                for (int y = yTop; y <= yBot; y += 4) blendRect(c, mx, y, mx + 1, y + 2, PpiPalette.a(0xCC, pal.select));
            }
        }
        if (v.hasRngMark()) {
            int my = yBot - Math.round(Math.max(0f, Math.min(1f, v.rngMark())) * ph);
            blendRect(c, x0, my, x1 + 1, my + 1, PpiPalette.a(0xCC, pal.select));
        }
        if (f.jammed) PpiFx.drawJamSnow(c, (x0 + x1) / 2, (yTop + yBot) / 2, Math.min(pw, ph) / 2, nowMs);
        // 表头与刻度
        String head = f.mode == SearchRadarBlockEntity.RadarMode.TWS ? "B  TWS" : "B  SCAN";
        PpiText.draw(c, head, x0, m, pal.text);
        String rs = radius + "M";
        PpiText.draw(c, rs, x1 - PpiText.measure(rs), m, pal.muted);
        PpiText.drawTiny(c, String.format("%03.0f", wrap(center - half)), x0, yBot + 3, pal.muted);
        String r = String.format("%03.0f", wrap(center + half));
        PpiText.drawTiny(c, r, x1 - PpiText.measure(r), yBot + 3, pal.muted);
        if (v.mti()) PpiText.drawTiny(c, "MTI", (x0 + x1) / 2 - 6, yBot + 3, pal.muted);
    }

    /** 半透明矩形（{@link PixelCanvas#fill} 是写入不是混合，余辉成像只看颜色，必须先混合） */
    static void blendRect(PixelCanvas c, int x0, int y0, int x1, int y1, int argb) {
        for (int y = Math.max(0, y0); y < Math.min(c.height, y1); y++) {
            for (int x = Math.max(0, x0); x < Math.min(c.width, x1); x++) c.blend(x, y, argb);
        }
    }

    /** 回波亮度：刚扫过 = 1，之后按 {@code tailMax·I(age)}；无余辉参数（旧调色板）恒 1。 */
    static float echoFade(CrtPhosphor p, double ageSec) {
        if (p == null) return 1f;
        if (ageSec < 0.05) return 1f;
        return Math.max(0.12f, p.tailMax * p.persist(ageSec));
    }

    static float wrap(double a) {
        return (float) AScopePainter.wrap360(a);
    }
}
