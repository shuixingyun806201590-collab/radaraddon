package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.sensor.ClutterSample;
import java.util.List;

/**
 * 火控画面的波形模拟（PL-008 FC-3）：把雷达内核已经算好的东西（{@code RadarSpan.snr}、{@code ClutterSample}、干扰 / 雨 / 雷暴标志）
 * 按"真实接收机看到的样子"摊开——波束方向图（主瓣 cos² + 旁瓣）、脉冲宽度、地杂波在低仰角、接收机噪声底与干扰抬底。
 * 不产生新目标、不改探测结论：幅度只来自内核 SNR，只决定画面上的亮度和形状。纯函数，零 Minecraft 类型（给测试）。
 * 角制同 PPI（0 东 / 90 南）。
 */
public final class FcSignalModel {

    /** 旁瓣峰值（相对主瓣，约 −13 dB） */
    public static final float SIDELOBE = 0.05f;
    /** 旁瓣画到第几个零点（主瓣半宽的倍数） */
    public static final float SIDELOBE_SPAN = 8f;
    /** 杂波格功率 → 屏幕幅度 */
    public static final float CLUTTER_GAIN = 0.4f;
    /** 地杂波主要落在 0° 仰角附近 */
    public static final float CLUTTER_EL = 0f;
    /** 噪声底：平静 / 雨 / 雷暴 / 被干扰 */
    public static final float NOISE_CALM = 0.05f, NOISE_RAIN = 0.05f, NOISE_THUNDER = 0.08f, NOISE_JAM = 0.30f;

    /** 一个回波源。az / el 度（PPI 角），range m，snr 来自内核（无 = 估 4，即中等亮度）。 */
    public record Echo(double az, double el, double range, float snr) {}

    private FcSignalModel() {}

    /**
     * 单向波束增益（功率，0..1）：{@code off} 偏轴角，{@code half} = HPBW/2。主瓣 cos²(πu/4)（u = off/half：u=1 → −3 dB，u=2 第一零点），
     * 零点外旁瓣 {@link #SIDELOBE}·sin²(πu/2)/(u−1)，{@link #SIDELOBE_SPAN} 之外 0。
     */
    public static float beam(double off, float half) {
        double u = Math.abs(off) / Math.max(0.1f, half);
        if (u < 2.0) {
            double c = Math.cos(Math.PI * u / 4.0);
            return (float) (c * c);
        }
        if (u >= SIDELOBE_SPAN) return 0f;
        double s = Math.sin(Math.PI * u / 2.0);
        return (float) (SIDELOBE * s * s / (u - 1.0));
    }

    /** 内核 SNR → 屏幕幅度 0..1（和 A 显同一条曲线：snr/(snr+4)）。 */
    public static float amplitude(float snr) {
        if (!(snr > 0f)) return 0f;
        return Math.min(1f, snr / (snr + 4f));
    }

    /** 二维波束（方位 × 仰角，乘积）。 */
    public static float beam2(double dAz, double dEl, float half) {
        return beam(norm(dAz), half) * beam(dEl, half);
    }

    /** 距离单元宽度（m）：量程 1.5%，至少 20 m（脉冲宽度）。 */
    public static double rangeCell(double rangeMax) {
        return Math.max(20.0, rangeMax * 0.015);
    }

    /**
     * 方位–仰角画面的一个像素的信号（不含噪声）：所有回波按波束图叠加（取幂和不取最大，旁瓣会互相抬底），
     * 再加地杂波在 0° 仰角附近的一条带（按该方位的杂波格最强值，仰角按波束图衰减）。
     */
    public static float raster(List<Echo> echoes, float[] clutterByAz, double az, double el, float half) {
        float s = 0f;
        for (Echo e : echoes) {
            float g = beam2(az - e.az(), el - e.el(), half);
            if (g > 0f) s += amplitude(e.snr()) * g;
        }
        if (clutterByAz != null && clutterByAz.length > 0) {
            int bin = azBin(az, clutterByAz.length);
            s += clutterByAz[bin] * CLUTTER_GAIN * beam(el - CLUTTER_EL, half);
        }
        return Math.min(1f, s);
    }

    /** 每个方位格的最强杂波（0..1）；量程外的距离格不算（{@code rangeMax} m，{@code radius} 为杂波格对应的雷达量程）。 */
    public static float[] clutterByAz(List<ClutterSample> clutter, int radius, double rangeMax) {
        float[] out = new float[ClutterSample.AZ_BINS];
        if (clutter == null) return out;
        for (ClutterSample cs : clutter) {
            double r0 = cs.rng() / (double) ClutterSample.RNG_BINS * Math.max(1, radius);
            if (r0 > rangeMax) continue;
            out[cs.az()] = Math.max(out[cs.az()], cs.pwr() / 255f);
        }
        return out;
    }

    /**
     * 沿当前指向（{@code az}, {@code el}）的距离扫迹（A 显条）：x = 0 → 0 m，x = cols−1 → {@code rangeMax}。
     * 主波 + 回波（幅度 × 二维波束增益，宽度 = 距离单元）+ 该方位的杂波格（按距离格摊开，仰角衰减）。不含噪声。
     */
    public static float[] trace(List<Echo> echoes, List<ClutterSample> clutter, int radius, double az, double el, float half,
                                double rangeMax, int cols) {
        int n = Math.max(1, cols);
        float[] amp = new float[n];
        double rm = Math.max(1.0, rangeMax);
        int bang = Math.max(2, n * 3 / 100);
        for (int x = 0; x < bang && x < n; x++) amp[x] = Math.max(amp[x], 1f - x / (float) bang * 0.85f);
        double cell = rangeCell(rm);
        for (Echo e : echoes) {
            if (e.range() > rm + cell) continue;
            float a = amplitude(e.snr()) * beam2(az - e.az(), el - e.el(), half);
            if (a <= 0.002f) continue;
            add(amp, (e.range() - cell * 0.5) / rm, (e.range() + cell * 0.5) / rm, a);
        }
        if (clutter != null) {
            float binDeg = 360f / ClutterSample.AZ_BINS;
            float ge = beam(el - CLUTTER_EL, half);
            for (ClutterSample cs : clutter) {
                double caz = (cs.az() + 0.5) * binDeg;
                float g = beam(Math.max(0.0, Math.abs(norm(caz - az)) - binDeg * 0.5), half) * ge;
                if (g <= 0.002f) continue;
                double r0 = cs.rng() / (double) ClutterSample.RNG_BINS * Math.max(1, radius);
                double r1 = (cs.rng() + 1) / (double) ClutterSample.RNG_BINS * Math.max(1, radius);
                add(amp, r0 / rm, r1 / rm, cs.pwr() / 255f * CLUTTER_GAIN * g);
            }
        }
        for (int x = 0; x < n; x++) amp[x] = Math.min(1f, amp[x]);
        return amp;
    }

    /** 噪声底系数：被干扰时抬到 {@link #NOISE_JAM}；烧穿时回落一半（目标能看见，底还是脏）。 */
    public static float noiseFloor(boolean jammed, boolean burnThrough, boolean raining, boolean thunder) {
        float k = NOISE_CALM;
        if (raining) k += NOISE_RAIN;
        if (thunder) k += NOISE_THUNDER;
        if (jammed) k = Math.max(k, burnThrough ? NOISE_JAM * 0.5f : NOISE_JAM);
        return k;
    }

    /** 确定性噪声样本 0..1（瑞利味：r²），种子 = 帧 × 位置。 */
    public static float noise(long seed, int x, int y) {
        long h = (seed + x * 0x9E3779B97F4A7C15L + y * 0xD1B54A32D192ED03L) * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 32;
        float r = ((h >>> 40) & 0xFFFF) / 65535f;
        return r * r;
    }

    private static void add(float[] amp, double r0, double r1, float a) {
        int n = amp.length;
        int x0 = (int) Math.round(Math.max(0.0, r0) * (n - 1));
        int x1 = (int) Math.round(Math.min(1.0, r1) * (n - 1));
        if (x1 < x0) return;
        for (int x = x0 - 1; x <= x1 + 1; x++) {
            if (x < 0 || x >= n) continue;
            float edge = x < x0 || x > x1 ? 0.5f : 1f;
            amp[x] += a * edge;
        }
    }

    public static int azBin(double az, int bins) {
        double a = az % 360.0;
        if (a < 0) a += 360.0;
        return Math.min(bins - 1, (int) (a / 360.0 * bins));
    }

    static double norm(double a) {
        a = a % 360.0;
        if (a > 180) a -= 360;
        if (a < -180) a += 360;
        return a;
    }
}
