package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.client.console.ConsoleFcDisplayCache;
import com.yourname.radaraddon.network.FcrSaContact;

/**
 * 操作台 CRT 的火控画面（PL-008 FC-2，视频 {@code out.video_fc}）：绑定火控的方位–仰角窗口——横轴方位（以当前指向为中心 ±30°），
 * 纵轴仰角 −5..45°；波门十字框（±4°）在手动时跟着拨杆走、锁定时套在目标上；队列目标画点、锁定目标画亮块。
 * 数据：火控跟踪包（{@link SensorFeedCache#getTracking}，操作台以观众身份订阅）+ 包 7 火控席段。角制同碟（0 东 / 90 南）。
 */
public final class FcScopePainter {

    public static final float HALF_AZ = 30f, EL_MIN = -5f, EL_MAX = 45f, GATE = 4f;

    private FcScopePainter() {}

    public static void paint(PixelCanvas c, SensorFeedCache.TrackingFeed f, ConsoleFcDisplayCache.FcDisplay d, CrtView v, long nowMs) {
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
        String standby = d == null ? "NO FCR" : f == null ? "NO DATA" : !f.powered ? (f.warmingUp ? "FC WARM" : "FC OFF") : null;
        if (standby != null) {
            PpiText.drawCentered(c, standby, w / 2, (yTop + yBot) / 2 - 3, pal.text);
            return;
        }
        int rgb = pal.accent & 0xFFFFFF;
        float center = d.az();
        for (int a = -20; a <= 20; a += 10) {
            int gx = col(center + a, center, x0, pw);
            for (int y = yTop; y <= yBot; y += 3) c.blend(gx, y, PpiPalette.a(a == 0 ? 0x88 : 0x44, pal.grid));
        }
        for (int e = 0; e <= 40; e += 10) {
            int gy = row(e, yTop, ph);
            for (int x = x0; x <= x1; x += 3) c.blend(x, gy, PpiPalette.a(e == 0 ? 0x99 : 0x44, pal.grid));
        }
        // 队列目标
        if (f.queueContacts != null) {
            for (FcrSaContact k : f.queueContacts) {
                double[] a = aim(k.relX, k.relY, k.relZ);
                int px = col((float) a[0], center, x0, pw), py = row((float) a[1], yTop, ph);
                if (px < x0 || px > x1 || py < yTop || py > yBot) continue;
                BScopePainter.blendRect(c, px - 1, py - 1, px + 2, py + 2, (0x99 << 24) | rgb);
            }
        }
        // 锁定目标
        boolean locked = f.lockedShipId != 0;
        float gAz = d.az(), gEl = d.el();
        if (locked) {
            double[] a = aim(f.lockRelX, f.lockRelY, f.lockRelZ);
            gAz = (float) a[0];
            gEl = (float) a[1];
            int px = col(gAz, center, x0, pw), py = row(gEl, yTop, ph);
            BScopePainter.blendRect(c, px - 2, py - 2, px + 3, py + 3, 0xFF000000 | rgb);
        }
        // 波门
        int gx0 = col(gAz - GATE, center, x0, pw), gx1 = col(gAz + GATE, center, x0, pw);
        int gy0 = row(gEl + GATE, yTop, ph), gy1 = row(gEl - GATE, yTop, ph);
        int ga = d.inGate() && (nowMs / 250) % 2 == 0 ? 0xFF : 0xBB;
        int gc = PpiPalette.a(ga, pal.select);
        for (int x = gx0; x <= gx1; x++) {
            c.blend(x, gy0, gc);
            c.blend(x, gy1, gc);
        }
        for (int y = gy0; y <= gy1; y++) {
            c.blend(gx0, y, gc);
            c.blend(gx1, y, gc);
        }
        int cx = col(gAz, center, x0, pw), cy = row(gEl, yTop, ph);
        BScopePainter.blendRect(c, cx - 1, cy, cx + 2, cy + 1, gc);
        BScopePainter.blendRect(c, cx, cy - 1, cx + 1, cy + 2, gc);
        if (f.jamHint) PpiFx.drawJamSnow(c, (x0 + x1) / 2, (yTop + yBot) / 2, Math.min(pw, ph) / 2, nowMs);
        String head = locked ? "FC TRK" : d.manual() ? "FC MAN" : "FC STBY";
        PpiText.draw(c, head, x0, m, pal.text);
        String g = Math.round(d.gateM()) + "M";
        PpiText.draw(c, g, x1 - PpiText.measure(g), m, pal.muted);
        PpiText.drawTiny(c, String.format(java.util.Locale.ROOT, "AZ %03.0f EL %02.0f", AScopePainter.wrap360(gAz), gEl), x0, yBot + 3, pal.muted);
        if (d.inGate()) PpiText.drawTiny(c, "IN GATE", x1 - 30, yBot + 3, pal.text);
    }

    /** 世界相对向量 → {方位（0 东 / 90 南）, 仰角}。 */
    public static double[] aim(double dx, double dy, double dz) {
        double az = Math.toDegrees(Math.atan2(dz, dx));
        if (az < 0) az += 360;
        return new double[]{az, Math.toDegrees(Math.atan2(dy, Math.max(1e-9, Math.hypot(dx, dz))))};
    }

    static int col(float az, float center, int x0, int pw) {
        double d = AScopePainter.norm(az - center);
        return x0 + (int) Math.round((d + HALF_AZ) / (2.0 * HALF_AZ) * (pw - 1));
    }

    static int row(float el, int yTop, int ph) {
        float k = (Math.max(EL_MIN, Math.min(EL_MAX, el)) - EL_MIN) / (EL_MAX - EL_MIN);
        return yTop + ph - Math.round(k * ph);
    }
}
