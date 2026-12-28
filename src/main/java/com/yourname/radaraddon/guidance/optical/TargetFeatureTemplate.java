package com.yourname.radaraddon.guidance.optical;

/**
 * 锁定时保存的超小标量特征模板（零集合、零数组，单弹常驻 ~64 字节）。
 * 用于解析分离后进行跨帧形态相似度与加速度/降温斜率判定，识别点状热诱。
 */
public final class TargetFeatureTemplate {

    public boolean valid;
    public float projWidth;
    public float projHeight;
    public float aspectRatio;
    public float peakToTotal;
    public float contrast;
    public double velX;
    public double velY;
    public double velZ;
    public double apparentEnergy;
    public long lastTick;

    public TargetFeatureTemplate() {}

    public void reset() {
        this.valid = false;
        this.projWidth = 0.0f;
        this.projHeight = 0.0f;
        this.aspectRatio = 1.0f;
        this.peakToTotal = 0.5f;
        this.contrast = 1.0f;
        this.velX = 0.0;
        this.velY = 0.0;
        this.velZ = 0.0;
        this.apparentEnergy = 0.0;
        this.lastTick = Long.MIN_VALUE;
    }

    public void capture(float w, float h, float peakToTotal, float contrast,
                        double vx, double vy, double vz, double energy, long tick) {
        this.valid = true;
        this.projWidth = Math.max(0.25f, w);
        this.projHeight = Math.max(0.25f, h);
        this.aspectRatio = Math.max(this.projWidth, this.projHeight) / Math.max(0.25f, Math.min(this.projWidth, this.projHeight));
        this.peakToTotal = peakToTotal;
        this.contrast = contrast;
        this.velX = vx;
        this.velY = vy;
        this.velZ = vz;
        this.apparentEnergy = energy;
        this.lastTick = tick;
    }

    /**
     * 评估候选对象与已锁参考模板的匹配得分 [0, 1]。
     * 点状热诱典型特征：投影尺寸显著缩小、peakToTotal 偏高、且相对载具存在突兀减速度或下坠。
     */
    public float matchScore(float candW, float candH, float candPeakToTotal,
                            double candVx, double candVy, double candVz, double candEnergy) {
        if (!valid) {
            return 1.0f;
        }
        float sizeRatio = Math.min(candW * candH, projWidth * projHeight)
                / Math.max(0.0625f, Math.max(candW * candH, projWidth * projHeight));
        float candAspect = Math.max(candW, candH) / Math.max(0.25f, Math.min(candW, candH));
        float aspectDiff = Math.abs(candAspect - aspectRatio) / Math.max(1.0f, aspectRatio);
        float peakDiff = Math.abs(candPeakToTotal - peakToTotal);

        double dv = Math.sqrt(
                (candVx - velX) * (candVx - velX)
                        + (candVy - velY) * (candVy - velY)
                        + (candVz - velZ) * (candVz - velZ));
        float kinScore = (float) Math.exp(-dv * 0.85);
        float shapeScore = Math.max(0.0f, sizeRatio * (1.0f - 0.35f * aspectDiff) * (1.0f - 0.55f * peakDiff));

        // 能量异常暴涨（典型热诱 750k 点源）时施加额外惩罚
        float energyPenalty = (apparentEnergy > 1.0 && candEnergy > apparentEnergy * 1.45 && candPeakToTotal > 0.72f)
                ? 0.45f : 1.0f;
        return Math.max(0.0f, Math.min(1.0f, (0.58f * shapeScore + 0.42f * kinScore) * energyPenalty));
    }

    /** 判定候选对象是否为疑似热诱（点状高集中度 + 速度/形态偏离）。 */
    public boolean isFlareSuspect(float candW, float candH, float candPeakToTotal,
                                  double candVx, double candVy, double candVz, double candEnergy) {
        if (!valid) {
            return false;
        }
        float score = matchScore(candW, candH, candPeakToTotal, candVx, candVy, candVz, candEnergy);
        boolean compactPoint = (candW * candH) <= 1.5f && candPeakToTotal >= 0.72f;
        return compactPoint && score < 0.55f;
    }
}
