package com.yourname.radaraddon;

/**
 * 声学暴露快照。独立顶层类，避免专用服 Java 21 加载内部 record {@code $Entry} 失败。
 */
public final class AcousticExposure {

    public final float exposure;
    public final boolean active;
    public final float sizeMetric;
    public final long tick;

    public AcousticExposure(float exposure, boolean active, float sizeMetric, long tick) {
        this.exposure = exposure;
        this.active = active;
        this.sizeMetric = sizeMetric;
        this.tick = tick;
    }

    public float exposure() {
        return exposure;
    }

    public boolean active() {
        return active;
    }

    public float sizeMetric() {
        return sizeMetric;
    }

    public long tick() {
        return tick;
    }
}
