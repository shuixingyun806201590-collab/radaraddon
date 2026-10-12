package com.yourname.radaraddon.guidance;

/**
 * 导引头万向节/视场快照。必须顶层类，禁止塞进 Screen / EventBus / tick 内部。
 */
public final class SeekerViewSnap {
    public final float gimbalAzDeg;
    public final float gimbalElDeg;
    public final float halfConeDeg;
    public final boolean inFov;

    public SeekerViewSnap(float gimbalAzDeg, float gimbalElDeg, float halfConeDeg, boolean inFov) {
        this.gimbalAzDeg = gimbalAzDeg;
        this.gimbalElDeg = gimbalElDeg;
        this.halfConeDeg = halfConeDeg;
        this.inFov = inFov;
    }
}
