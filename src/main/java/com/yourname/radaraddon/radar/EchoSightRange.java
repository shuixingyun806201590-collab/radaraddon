package com.yourname.radaraddon.radar;

/**
 * 回波图上的发现距离。参考机载雷达：49 格口径，波束正中，晴天，无干扰。
 * 功率和增益与搜索雷达同一套口径公式；常数单独写在这里，不进封存的内核类。
 */
public final class EchoSightRange {
    public static final int REF_BLOCKS = 49;
    private static final double REF_SCALE = 4.0e10;
    private static final double THRESH = 0.85;
    private static final double[] GHZ = {1.3, 3.0, 6.0, 9.5, 15.0};
    private static final double PEAK;
    private static final double GAIN;

    static {
        double a = REF_BLOCKS;
        PEAK = Math.max(0.35, a / 81.0);
        GAIN = Math.min(42.0, Math.max(12.0, 18.0 + 10.0 * Math.log10(a / 9.0)));
    }

    private EchoSightRange() {}

    /** 该波段、该方位的回波，在参考雷达上大约多少格会被发现。0 表示没有回波。 */
    public static int meters(int band, float sigma) {
        if (!(sigma > 1.0e-6f) || band < 0 || band >= GHZ.length) return 0;
        double lam = 0.299792458 / GHZ[band];
        double r = Math.pow(REF_SCALE * PEAK * GAIN * GAIN * lam * lam * sigma / THRESH, 0.25);
        if (!(r >= 1.0) || Double.isNaN(r)) return 0;
        int m = (int) Math.round(r);
        if (m > 40) m = ((m + 5) / 10) * 10;
        if (m > 65535) m = 65535;
        return m;
    }
}
