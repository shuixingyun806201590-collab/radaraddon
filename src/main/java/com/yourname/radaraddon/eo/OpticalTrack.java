package com.yourname.radaraddon.eo;

import net.minecraft.world.phys.Vec3;

/** No world access: a remembered target can only extrapolate the last real observation. */
public final class OpticalTrack {
    public static final long FRESH_TICKS = 5, MEMORY_TICKS = 20, ACQUIRE_TICKS = 6;
    /** Lowest quality a measurement may report as clear; below it {@code measured} gives the real reason. */
    public static final double MIN_QUALITY = .1;
    private final long acquireTicks, memoryTicks;
    private OpticalObservation last;
    private OpticalTargetRef candidate;
    private long candidateSince = -1, candidateLast = -1;
    private boolean obstructed;

    public OpticalTrack() { this(ACQUIRE_TICKS, MEMORY_TICKS); }
    /** An operator's pod confirms faster and coasts longer than a weapon seeker. */
    public OpticalTrack(long acquireTicks, long memoryTicks) {
        this.acquireTicks = Math.max(0, acquireTicks);
        this.memoryTicks = Math.max(FRESH_TICKS, memoryTicks);
    }
    public boolean acquire(OpticalObservation observation, long now) {
        if (!usable(observation, now)) { candidate = null; candidateSince = -1; return false; }
        if (!sameObject(candidate, observation.target()) || now - candidateLast > FRESH_TICKS) {
            candidate = observation.target(); candidateSince = now;
        }
        candidateLast = now;
        if (now - candidateSince < acquireTicks) return false;
        last = observation; obstructed = false; candidate = null; candidateSince = -1;
        return true;
    }
    public void update(OpticalObservation observation, long now) {
        if (last == null) return;
        if (usable(observation, now) && sameObject(last.target(), observation.target())) {
            last = observation; obstructed = false;
        } else obstructed = true;
    }
    public static boolean usable(OpticalObservation o, long now) {
        return o != null && o.target() != null && o.visibility() != null && o.visibility().clear()
                && Double.isFinite(o.quality()) && o.quality() >= MIN_QUALITY
                && now >= o.tick() && now - o.tick() <= FRESH_TICKS;
    }
    private static boolean sameObject(OpticalTargetRef a, OpticalTargetRef b) {
        if (a == null || b == null || a.kind() != b.kind() || !a.dimension().equals(b.dimension())) return false;
        return switch (a.kind()) {
            case SHIP -> a.shipId() == b.shipId();
            case ENTITY, MUNITION -> java.util.Objects.equals(a.entityId(), b.entityId());
            // Two samples of the same ground spot from a moving carrier differ by more than a block at range.
            case WORLD_POINT -> a.point().distanceToSqr(b.point()) <= OpticalTuning.SAME_SPOT_TOLERANCE_SQ;
        };
    }
    public OpticalTrackState state(long now) {
        if (last == null) return candidate == null ? OpticalTrackState.SEARCHING : OpticalTrackState.ACQUIRING;
        long age = now - last.tick();
        if (age < 0 || age > memoryTicks) return OpticalTrackState.LOST;
        return !obstructed && age <= FRESH_TICKS ? OpticalTrackState.TRACKING : OpticalTrackState.MEMORY;
    }
    public boolean valid(long now) { return state(now) == OpticalTrackState.TRACKING; }
    public OpticalObservation observation() { return last; }
    public OpticalTargetRef target() { return last == null ? null : last.target(); }
    public Vec3 estimate(long now) {
        if (last == null || state(now) == OpticalTrackState.LOST) return null;
        return last.position().add(last.velocity().scale(Math.max(0, now - last.tick()) / 20.0));
    }
    public void clear() { last = null; candidate = null; candidateSince = -1; obstructed = false; }
}
