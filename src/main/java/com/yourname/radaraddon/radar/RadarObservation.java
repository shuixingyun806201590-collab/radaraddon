package com.yourname.radaraddon.radar;

/**
 * One receiver's immutable observation contract. Coordinates and velocity are estimates at
 * evaluationTick; measurementTick is freshness only, never a second extrapolation origin.
 * at()/memoryAt() retain the original measurement anchor and cannot renew its lifetime.
 */
public final class RadarObservation {
    public final long targetId, sourceKey, evaluationTick, measurementTick, reliableTick;
    public final double x, y, z, vx, vy, vz;
    public final int ageTicks, observationAgeTicks, revisitTicks;
    public final float sampleQuality, quality, positionErrorMeters, velocityErrorMps, echoMargin, captureProgress;
    public final byte captureState;
    public final boolean jammed, friend;

    private final AirborneTrackSlot anchor;
    private final boolean requested, confirmed, forcedMemory;
    private final float measuredCaptureProgress;

    RadarObservation(long sourceKey, AirborneTrackSlot anchor, long now,
                     boolean requested, boolean confirmed, float progress, boolean forcedMemory) {
        this.sourceKey = sourceKey;
        this.anchor = anchor;
        this.requested = requested;
        this.confirmed = confirmed;
        this.forcedMemory = forcedMemory;
        this.measuredCaptureProgress = AirborneCaptureState.progress(progress);
        this.targetId = anchor.id;
        this.evaluationTick = now;
        this.measurementTick = anchor.observedTick;
        this.reliableTick = anchor.lastReliableTick;
        this.ageTicks = AirborneTrackQuality.age(anchor.lastReliableTick, now);
        this.observationAgeTicks = AirborneTrackQuality.age(anchor.observedTick, now);
        this.revisitTicks = anchor.revisitTicks;
        double[] estimate = AirborneTrackFile.extrapolate(anchor, now);
        this.x = estimate[0]; this.y = estimate[1]; this.z = estimate[2];
        double speedScale = coastVelocityScale(ageTicks);
        this.vx = anchor.vx * speedScale;
        this.vy = anchor.vy * speedScale;
        this.vz = anchor.vz * speedScale;
        this.sampleQuality = anchor.quality;
        this.quality = AirborneTrackQuality.confidence(anchor, now);
        this.echoMargin = Double.isFinite(anchor.echoMargin) ? (float) Math.max(0, Math.min(1e6, anchor.echoMargin)) : 0f;
        double elapsed = Math.min(AirborneTrackQuality.MEMORY_TICKS, observationAgeTicks) / 20.0;
        this.positionErrorMeters = AirborneCaptureState.positionError((float)
                (anchor.positionErrorMeters + anchor.velocityErrorMps * elapsed + 0.75 * elapsed * elapsed));
        this.velocityErrorMps = AirborneCaptureState.velocityError((float) (anchor.velocityErrorMps + 1.5 * elapsed));
        this.jammed = anchor.jammed;
        this.friend = anchor.friend;
        boolean alive = usable();
        boolean recent = observationAgeTicks <= freshWindow() && sampleQuality >= AirborneTrackQuality.MIN_OBSERVATION;
        if (!alive) this.captureState = AirborneCaptureState.LOST;
        else if (forcedMemory || !recent || anchor.jammed) this.captureState = AirborneCaptureState.MEMORY;
        else if (requested && confirmed && fresh()) this.captureState = AirborneCaptureState.TRACKING;
        else this.captureState = requested ? AirborneCaptureState.ACQUIRING : AirborneCaptureState.CANDIDATE;
        this.captureProgress = captureState == AirborneCaptureState.TRACKING ? 1f
                : captureState == AirborneCaptureState.ACQUIRING ? measuredCaptureProgress : 0f;
    }

    public RadarObservation at(long now) {
        return now == evaluationTick ? this
                : new RadarObservation(sourceKey, anchor, now, requested, confirmed, measuredCaptureProgress, forcedMemory);
    }

    /** Receiver/antenna loss may retain bounded inertial memory, never a fresh firing solution. */
    public RadarObservation memoryAt(long now) {
        return new RadarObservation(sourceKey, anchor, now, requested, confirmed, measuredCaptureProgress, true);
    }

    public boolean usable() {
        return targetId != 0L && evaluationTick >= anchor.tick
                && ageTicks < AirborneTrackQuality.MEMORY_TICKS
                && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
                && Double.isFinite(vx) && Double.isFinite(vy) && Double.isFinite(vz);
    }

    public boolean fresh() {
        return !forcedMemory && usable() && !anchor.jammed && anchor.hasReliable
                && observationAgeTicks <= freshWindow()
                && sampleQuality >= AirborneTrackQuality.RELIABLE_MIN && echoMargin >= 1f;
    }

    public boolean stable() {
        return captureState == AirborneCaptureState.TRACKING && fresh();
    }

    private int freshWindow() {
        return Math.max(10, Math.min(60, revisitTicks + 10));
    }

    private static double coastVelocityScale(int age) {
        if (age <= AirborneTrackQuality.COAST_FAST_TICKS) return 1.0;
        if (age >= AirborneTrackQuality.COAST_STOP_TICKS) return 0.0;
        return (AirborneTrackQuality.COAST_STOP_TICKS - age)
                / (double) (AirborneTrackQuality.COAST_STOP_TICKS - AirborneTrackQuality.COAST_FAST_TICKS);
    }
}
