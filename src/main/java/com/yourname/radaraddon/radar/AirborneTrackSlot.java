package com.yourname.radaraddon.radar;

/** 机载雷达航迹档的一格（AR-1）。独立顶层类：BE tick 里用，不得塞回 {@link AirborneTrackFile}。 */
public final class AirborneTrackSlot {
    public final long id;
    public final double x, y, z;
    /** 米/秒。 */
    public final double vx, vy, vz;
    /** 最近一次被波束照到的游戏 tick。 */
    public final long tick;
    public final boolean jammed;
    public final boolean friend;

    public AirborneTrackSlot(long id, double x, double y, double z, double vx, double vy, double vz,
                             long tick, boolean jammed, boolean friend) {
        this.id = id;
        this.x = x;
        this.y = y;
        this.z = z;
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        this.tick = tick;
        this.jammed = jammed;
        this.friend = friend;
    }
}
