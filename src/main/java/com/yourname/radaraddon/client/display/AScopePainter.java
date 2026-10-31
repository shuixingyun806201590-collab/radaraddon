package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.sensor.ClutterSample;
import com.yourname.radaraddon.sensor.RadarSpan;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 操作台 CRT 的 A 显（幅度–距离，PL-008 D4，TK-007 §6）：取 {@code feed.spans}（无 span 的回波退回 {@code results}）
 * 与 {@code feed.clutter} 中落在波束方向 ±半波束内的回波，横轴距离、纵轴幅度；发射主波在 0 距离处；
 * 距离标线 {@code rng_mark} 画竖线。余辉：保留最近几条扫迹，旧的按 {@code tailMax·I(age)} 变暗。
 * 波束方向 = 方位标线（接了 {@code az_mark}）或天线当前指向。
 * 画面数据只来自 {@link SensorFeedCache}（TK-007 不变量 8）。
 */
public final class AScopePainter {

    /** 扫迹最小间隔（ms）：重画更快也不加新扫迹 */
    static final long TRACE_SPACING_MS = 80L;
    static final int MAX_TRACES = 12;
    private static final float MIN_BEAM_HALF = 2f;
    private static final float MAX_BEAM_HALF = 30f;

    private static final Map<BlockPos, Deque<AScopeTrace>> HISTORY = new ConcurrentHashMap<>();

    private AScopePainter() {}

    public static void forgetAll() {
        HISTORY.clear();
    }

    /** 波束半宽（°）：馈源 HPBW 的一半，夹在 2..30。 */
    public static float beamHalf(SensorFeedCache.SearchFeed f) {
        float h = f.feedHpbw * 0.5f;
        if (f.beamHalfDeg > 1f) h = Math.min(h, f.beamHalfDeg);
        return Math.max(MIN_BEAM_HALF, Math.min(MAX_BEAM_HALF, h));
    }

    /** 波束增益（余弦平方）：|dAz| ≥ half → 0。 */
    public static float beamGain(double dAzDeg, float half) {
        double d = Math.abs(dAzDeg);
        if (d >= half) return 0f;
        double c = Math.cos(d / half * Math.PI * 0.5);
        return (float) (c * c);
    }

    /**
     * 一条扫迹的幅度（不含噪声）：主波 + 目标 + 杂波。纯函数（给测试）。
     *
     * @param cols   像素列数（x = 0 → 距离 0，x = cols-1 → 量程）
     * @param beamAz 波束方位（PPI 数学角）
     */
    public static float[] echoes(SensorFeedCache.SearchFeed f, int cols, double beamAz, float half, boolean mti) {
        float[] amp = new float[Math.max(1, cols)];
        int n = amp.length;
        int radius = Math.max(1, f.radius);
        // 发射主波：前 3% 距离
        int bang = Math.max(2, n * 3 / 100);
        for (int x = 0; x < bang && x < n; x++) amp[x] = Math.max(amp[x], 1f - x / (float) bang * 0.85f);
        java.util.HashSet<Long> spanned = new java.util.HashSet<>();
        if (f.spans != null) {
            for (RadarSpan s : f.spans) {
                if (s == null) continue;
                spanned.add(s.shipId);
                double mid = (s.minAz + s.maxAz) * 0.5;
                if (s.maxAz < s.minAz) mid += 180.0;
                double dAz = Math.max(0.0, Math.abs(norm(mid - beamAz)) - Math.abs(norm(s.maxAz - s.minAz)) * 0.5);
                float g = beamGain(dAz, half);
                if (g <= 0f) continue;
                float lin = spanSnr(s); // span.snr 是归一化 0..1，按线性信噪比算幅度要用 peakPower（10-31）
                float a = lin / (lin + 4f);
                if (!s.pdPass) a *= 0.5f;
                a = Math.max(0.12f, Math.min(1f, a)) * g;
                pulse(amp, s.minRange / radius, s.maxRange / radius, a);
            }
        }
        if (f.results != null && f.radarWorldPos != null) {
            for (ShipScanResult r : f.results) {
                if (r == null || spanned.contains(r.shipId)) continue;
                double rx = r.center.x - f.radarWorldPos.x, rz = r.center.z - f.radarWorldPos.z;
                double rng = Math.hypot(rx, rz);
                if (rng > radius) continue;
                double az = Math.toDegrees(Math.atan2(rz, rx));
                float g = beamGain(norm(az - beamAz), half);
                if (g <= 0f) continue;
                float frac = (float) (rng / radius);
                pulse(amp, frac, frac, 0.5f * g);
            }
        }
        if (!mti && f.clutter != null) {
            float binDeg = 360f / ClutterSample.AZ_BINS;
            for (ClutterSample cs : f.clutter) {
                double az = (cs.az() + 0.5) * binDeg;
                float g = beamGain(Math.max(0.0, Math.abs(norm(az - beamAz)) - binDeg * 0.5), half);
                if (g <= 0f) continue;
                float r0 = cs.rng() / (float) ClutterSample.RNG_BINS;
                float r1 = (cs.rng() + 1) / (float) ClutterSample.RNG_BINS;
                pulse(amp, r0, r1, cs.pwr() / 255f * 0.6f * g);
            }
        }
        return amp;
    }

    /** 在 [r0,r1]（量程比例）上叠一个脉冲（两侧 2 px 斜边，宽度至少 3 px）。 */
    private static void pulse(float[] amp, float r0, float r1, float a) {
        int n = amp.length;
        int x0 = Math.round(Math.max(0f, Math.min(r0, r1)) * (n - 1));
        int x1 = Math.round(Math.min(1f, Math.max(r0, r1)) * (n - 1));
        if (x1 - x0 < 2) {
            int m = (x0 + x1) / 2;
            x0 = m - 1;
            x1 = m + 1;
        }
        for (int x = x0 - 2; x <= x1 + 2; x++) {
            if (x < 0 || x >= n) continue;
            float edge = x < x0 ? 1f - (x0 - x) / 3f : (x > x1 ? 1f - (x - x1) / 3f : 1f);
            amp[x] = Math.max(amp[x], a * edge);
        }
    }

    public static void paint(PixelCanvas c, SensorFeedCache.SearchFeed f, BlockPos key, CrtView v, long nowMs) {
        PpiPalette pal = v.palette();
        PpiText.begin(c);
        int w = c.width, h = c.height;
        c.clear(pal.bg);
        int m = Math.max(3, Math.min(w, h) / 16);
        int textH = PpiText.lineHeight() + 2;
        int x0 = m, x1 = w - m - 1;
        int yTop = m + textH, yBase = h - m - Math.max(4, h / 8);
        if (x1 - x0 < 8 || yBase - yTop < 8) return;
        c.fill(x0 - 1, yTop - 1, x1 + 2, yBase + 2, pal.diskEdge);

        String standby = standbyText(f);
        if (standby != null) {
            PpiText.drawCentered(c, standby, w / 2, (yTop + yBase) / 2 - 3, pal.text);
            return;
        }
        int radius = Math.max(1, f.radius);
        // 网格：距离 25/50/75%
        for (int pct = 25; pct < 100; pct += 25) {
            int gx = x0 + (x1 - x0) * pct / 100;
            for (int y = yTop; y <= yBase; y += 3) c.blend(gx, y, PpiPalette.a(0x66, pal.grid));
        }
        c.hLine(x0, x1, yBase + 1, PpiPalette.a(0xFF, pal.grid));

        int cols = x1 - x0 + 1;
        double beamAz = v.hasAzMark() ? v.azMark() : SearchPpiPainter.scanAngleOf(f);
        float half = beamHalf(f);
        BlockPos k = key != null ? key.immutable() : f.pos;
        Deque<AScopeTrace> hist = HISTORY.computeIfAbsent(k, kk -> new ArrayDeque<>());
        AScopeTrace last = hist.peekLast();
        if (last == null || last.amp.length != cols || nowMs - last.timeMs >= TRACE_SPACING_MS || nowMs < last.timeMs) {
            if (last != null && last.amp.length != cols) hist.clear();
            float[] amp = echoes(f, cols, beamAz, half, v.mti());
            addGrass(amp, f.jammed, k.hashCode() * 31L + nowMs / TRACE_SPACING_MS);
            hist.addLast(new AScopeTrace(amp, nowMs));
        }
        CrtPhosphor ph = pal.phosphor;
        double maxAge = ph != null ? ph.ageAt(0.05) : 1.0;
        while (hist.size() > MAX_TRACES || (!hist.isEmpty() && nowMs - hist.peekFirst().timeMs > maxAge * 1000.0)) {
            hist.removeFirst();
        }
        int ampPx = yBase - yTop;
        int rgb = pal.accent & 0xFFFFFF;
        AScopeTrace newest = hist.peekLast();
        for (AScopeTrace t : hist) {
            int alpha;
            if (t == newest) alpha = 0xFF;
            else if (ph != null) alpha = ph.tailAlpha((nowMs - t.timeMs) / 1000.0);
            else alpha = 0x40;
            if (alpha <= 2) continue;
            drawTrace(c, t.amp, x0, yBase, ampPx, (alpha << 24) | rgb);
        }
        // 距离标线
        if (v.hasRngMark()) {
            float rm = Math.max(0f, Math.min(1f, v.rngMark()));
            int mx = x0 + Math.round(rm * (cols - 1));
            BScopePainter.blendRect(c, mx, yTop, mx + 1, yBase + 1, PpiPalette.a(0xCC, pal.select));
            String lab = Math.round(rm * radius) + "M";
            int lx = Math.min(x1 - PpiText.measure(lab), mx + 2);
            PpiText.drawTiny(c, lab, lx, yTop + 1, pal.select);
        }
        // 刻度字与表头
        PpiText.drawTiny(c, "0", x0, yBase + 3, pal.muted);
        String rs = radius + "M";
        PpiText.drawTiny(c, rs, x1 - PpiText.measure(rs), yBase + 3, pal.muted);
        String head = String.format("A  AZ %03.0f  %s", wrap360(beamAz), v.hasAzMark() ? "MAN" : "ANT");
        PpiText.draw(c, head, x0, m, pal.text);
        if (f.jammed) {
            PpiText.draw(c, "JAM", x1 - PpiText.measure("JAM"), m, pal.warn);
        } else if (v.mti()) {
            PpiText.draw(c, "MTI", x1 - PpiText.measure("MTI"), m, pal.muted);
        }
    }

    private static void drawTrace(PixelCanvas c, float[] amp, int x0, int yBase, int ampPx, int argb) {
        int prev = yBase - Math.round(Math.min(1f, amp[0]) * ampPx);
        for (int i = 0; i < amp.length; i++) {
            int y = yBase - Math.round(Math.max(0f, Math.min(1f, amp[i])) * ampPx);
            int lo = Math.min(prev, y), hi = Math.max(prev, y);
            for (int yy = lo; yy <= hi; yy++) c.blend(x0 + i, yy, argb);
            prev = y;
        }
    }

    /** 基线"草"：确定性噪声（种子 = 源 × 扫迹序号），被干扰时 ×4。 */
    static void addGrass(float[] amp, boolean jammed, long seed) {
        float k = jammed ? 0.24f : 0.06f;
        for (int x = 0; x < amp.length; x++) {
            long hsh = (seed + x * 0x9E3779B97F4A7C15L) * 0xC2B2AE3D27D4EB4FL;
            hsh ^= hsh >>> 29;
            float r = ((hsh >>> 40) & 0xFFFF) / 65535f;
            amp[x] = Math.min(1f, amp[x] + r * r * k);
        }
    }

    static String standbyText(SensorFeedCache.SearchFeed f) {
        if (f == null) return "NO SIGNAL";
        if (f.coolingDown) return "COOL";
        if (f.warmingUp) return "WARM";
        if (!f.powered) return "OFF";
        if (!f.feedOk) return "NO FEED";
        return null;
    }

    static double norm(double a) {
        a %= 360.0;
        if (a > 180.0) a -= 360.0;
        if (a < -180.0) a += 360.0;
        return a;
    }

    static double wrap360(double a) {
        a %= 360.0;
        return a < 0 ? a + 360.0 : a;
    }

    /** 内核回波的线性信噪比：{@code peakPower}（= 线性 SNR，内核夹 0..64）；没有时由归一化 snr 估（×16）。 */
    public static float spanSnr(RadarSpan s) {
        float p = s.peakPower;
        return p > 0f && Float.isFinite(p) ? Math.min(64f, p) : Math.max(0f, s.snr) * 16f;
    }
}
