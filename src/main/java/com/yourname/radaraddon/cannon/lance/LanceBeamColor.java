package com.yourname.radaraddon.cannon.lance;

/**
 * 光束颜色渐变（用户 11-06）：伤害阶段仍按 {@link LanceTuning#stageAt} 跳档，只有颜色连续变化。
 * 每个阶段前段保持本色，最后 {@link #BLEND_FRACTION} 段平滑过渡到下一阶段颜色，到阶段边界时正好是下一色，
 * 所以颜色既连续、又和“当前是哪一档”对得上（变色 = 马上升档的预告）。淡蓝（过载）不再变。
 * 散热节越多阶段越长，过渡段按同比例拉长。纯 Java。
 */
public final class LanceBeamColor {
    /** 每个阶段末尾用于过渡的比例（1 节散热时 4 s 阶段 → 最后 1.6 s 渐变）。 */
    public static final double BLEND_FRACTION = 0.4;

    private LanceBeamColor() {}

    /**
     * @param fireTicks  出束后的 tick 数（客户端估计值，可带小数）
     * @param stageIndex 包里同步的当前阶段（1..4）；估计值会被夹进这一档的时间窗，不会和服务器的档位矛盾
     * @param radiators  散热节数（包里同步）
     * @return {外壳色, 内芯色}，0xRRGGBB
     */
    public static int[] colors(double fireTicks, int stageIndex, int radiators) {
        int s = Math.max(1, Math.min(4, stageIndex));
        LanceStage cur = LanceStage.of(s);
        if (s >= 4) return new int[]{cur.shell, cur.core};
        double start = LanceTuning.stageStart(s, radiators);
        double end = LanceTuning.stageStart(s + 1, radiators);
        double t = Math.max(start, Math.min(end, Double.isFinite(fireTicks) ? fireTicks : start));
        double blendStart = end - (end - start) * BLEND_FRACTION;
        double f = t <= blendStart ? 0.0 : (t - blendStart) / Math.max(1e-9, end - blendStart);
        f = f * f * (3 - 2 * f); // smoothstep：进出都平滑
        LanceStage next = LanceStage.of(s + 1);
        return new int[]{mix(cur.shell, next.shell, f), mix(cur.core, next.core, f)};
    }

    public static int mix(int a, int b, double f) {
        f = Math.max(0.0, Math.min(1.0, f));
        int r = (int) Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * f);
        int g = (int) Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * f);
        int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * f);
        return (r << 16) | (g << 8) | bl;
    }
}
