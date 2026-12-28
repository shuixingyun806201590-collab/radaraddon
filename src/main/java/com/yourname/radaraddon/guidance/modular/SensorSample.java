package com.yourname.radaraddon.guidance.modular;

/**
 * 零堆分配统一传感器采样输出载体。
 * 供雷达、红外与光学解析导引头复用，避免每 tick 创建临时结果对象。
 */
public final class SensorSample {

    public static final int FLAG_NONE = 0;
    public static final int FLAG_NOTCHED = 1 << 0;
    public static final int FLAG_FLARE_SUSPECT = 1 << 1;
    public static final int FLAG_SMOKE_LOW_T = 1 << 2;
    public static final int FLAG_ECM_NOISE = 1 << 3;
    public static final int FLAG_LOS_BLOCKED = 1 << 4;

    public boolean valid;
    public double aimX;
    public double aimY;
    public double aimZ;
    public float confidence;
    public float angErr;
    public int flags;

    public SensorSample() {}

    public void reset() {
        this.valid = false;
        this.aimX = 0.0;
        this.aimY = 0.0;
        this.aimZ = 0.0;
        this.confidence = 0.0f;
        this.angErr = 0.0f;
        this.flags = FLAG_NONE;
    }

    public void set(double x, double y, double z, float confidence, float angErr, int flags) {
        this.valid = true;
        this.aimX = x;
        this.aimY = y;
        this.aimZ = z;
        this.confidence = Math.max(0.0f, Math.min(1.0f, confidence));
        this.angErr = Math.max(0.0f, angErr);
        this.flags = flags;
    }

    public boolean hasFlag(int bit) {
        return (this.flags & bit) != 0;
    }
}
