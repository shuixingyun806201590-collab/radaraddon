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
    /** Receiver measurement uncertainty and actual S/(N+J) threshold margin. */
    public final float positionErrorMeters;
    public final float velocityErrorMps;
    public final double echoMargin;
    public final int targetDomain, sizeClass;

    public AirborneTrackSlot(long id, double x, double y, double z, double vx, double vy, double vz,
                             long tick, boolean jammed, boolean friend) {
        this(id, x, y, z, vx, vy, vz, tick, jammed, friend, tick, tick,
                jammed && !friend ? 0f : 1f, !jammed || friend,
                AirborneTrackQuality.DEFAULT_REVISIT_TICKS);
    }

    public AirborneTrackSlot(long id, double x, double y, double z, double vx, double vy, double vz,
                             long tick, boolean jammed, boolean friend, long lastReliableTick,
                             long observedTick, float quality, boolean hasReliable, int revisitTicks) {
        this(id, x, y, z, vx, vy, vz, tick, jammed, friend, lastReliableTick, observedTick,
                quality, hasReliable, revisitTicks,
                -Math.log(Math.max(1e-6, 1.0 - AirborneTrackQuality.clamp(quality))), 0f, 0f);
    }

    public AirborneTrackSlot(long id, double x, double y, double z, double vx, double vy, double vz,
                             long tick, boolean jammed, boolean friend, long lastReliableTick,
                             long observedTick, float quality, boolean hasReliable, int revisitTicks,
                             double echoMargin, float positionErrorMeters, float velocityErrorMps) {
        this(id, x, y, z, vx, vy, vz, tick, jammed, friend, lastReliableTick, observedTick, quality,
                hasReliable, revisitTicks, echoMargin, positionErrorMeters, velocityErrorMps, 0, 0);
    }

    public AirborneTrackSlot(long id, double x, double y, double z, double vx, double vy, double vz,
                             long tick, boolean jammed, boolean friend, long lastReliableTick,
                             long observedTick, float quality, boolean hasReliable, int revisitTicks,
                             double echoMargin, float positionErrorMeters, float velocityErrorMps,
                             int targetDomain, int sizeClass) {
        this.targetDomain = targetDomain >= 1 && targetDomain <= 2 ? targetDomain : 0;
        this.sizeClass = sizeClass >= 1 && sizeClass <= 3 ? sizeClass : 0;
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
        this.echoMargin = Double.isFinite(echoMargin) ? Math.max(0, Math.min(1e6, echoMargin)) : 0;
        this.positionErrorMeters = AirborneCaptureState.positionError(positionErrorMeters);
        this.velocityErrorMps = AirborneCaptureState.velocityError(velocityErrorMps);
    }
}
