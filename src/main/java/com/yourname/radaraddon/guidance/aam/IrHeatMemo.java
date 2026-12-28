package com.yourname.radaraddon.guidance.aam;

/** 每船红外热缓存。独立顶层类，禁止塞进 EventBus / tick 内部类。 */
public final class IrHeatMemo {

    public long at;
    public double raw;
    public double heat;
    public int scanned;
    public double thrustOffsetX;
    public double thrustOffsetY;
    public double thrustOffsetZ;
    public float hullWidth;
    public float hullHeight;

    public IrHeatMemo() {}
}
