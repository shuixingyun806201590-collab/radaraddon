package com.yourname.radaraddon.block.entity;

import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.radar.AirborneCaptureState;

/**
 * 机载雷达接触。必须独立顶层类：挂在 {@link AirborneRadarBlockEntity} 上的内部 record
 * 会在 Forge ModuleClassLoader 下 CNF（BE tick / 包解码）。
 */
public final class AirborneRadarTarget {
    public final long shipId;
    public final Vec3 pos;
    public final Vec3 vel;
    public final double distance;
    public final boolean jammed;
    public final boolean iffFriend;
    /** AR-1：距上次被波束照到的 tick（0 = 这次刚照到；越大越是外推的记忆点）。 */
    public final int memoryAge;
    /** Server-measured confidence; never recomputed from a hidden live ship by the HUD. */
    public final float quality;
    /** AirborneTrackQuality: LIVE / WEAK / COAST / FROZEN. */
    public final int trackState;
    public final int captureState;
    public final float captureProgress, positionErrorMeters, velocityErrorMps;
    /** Server-only sample metadata; wire consumers receive the observation state above. */
    public final double echoMargin;
    public final long measurementTick;
    /** 0 unknown; domain: 1 ground/surface, 2 air. Size: 1 small, 2 medium, 3 large. */
    public final int targetDomain, sizeClass;

    public AirborneRadarTarget(long shipId, Vec3 pos, Vec3 vel, double distance, boolean jammed, boolean iffFriend) {
        this(shipId, pos, vel, distance, jammed, iffFriend, 0);
    }

    public AirborneRadarTarget(long shipId, Vec3 pos, Vec3 vel, double distance, boolean jammed, boolean iffFriend,
                               int memoryAge) {
        this(shipId, pos, vel, distance, jammed, iffFriend, memoryAge,
                jammed ? 0.25f : 1f, jammed ? 1 : 0);
    }

    public AirborneRadarTarget(long shipId, Vec3 pos, Vec3 vel, double distance, boolean jammed, boolean iffFriend,
                               int memoryAge, float quality, int trackState) {
        this(shipId, pos, vel, distance, jammed, iffFriend, memoryAge, quality, trackState,
                AirborneCaptureState.CANDIDATE, 0f, 0f, 0f);
    }

    public AirborneRadarTarget(long shipId, Vec3 pos, Vec3 vel, double distance, boolean jammed, boolean iffFriend,
                               int memoryAge, float quality, int trackState, int captureState,
                               float captureProgress, float positionErrorMeters, float velocityErrorMps) {
        this(shipId, pos, vel, distance, jammed, iffFriend, memoryAge, quality, trackState,
                captureState, captureProgress, positionErrorMeters, velocityErrorMps, 0.0, Long.MIN_VALUE);
    }

    public AirborneRadarTarget(long shipId, Vec3 pos, Vec3 vel, double distance, boolean jammed, boolean iffFriend,
                               int memoryAge, float quality, int trackState, int captureState,
                               float captureProgress, float positionErrorMeters, float velocityErrorMps,
                               double echoMargin, long measurementTick) {
        this(shipId, pos, vel, distance, jammed, iffFriend, memoryAge, quality, trackState, captureState,
                captureProgress, positionErrorMeters, velocityErrorMps, echoMargin, measurementTick, 0, 0);
    }

    public AirborneRadarTarget(long shipId, Vec3 pos, Vec3 vel, double distance, boolean jammed, boolean iffFriend,
                               int memoryAge, float quality, int trackState, int captureState,
                               float captureProgress, float positionErrorMeters, float velocityErrorMps,
                               double echoMargin, long measurementTick, int targetDomain, int sizeClass) {
        this.targetDomain = targetDomain >= 1 && targetDomain <= 2 ? targetDomain : 0;
        this.sizeClass = sizeClass >= 1 && sizeClass <= 3 ? sizeClass : 0;
        this.shipId = shipId;
        this.pos = pos;
        this.vel = vel;
        this.distance = distance;
        this.jammed = jammed;
        this.iffFriend = iffFriend;
        this.memoryAge = Math.max(0, memoryAge);
        boolean valid = captureState >= 0 && captureState <= AirborneCaptureState.LOST
                && AirborneCaptureState.validErrors(positionErrorMeters, velocityErrorMps);
        this.quality = valid && Float.isFinite(quality) ? Math.max(0f, Math.min(1f, quality)) : 0f;
        this.trackState = valid ? Math.max(0, Math.min(3, trackState)) : 3;
        this.captureState = valid ? AirborneCaptureState.sanitize(captureState) : AirborneCaptureState.LOST;
        this.captureProgress = valid ? AirborneCaptureState.progress(captureProgress) : 0f;
        this.positionErrorMeters = AirborneCaptureState.positionError(positionErrorMeters);
        this.velocityErrorMps = AirborneCaptureState.velocityError(velocityErrorMps);
        this.echoMargin = Double.isFinite(echoMargin) ? Math.max(0.0, echoMargin) : 0.0;
        this.measurementTick = measurementTick;
    }

    public AirborneRadarTarget withClassification(int domain, int size) {
        return new AirborneRadarTarget(shipId, pos, vel, distance, jammed, iffFriend, memoryAge, quality,
                trackState, captureState, captureProgress, positionErrorMeters, velocityErrorMps,
                echoMargin, measurementTick, domain, size);
    }

    public AirborneRadarTarget withMemoryAge(int age) {
        return age == memoryAge ? this : new AirborneRadarTarget(shipId, pos, vel, distance, jammed, iffFriend,
                age, quality, trackState, captureState, captureProgress, positionErrorMeters, velocityErrorMps,
                echoMargin, measurementTick, targetDomain, sizeClass);
    }

    public AirborneRadarTarget withObservation(int age, float confidence, int state) {
        return withObservation(age, confidence, state, captureState, captureProgress, positionErrorMeters, velocityErrorMps);
    }

    public AirborneRadarTarget withObservation(int age, float confidence, int state, int capture,
                                               float progress, float positionError, float velocityError) {
        return new AirborneRadarTarget(shipId, pos, vel, distance, jammed, iffFriend, age, confidence, state,
                capture, progress, positionError, velocityError, echoMargin, measurementTick, targetDomain, sizeClass);
    }

    public AirborneRadarTarget(long shipId, Vec3 pos, Vec3 vel, double distance, boolean jammed) {
        this(shipId, pos, vel, distance, jammed, false);
    }

    public long shipId() { return shipId; }
    public Vec3 pos() { return pos; }
    public Vec3 vel() { return vel; }
    public double distance() { return distance; }
    public boolean jammed() { return jammed; }
    public boolean iffFriend() { return iffFriend; }
    public int memoryAge() { return memoryAge; }
    public float quality() { return quality; }
    public int trackState() { return trackState; }
    public int captureState() { return captureState; }
    public float captureProgress() { return captureProgress; }
    public float positionErrorMeters() { return positionErrorMeters; }
    public float velocityErrorMps() { return velocityErrorMps; }
}
