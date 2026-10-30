package com.yourname.radaraddon.client.display;

/**
 * CRT 荧光余辉与"成像"参数（PL-008 A2 α 组；美术改选只换 {@link PpiPalette#AMBER} 里的数值）。
 * <ul>
 *   <li>余辉两段指数：{@code I(t) = a·e^(-t/τ1) + (1-a)·e^(-t/τ2)}，尾迹亮度 = {@code tailMax · I(t)}</li>
 *   <li>{@link #finish}：把画好的画布按强度重映射成单色荧光（底色 + 强度 × 荧光色），峰值封顶、
 *       高亮处向白偏 ≤ 25%、1 px 辉光（近档）、隔行压暗（扫描线）、左上柔光（玻璃，无白高光）</li>
 * </ul>
 * 只用于操作台 CRT；墙屏（{@link PpiPalette#GREEN}）不走这里，像素不变。
 */
public final class CrtPhosphor {

    /** 荧光主色 RGB */
    public final int phosphorRgb;
    /** 底色 RGB（不用纯黑） */
    public final int bgRgb;
    public final float a;
    /** 秒 */
    public final float tau1, tau2;
    /** 尾迹最大亮度 */
    public final float tailMax;
    /** 峰值封顶 */
    public final float peak;
    /** 扫描线：奇数行压暗比例 */
    public final float scanline;
    /** 玻璃反光强度 */
    public final float glass;
    /** 辉光半径（px）；0 = 不做 */
    public final int bloom;

    public CrtPhosphor(int phosphorRgb, int bgRgb, float a, float tau1, float tau2, float tailMax, float peak,
                       float scanline, float glass, int bloom) {
        this.phosphorRgb = phosphorRgb & 0xFFFFFF;
        this.bgRgb = bgRgb & 0xFFFFFF;
        this.a = a;
        this.tau1 = tau1;
        this.tau2 = tau2;
        this.tailMax = tailMax;
        this.peak = peak;
        this.scanline = scanline;
        this.glass = glass;
        this.bloom = bloom;
    }

    /** 余辉 I(t)，t 秒（负数按 0）；I(0) = 1，单调减。 */
    public float persist(double ageSec) {
        double t = Math.max(0.0, ageSec);
        return (float) (a * Math.exp(-t / tau1) + (1.0 - a) * Math.exp(-t / tau2));
    }

    /** 衰减到 frac（0..1）所需秒数（二分，精度 ~1 ms）。 */
    public double ageAt(double frac) {
        double lo = 0.0, hi = 120.0;
        for (int i = 0; i < 40; i++) {
            double m = (lo + hi) * 0.5;
            if (persist(m) > frac) lo = m;
            else hi = m;
        }
        return lo;
    }

    /** 尾迹亮度 tailMax·I(t)，换成 0..255 alpha。 */
    public int tailAlpha(double ageSec) {
        return Math.max(0, Math.min(255, Math.round(255f * tailMax * persist(ageSec))));
    }

    /** 亮度/增益旋钮 → 画面整体系数（A2："peak 与 tailMax 同乘 0.4–1.0"）。b ∈ [0,1]。 */
    public static float level(float b) {
        float v = Float.isFinite(b) ? Math.max(0f, Math.min(1f, b)) : 0f;
        return 0.4f + 0.6f * v;
    }

    // ------------------------------------------------------------------ 成像

    private static float[] scratchI = new float[0];
    private static float[] scratchG = new float[0];
    private static float[] scratchT = new float[0];

    /**
     * 把画布重映射成单色荧光屏。画布上任何颜色只按"比底色亮多少"（最大通道）取强度；
     * 只在渲染线程调用（复用静态缓冲）。
     *
     * @param level {@link #level} 的结果
     * @param lod   LOW 不做辉光与玻璃，MED 不做辉光
     */
    public void finish(PixelCanvas c, float level, PpiDetail lod) {
        int w = c.width, h = c.height, n = w * h;
        if (scratchI.length < n) {
            scratchI = new float[n];
            scratchG = new float[n];
            scratchT = new float[n];
        }
        float[] in = scratchI;
        // 强度只取决于最大通道 0..255 → 查表
        int bgMax = Math.max((bgRgb >> 16) & 255, Math.max((bgRgb >> 8) & 255, bgRgb & 255));
        float span = Math.max(1f, 255f - bgMax);
        float gain = peak * Math.max(0f, level);
        float[] lut = new float[256];
        for (int m = 0; m < 256; m++) {
            float v = (m - bgMax) / span;
            lut[m] = v <= 0f ? 0f : Math.min(peak, v * gain);
        }
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int p = c.get(x, y);
                int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
                in[row + x] = lut[r > g ? (r > b ? r : b) : (g > b ? g : b)];
            }
        }
        boolean glow = bloom > 0 && lod == PpiDetail.HIGH;
        if (glow) boxBlur(in, scratchT, scratchG, w, h, bloom);
        float br = (bgRgb >> 16) & 255, bg = (bgRgb >> 8) & 255, bb = bgRgb & 255;
        float pr = (phosphorRgb >> 16) & 255, pg = (phosphorRgb >> 8) & 255, pb = phosphorRgb & 255;
        float wr = 255f - pr, wg = 255f - pg, wb = 255f - pb;
        // 玻璃：左上柔光，只在它的外接方框里算
        boolean doGlass = glass > 0f && lod != PpiDetail.LOW;
        float half = Math.min(w, h) * 0.5f;
        float gx = w * 0.5f - half * 0.45f, gy = h * 0.5f - half * 0.5f, gr = half * 0.6f;
        int gx0 = doGlass ? Math.max(0, (int) (gx - gr)) : 0, gx1 = doGlass ? Math.min(w - 1, (int) (gx + gr) + 1) : -1;
        int gy0 = doGlass ? Math.max(0, (int) (gy - gr)) : 0, gy1 = doGlass ? Math.min(h - 1, (int) (gy + gr) + 1) : -1;
        float invGr = 1f / Math.max(1f, gr), gk = glass * 255f;
        float[] glowBuf = scratchG;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            float sl = (y & 1) == 1 ? 1f - scanline : 1f;
            boolean glassRow = y >= gy0 && y <= gy1;
            for (int x = 0; x < w; x++) {
                float v = in[row + x];
                float e = glow ? v + glowBuf[row + x] * 0.5f : v;
                float hot = v > 0.75f ? (v - 0.75f) * 0.25f : 0f;
                float r = (br + e * pr + hot * wr) * sl;
                float g = (bg + e * pg + hot * wg) * sl;
                float b = (bb + e * pb + hot * wb) * sl;
                if (glassRow && x >= gx0 && x <= gx1) {
                    float dx = x - gx, dy = y - gy;
                    float d2 = (dx * dx + dy * dy) * invGr * invGr;
                    if (d2 < 1f) {
                        float d = (float) Math.sqrt(d2);
                        float k = (1f - d) * (1f - d) * gk;
                        r += k;
                        g += k;
                        b += k;
                    }
                }
                c.set(x, y, 0xFF000000 | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b));
            }
        }
    }

    private static int clamp255(float v) {
        return v <= 0f ? 0 : (v >= 255f ? 255 : (int) v);
    }

    /** 盒式模糊（可分离，半径 r，滑动和，边缘按夹边取样），结果写 out。 */
    private static void boxBlur(float[] src, float[] tmp, float[] out, int w, int h, int r) {
        float inv = 1f / (2 * r + 1);
        for (int y = 0; y < h; y++) {
            int row = y * w;
            float s = 0f;
            for (int k = -r; k <= r; k++) s += src[row + Math.max(0, Math.min(w - 1, k))];
            for (int x = 0; x < w; x++) {
                tmp[row + x] = s * inv;
                s += src[row + Math.min(w - 1, x + r + 1)] - src[row + Math.max(0, x - r)];
            }
        }
        for (int x = 0; x < w; x++) {
            float s = 0f;
            for (int k = -r; k <= r; k++) s += tmp[Math.max(0, Math.min(h - 1, k)) * w + x];
            for (int y = 0; y < h; y++) {
                out[y * w + x] = s * inv;
                s += tmp[Math.min(h - 1, y + r + 1) * w + x] - tmp[Math.max(0, y - r) * w + x];
            }
        }
    }
}
