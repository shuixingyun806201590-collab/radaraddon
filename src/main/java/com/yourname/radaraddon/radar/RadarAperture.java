package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import net.minecraft.util.Mth;

/**
 * 抛物面口径：探测距离按胶结构方块数对数插值；馈源 HPBW 对锅面张角的失配只影响波束，不改距离。
 */
public final class RadarAperture {

    public static final int A0 = 9;
    public static final int A_MAX = 192;
    public static final int FEED_MIN = 1;
    public static final int FEED_MAX = 8;
    /** A=9 时约 40° 半角（旧公式，halfDeg 已改走 λ/√A_eff） */
    public static final float HALF_K = 120f;
    public static final float REF_AREA = 81f;

    /** 1 块 → 500m，4 块 → 1km，9 块 → 1.5km；约 60 块到 9km。再大不再加距离。 */
    private static final double[] AREA_KNOT = {1, 9, 60};
    private static final double[] RANGE_KNOT = {500, 1500, 9000};

    private RadarAperture() {}

    public static int clampA(int a) {
        return Mth.clamp(a, 1, A_MAX);
    }

    public static int clampDim(int d) {
        return Mth.clamp(d, 1, 32);
    }

    public static double rangeFromArea(double area) {
        double a = Mth.clamp(area, 1.0, A_MAX);
        if (a <= AREA_KNOT[0]) return RANGE_KNOT[0];
        for (int i = 1; i < AREA_KNOT.length; i++) {
            if (a <= AREA_KNOT[i]) {
                double t = Math.log(a / AREA_KNOT[i - 1]) / Math.log(AREA_KNOT[i] / AREA_KNOT[i - 1]);
                return RANGE_KNOT[i - 1] * Math.pow(RANGE_KNOT[i] / RANGE_KNOT[i - 1], t);
            }
        }
        return RANGE_KNOT[RANGE_KNOT.length - 1];
    }

    public static double requiredIllumDeg(double dishMax, double feedAlong) {
        double d = Math.max(1.0, dishMax);
        double f = Math.max(0.75, feedAlong);
        return 2.0 * Math.toDegrees(Math.atan((d * 0.5) / f));
    }

    public static float illuminEfficiency(float feedHpbw, double requiredDeg) {
        double req = Math.max(12.0, requiredDeg);
        double h = Math.max(1.0, feedHpbw);
        double sigma = 0.35 * req;
        double eta = Math.exp(-0.5 * Math.pow((h - req) / sigma, 2.0));
        return (float) Mth.clamp(eta, 0.35, 1.0);
    }

    public static boolean spillover(float feedHpbw, double requiredDeg) {
        return feedHpbw > requiredDeg * 1.15;
    }

    public static double effectiveArea(int w, int h, float eta) {
        return effectiveAreaBlocks(Math.max(1, w) * Math.max(1, h), eta);
    }

    public static double effectiveAreaBlocks(int blocks, float eta) {
        double geom = clampA(blocks);
        return Mth.clamp(geom * Mth.clamp(eta, 0.35f, 1f), 1.0, A_MAX);
    }

    public static double detectRange(int w, int h, float eta, int displayCap) {
        return detectRangeBlocks(Math.max(1, w) * Math.max(1, h), displayCap);
    }

    public static double detectRangeBlocks(int blocks, int displayCap) {
        double r = rangeFromArea(clampA(blocks));
        int cap = displayCap > 0 ? displayCap : CombatRangeConfig.SEARCH_MAX;
        double hi = Math.min(CombatRangeConfig.SEARCH_MAX, cap);
        return Mth.clamp(r, CombatRangeConfig.SEARCH_MIN_EFFECTIVE, hi);
    }

    /** @deprecated 口径不再跟波段表；保留给旧调用，按块数当面积 */
    public static double range(RadarBand band, int aperture, int displayCap) {
        return detectRangeBlocks(clampA(aperture), displayCap);
    }

    public static float halfDeg(RadarBand band, int aperture) {
        return halfDeg(band, clampA(aperture), 1f, false);
    }

    public static float halfDeg(RadarBand band, double aEff, float lambdaM, boolean spill) {
        double a = Math.max(1.0, aEff);
        double lam = lambdaM > 1e-4 ? lambdaM : 0.10;
        float raw = (float) (40.0 * (lam / 0.10) / Math.sqrt(a / 9.0));
        raw *= bandMul(band);
        if (spill) raw *= 1.15f;
        return Mth.clamp(raw, 6f, 75f);
    }

    public static double peakPower(double aEff) {
        return Math.max(0.35, aEff / REF_AREA);
    }

    public static double gainDb(double aEff) {
        double g = 18.0 + 10.0 * Math.log10(Math.max(1.0, aEff) / 9.0);
        return Mth.clamp(g, 12.0, 42.0);
    }

    public static float bandMul(RadarBand band) {
        if (band == null) return 1f;
        return switch (band) {
            case L -> 1.25f;
            case S -> 1.0f;
            case C -> 0.9f;
            case X -> 0.75f;
            case KU -> 0.65f;
        };
    }
}
