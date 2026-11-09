package com.yourname.radaraddon.company.strike;

/**
 * 照片索引 → ARGB（客户端贴图与离线预览共用）：0–11 棕褐灰阶 + 胶片颗粒 + 暗角；12 印白；13–15 红粉笔。
 */
public final class StrikePhotoPalette {

    private StrikePhotoPalette() {}

    private static final int[] CHALK = {0xFFB4584C, 0xFFC63C2F, 0xFFDA4632};

    public static int argb(int index, int x, int y, int size, long seed) {
        int v = index & 0x0F;
        double grain = (StrikePhotoRenderer.hash01(x, y, seed ^ 0x6A11L) - 0.5) * 2.0;
        if (v >= StrikePhotoRenderer.CHALK_LIGHT) {
            int c = CHALK[v - StrikePhotoRenderer.CHALK_LIGHT];
            return shade(c, 1.0 + grain * 0.06);
        }
        double cx = (x + 0.5) / size - 0.5, cy = (y + 0.5) / size - 0.5;
        double d = Math.sqrt(cx * cx + cy * cy) / 0.7071;                  // 0 中心 → 1 角
        double vig = 1.0 - 0.42 * Math.pow(Math.max(0, d - 0.35) / 0.65, 1.6);
        if (v == StrikePhotoRenderer.INK) {
            return shade(0xFFEFE6D2, (0.97 + grain * 0.03) * (0.85 + 0.15 * vig));
        }
        double l = v / (double) (StrikePhotoRenderer.GRAY_LEVELS - 1);
        l = l + grain * 0.045;
        l = Math.max(0, Math.min(1, l)) * vig;
        double r = 0.05 + 0.93 * l, g = 0.04 + 0.84 * Math.pow(l, 1.04), b = 0.03 + 0.66 * Math.pow(l, 1.10);
        return 0xFF000000 | (ch(r) << 16) | (ch(g) << 8) | ch(b);
    }

    private static int shade(int c, double k) {
        int r = (int) Math.min(255, ((c >> 16) & 255) * k), g = (int) Math.min(255, ((c >> 8) & 255) * k),
                b = (int) Math.min(255, (c & 255) * k);
        return 0xFF000000 | (Math.max(0, r) << 16) | (Math.max(0, g) << 8) | Math.max(0, b);
    }

    private static int ch(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v * 255)));
    }
}
