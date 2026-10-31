package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.client.console.ConsoleFcDisplayCache;
import com.yourname.radaraddon.network.FcrSaContact;
import com.yourname.radaraddon.radar.RadarAperture;
import com.yourname.radaraddon.sensor.RadarSpan;
import com.yourname.radaraddon.vs2.ShipScanResult;
import java.util.ArrayList;
import java.util.List;

/**
 * 操作台 CRT 的火控画面（PL-008 FC-2，视频 {@code out.video_fc}）：绑定火控的方位–仰角窗口——横轴方位（以当前指向为中心 ±30°），
 * 纵轴仰角 −5..45°；波门十字框（±4°）在手动时跟着拨杆走、锁定时套在目标上；队列目标画点、锁定目标画亮块。
 * 数据：火控跟踪包（{@link SensorFeedCache#getTracking}，操作台以观众身份订阅）+ 包 7 火控席段。角制同碟（0 东 / 90 南）。
 * <p>FC-3 波形：画面是接收机视频而不是符号——本台核心搜索馈送里的内核回波（{@code RadarSpan.snr}、杂波格、干扰 / 雨 / 雷暴）
 * 经 {@link FcSignalModel} 按火控碟的波束图摊开（主瓣 + 旁瓣），低仰角有地杂波带，底噪随干扰抬高；符号（队列点、锁定块、波门框）叠在上面。
 * 距离扫迹在另一块屏：同一路视频接到 A 显框时画 {@link #paintRange}。只读馈送，不产生新目标。
 */
public final class FcScopePainter {

    public static final float HALF_AZ = 30f, EL_MIN = -5f, EL_MAX = 45f, GATE = 4f;

    private FcScopePainter() {}

    /** 无搜索馈送的旧入口（只有符号 + 火控队列回波）。 */
    public static void paint(PixelCanvas c, SensorFeedCache.TrackingFeed f, ConsoleFcDisplayCache.FcDisplay d, CrtView v, long nowMs) {
        paint(c, f, null, d, v, nowMs);
    }

    public static void paint(PixelCanvas c, SensorFeedCache.TrackingFeed f, SensorFeedCache.SearchFeed sf, ConsoleFcDisplayCache.FcDisplay d,
                             CrtView v, long nowMs) {
        PpiPalette pal = v.palette();
        PpiText.begin(c);
        int w = c.width, h = c.height;
        c.clear(pal.bg);
        int m = Math.max(3, Math.min(w, h) / 20);
        int textH = PpiText.lineHeight() + 2;
        int x0 = m, x1 = w - m - 1, yTop = m + textH, yFoot = h - m - textH;
        int yBot = yFoot - 2;
        int pw = x1 - x0 + 1, ph = yBot - yTop;
        if (pw < 8 || ph < 8) return;
        c.fill(x0 - 1, yTop - 1, x1 + 2, yBot + 2, pal.diskEdge);
        String standby = d == null ? "NO FCR" : f == null ? "NO DATA" : !f.powered ? (f.warmingUp ? "FC WARM" : "FC OFF") : null;
        if (standby != null) {
            PpiText.drawCentered(c, standby, w / 2, (yTop + yBot) / 2 - 3, pal.text);
            return;
        }
        int rgb = pal.accent & 0xFFFFFF;
        int z = PpiText.zoom(); // 近看档：标记按像素倍率放大，实际大小不变
        float center = d.az();
        boolean locked = f.lockedShipId != 0;
        float gAz = d.az(), gEl = d.el();
        if (locked) {
            double[] a = aim(f.lockRelX, f.lockRelY, f.lockRelZ);
            gAz = (float) a[0];
            gEl = (float) a[1];
        }
        // ---- 接收机视频（FC-3）
        float half = beamHalf(f);
        List<FcSignalModel.Echo> echoes = echoes(f, sf);
        boolean jammed = f.jamHint || (sf != null && sf.jammed);
        float floor = FcSignalModel.noiseFloor(jammed, f.burnThrough, sf != null && sf.raining, sf != null && sf.thunderNoise);
        double rangeMax = rangeScale(f, sf, d);
        float[] clut = sf == null ? null : FcSignalModel.clutterByAz(sf.clutter, sf.radius, rangeMax);
        long frame = nowMs / AScopePainter.TRACE_SPACING_MS;
        int step = PpiDetail.current() == PpiDetail.LOW ? 2 : 1;
        for (int y = yTop; y <= yBot; y += step) {
            float el = elOf(y, yTop, ph);
            for (int x = x0; x <= x1; x += step) {
                float az = azOf(x, center, x0, pw);
                float s = FcSignalModel.raster(echoes, clut, az, el, half) + FcSignalModel.noise(frame, x / step, y / step) * floor;
                if (s < 0.04f) continue;
                int al = Math.min(255, Math.round(s * 230f));
                if (step == 1) c.blend(x, y, (al << 24) | rgb);
                else BScopePainter.blendRect(c, x, y, x + step, y + step, (al << 24) | rgb);
            }
        }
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
                BScopePainter.blendRect(c, px - z, py - z, px + 2 * z, py + 2 * z, (0x99 << 24) | rgb);
            }
        }
        // 锁定目标
        if (locked) {
            int px = col(gAz, center, x0, pw), py = row(gEl, yTop, ph);
            BScopePainter.blendRect(c, px - 2 * z, py - 2 * z, px + 3 * z, py + 3 * z, 0xFF000000 | rgb);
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
        BScopePainter.blendRect(c, cx - z, cy, cx + 2 * z, cy + z, gc);
        BScopePainter.blendRect(c, cx, cy - z, cx + z, cy + 2 * z, gc);
        // 干扰：自卫干扰机跟着目标 → 目标方位一条竖向噪声频闪（烧穿时变淡）
        if (jammed) {
            int sx = col(locked ? gAz : center, center, x0, pw);
            int sw = Math.max(2, Math.round(half / (2f * HALF_AZ) * pw));
            float k = f.burnThrough ? 0.35f : 0.8f;
            for (int y = yTop; y <= yBot; y++) {
                for (int x = sx - sw; x <= sx + sw; x++) {
                    if (x < x0 || x > x1) continue;
                    float n = FcSignalModel.noise(frame * 7 + 3, x, y) * k;
                    if (n > 0.05f) c.blend(x, y, (Math.min(255, Math.round(n * 255f)) << 24) | rgb);
                }
            }
        }
        String head = locked ? "FC TRK" : d.manual() ? "FC MAN" : "FC STBY";
        PpiText.draw(c, head, x0, m, pal.text);
        String g = Math.round(d.gateM()) + "M";
        PpiText.draw(c, g, x1 - PpiText.measure(g), m, pal.muted);
        PpiText.drawTiny(c, String.format(java.util.Locale.ROOT, "AZ %03.0f EL %02.0f", AScopePainter.wrap360(gAz), gEl), x0, yFoot + 3, pal.muted);
        if (d.inGate()) PpiText.drawTiny(c, "IN GATE", x1 - 30, yFoot + 3, pal.text);
        if (jammed) PpiText.drawTiny(c, f.burnThrough ? "B/T" : "JAM", (x0 + x1) / 2 - 6, yFoot + 3, pal.warn);
    }

    /**
     * 火控 A 显（距离屏）：同一路 {@code out.video_fc} 接到 A 显框（2×1）时画这张——沿当前指向（锁定时 = 目标方向）的距离扫迹，
     * 横轴 0..量程（每 km 刻度），主波、回波、杂波按 {@link FcSignalModel#trace}，噪声底同方位–仰角屏，距离门缺口 + 门标线。
     */
    public static void paintRange(PixelCanvas c, SensorFeedCache.TrackingFeed f, SensorFeedCache.SearchFeed sf, ConsoleFcDisplayCache.FcDisplay d,
                                  CrtView v, long nowMs) {
        PpiPalette pal = v.palette();
        PpiText.begin(c);
        int w = c.width, h = c.height;
        c.clear(pal.bg);
        int m = Math.max(3, Math.min(w, h) / 16);
        int textH = PpiText.lineHeight() + 2;
        int x0 = m, x1 = w - m - 1, yTop = m + textH, yBot = h - m - textH;
        int pw = x1 - x0 + 1, ph = yBot - yTop;
        if (pw < 8 || ph < 6) return;
        c.fill(x0 - 1, yTop - 1, x1 + 2, yBot + 2, pal.diskEdge);
        c.fill(x0, yTop, x1 + 1, yBot + 1, pal.bg);
        String standby = d == null ? "NO FCR" : f == null ? "NO DATA" : !f.powered ? (f.warmingUp ? "FC WARM" : "FC OFF") : null;
        if (standby != null) {
            PpiText.drawCentered(c, standby, w / 2, (yTop + yBot) / 2 - 3, pal.text);
            return;
        }
        int rgb = pal.accent & 0xFFFFFF;
        boolean locked = f.lockedShipId != 0;
        float gAz = d.az(), gEl = d.el();
        if (locked) {
            double[] a = aim(f.lockRelX, f.lockRelY, f.lockRelZ);
            gAz = (float) a[0];
            gEl = (float) a[1];
        }
        float half = beamHalf(f);
        List<FcSignalModel.Echo> echoes = echoes(f, sf);
        boolean jammed = f.jamHint || (sf != null && sf.jammed);
        float floor = FcSignalModel.noiseFloor(jammed, f.burnThrough, sf != null && sf.raining, sf != null && sf.thunderNoise);
        double rangeMax = rangeScale(f, sf, d);
        long frame = nowMs / AScopePainter.TRACE_SPACING_MS;
        // 每 km 刻度
        for (int km = 1; km * 1000.0 < rangeMax; km++) {
            int gx = x0 + (int) Math.round(km * 1000.0 / rangeMax * (pw - 1));
            for (int y = yTop; y <= yBot; y += 3) c.blend(gx, y, PpiPalette.a(0x44, pal.grid));
        }
        float[] amp = FcSignalModel.trace(echoes, sf == null ? null : sf.clutter, sf == null ? 1 : sf.radius, gAz, gEl, half, rangeMax, pw);
        int base = yBot - 2, ampPx = Math.max(3, ph - 4);
        int prev = -1;
        for (int i = 0; i < pw; i++) {
            float a = Math.min(1f, amp[i] + FcSignalModel.noise(frame * 13 + 1, i, 0) * floor);
            int yy = base - Math.round(a * ampPx);
            if (prev >= 0) c.blendLine(x0 + i - 1, prev, x0 + i, yy, 0xEE000000 | rgb);
            prev = yy;
        }
        if (d.gateM() > 0f && rangeMax > 0) {
            float gh = gateHalfPx(rangeMax, pw);
            int gc0 = x0 + Math.round((float) (d.gateM() / rangeMax) * (pw - 1));
            int lo = Math.max(x0, Math.round(gc0 - gh)), hi = Math.min(x1, Math.round(gc0 + gh));
            int ga = d.inGate() && (nowMs / 250) % 2 == 0 ? 0xFF : 0xCC;
            int notch = PpiPalette.a(ga, pal.select);
            for (int x = lo; x <= hi; x++) c.blend(x, base + 1, notch);
            c.vLine(lo, base - 3, base + 1, notch);
            c.vLine(hi, base - 3, base + 1, notch);
            for (int y = yTop; y < base - 3; y += 2) c.blend(gc0, y, PpiPalette.a(0x66, pal.select));
        }
        PpiText.draw(c, locked ? "FC RNG TRK" : "FC RNG", x0, m, pal.text);
        String g = Math.round(d.gateM()) + "M";
        PpiText.draw(c, g, x1 - PpiText.measure(g), m, pal.muted);
        String rs = Math.round(rangeMax / 100.0) / 10.0 + "KM";
        PpiText.drawTiny(c, "0", x0, yBot + 3, pal.muted);
        PpiText.drawTiny(c, rs, x1 - PpiText.measure(rs), yBot + 3, pal.muted);
        if (d.inGate()) PpiText.drawTiny(c, "IN GATE", (x0 + x1) / 2 - 14, yBot + 3, pal.text);
        else if (jammed) PpiText.drawTiny(c, f.burnThrough ? "B/T" : "JAM", (x0 + x1) / 2 - 6, yBot + 3, pal.warn);
    }

    /** 火控碟 −3 dB 半宽（°）：内核 {@code RadarAperture.halfDeg} 是覆盖半角（≈ 第一零点），取一半；画面夹 1.5..6。 */
    public static float beamHalf(SensorFeedCache.TrackingFeed f) {
        float lam = f.freqGHz > 0.1f ? 0.3f / f.freqGHz : 0.0316f;
        float h = RadarAperture.halfDeg(f.band, Math.max(1, f.apW) * Math.max(1, f.apH), lam, false);
        return Math.max(1.5f, Math.min(6f, h * 0.5f));
    }

    /**
     * 回波源：火控锁定的目标（以火控自己的跟踪为准，先放，SNR 按跟踪质量 6..16）+ 本台核心搜索馈送的内核目标（spans；
     * 其 {@code snr} 是归一化 0.05..1，这里用 {@code peakPower} = 线性信噪比（夹 64），没过检测再减半；没进 spans 的扫描结果按 SNR 4 估）
     * + 火控队列目标（相对火控，SNR 估 6）。同一船只取一次。搜索雷达和火控同船、相距 ≤ 48 格，km 级距离下视差忽略。
     * <p>10-31 修（用户：搜索能锁、FC 屏一片黑）：原来先放 spans 且直接拿归一化 snr 当线性信噪比（幅度只剩 0.01..0.2），
     * 锁定船在 spans 里时又因"同船只取一次"把火控那条强回波丢了。
     */
    public static List<FcSignalModel.Echo> echoes(SensorFeedCache.TrackingFeed f, SensorFeedCache.SearchFeed sf) {
        List<FcSignalModel.Echo> out = new ArrayList<>();
        java.util.HashSet<Long> seen = new java.util.HashSet<>();
        if (f.lockedShipId != 0 && seen.add(f.lockedShipId)) {
            double[] a = aim(f.lockRelX, f.lockRelY, f.lockRelZ);
            out.add(new FcSignalModel.Echo(a[0], a[1], Math.max(1.0, f.distance), Math.max(6f, 16f * f.trackQuality)));
        }
        if (sf != null && sf.radarWorldPos != null) {
            double ox = sf.radarWorldPos.x, oy = sf.radarWorldPos.y, oz = sf.radarWorldPos.z;
            if (sf.spans != null) {
                for (RadarSpan s : sf.spans) {
                    if (s == null || !seen.add(s.shipId)) continue;
                    double[] a = aim(s.cx - ox, s.cy - oy, s.cz - oz);
                    float lin = AScopePainter.spanSnr(s);
                    out.add(new FcSignalModel.Echo(a[0], a[1], s.distance(ox, oy, oz), s.pdPass ? lin : lin * 0.5f));
                }
            }
            if (sf.results != null) {
                for (ShipScanResult r : sf.results) {
                    if (r == null || r.center == null || !seen.add(r.shipId)) continue;
                    double dx = r.center.x - ox, dy = r.center.y - oy, dz = r.center.z - oz;
                    double[] a = aim(dx, dy, dz);
                    out.add(new FcSignalModel.Echo(a[0], a[1], Math.sqrt(dx * dx + dy * dy + dz * dz), 4f));
                }
            }
        }
        if (f.queueContacts != null) {
            for (FcrSaContact k : f.queueContacts) {
                if (!seen.add(k.id)) continue;
                double[] a = aim(k.relX, k.relY, k.relZ);
                out.add(new FcSignalModel.Echo(a[0], a[1], Math.sqrt(k.relX * k.relX + k.relY * k.relY + k.relZ * k.relZ), 6f));
            }
        }
        return out;
    }

    /** A 显量程：门（或锁定斜距）的 1.6 倍，至少 2 km，不超过搜索量程（有的话至少门 × 1.2）。 */
    public static double rangeScale(SensorFeedCache.TrackingFeed f, SensorFeedCache.SearchFeed sf, ConsoleFcDisplayCache.FcDisplay d) {
        double g = Math.max(d.gateM(), f.lockedShipId != 0 ? f.distance : 0);
        double r = Math.max(2000.0, g * 1.6);
        if (sf != null && sf.radius > 0) r = Math.max(Math.min(r, sf.radius), g * 1.2);
        return r;
    }

    /** 距离门缺口半宽（px）：一个距离单元（{@link FcSignalModel#rangeCell}），至少 1.5 px。 */
    static float gateHalfPx(double rangeMax, int pw) {
        return Math.max(1.5f, (float) (FcSignalModel.rangeCell(rangeMax) / rangeMax * (pw - 1)));
    }

    static float azOf(int x, float center, int x0, int pw) {
        return center - HALF_AZ + (x - x0) / (float) Math.max(1, pw - 1) * 2f * HALF_AZ;
    }

    static float elOf(int y, int yTop, int ph) {
        return EL_MIN + (yTop + ph - y) / (float) Math.max(1, ph) * (EL_MAX - EL_MIN);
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
