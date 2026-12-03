package com.yourname.radaraddon.radar;

/** 机载雷达航迹档的一格（AR-1）。独立顶层类：BE tick 里用，不得塞回 {@link AirborneTrackFile}。 */
public final class AirborneTrackSlot {
    public final long id;
    public final double x, y, z;
    /** 米/秒。 */
    public final double vx, vy, vz;
    /** The estimate's anchor tick; weak corrections do not renew lastReliableTick. */
    public final long tick;
    public final boolean jammed;
    public final boolean friend;
    /** Last reliable sample, or the first tentative sample if never confirmed. */
    public final long lastReliableTick;
    /** Last usable observation; jam-only updates leave this unchanged. */
    public final long observedTick;
    public final float quality;
    public final boolean hasReliable;
    public final int revisitTicks;

    public AirborneTrackSlot(long id, double x, double y, double z, double vx, double vy, double vz,
                             long tick, boolean jammed, boolean friend) {
        this(id, x, y, z, vx, vy, vz, tick, jammed, friend, tick, tick,
                jammed && !friend ? 0f : 1f, !jammed || friend,
                AirborneTrackQuality.DEFAULT_REVISIT_TICKS);
    }

    public AirborneTrackSlot(long id, double x, double y, double z, double vx, double vy, double vz,
                             long tick, boolean jammed, boolean friend, long lastReliableTick,
                             long observedTick, float quality, boolean hasReliable, int revisitTicks) {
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
        this.lastReliableTick = lastReliableTick;
        this.observedTick = observedTick;
        this.quality = AirborneTrackQuality.clamp(quality);
        this.hasReliable = hasReliable;
        this.revisitTicks = Math.max(1, Math.min(120, revisitTicks));
    }
}
