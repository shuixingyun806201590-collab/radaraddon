package com.yourname.radaraddon.guidance.aam;

/**
 * 可叠加诱饵/干扰概率：递减叠加，饱和上限 &lt; 100%。
 * p = 1 - Π(1 - p_i * decay^(i-1))，再 clamp 到 MAX。
 */
public final class StackedSeduceChance {

    /** 单次叠加后总概率上限 */
    public static final double MAX_STACK = 0.82;
    /** 第 n 发诱饵相对基础概率的衰减 */
    public static final double DECAY = 0.55;

    private StackedSeduceChance() {}

    /**
     * @param basePerDecoy 单枚诱饵基础诱偏概率
     * @param count        视场内诱饵数量（热焰或箔条）
     */
    public static double stacked(double basePerDecoy, int count) {
        if (count <= 0 || basePerDecoy <= 0) return 0;
        double survive = 1.0;
        double weight = 1.0;
        int n = Math.min(count, 12);
        for (int i = 0; i < n; i++) {
            double pi = Math.min(0.95, basePerDecoy * weight);
            survive *= (1.0 - pi);
            weight *= DECAY;
        }
        return Math.min(MAX_STACK, 1.0 - survive);
    }

    /** ECM 与箔条/陷波再叠一层，仍受 MAX_STACK 限制 */
    public static double combine(double... parts) {
        double survive = 1.0;
        for (double p : parts) {
            if (p <= 0) continue;
            survive *= (1.0 - Math.min(0.95, p));
        }
        return Math.min(MAX_STACK, 1.0 - survive);
    }
}
