package com.yourname.radaraddon.radar;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Observation-driven airborne tracks. Weak samples may correct an estimate, but only reliable
 * observations renew its lifetime. A jam-only sample cannot reveal a new position or create a track.
 */
public final class AirborneTrackFile {
    public static final int MEMORY_TICKS = AirborneTrackQuality.MEMORY_TICKS;
    public static final int MAX_EXTRAP_TICKS = AirborneTrackQuality.COAST_STOP_TICKS;
    public static final int COAST_TICKS = MAX_EXTRAP_TICKS;
    /** Tunable gameplay association envelope, not a claim about any real aircraft's acceleration. */
    public static final double ASSOCIATION_ACCELERATION_MPS2 = 90.0;
    private static final double MAX_WEAK_CORRECTION = 32.0;
    private static final int MAX_RETIRED = 1024;

    private final Map<Long, AirborneTrackSlot> slots = new LinkedHashMap<>();
    /** Only reliable measurements advance this internal anchor; display coasting must not bias association. */
    private final Map<Long, AirborneTrackSlot> associationAnchors = new LinkedHashMap<>();
    /** Expired weak echoes require a reliable reacquisition, not a fresh TTL on the next scan. */
    private final Set<Long> retired = new LinkedHashSet<>();
    private int revisitTicks = AirborneTrackQuality.DEFAULT_REVISIT_TICKS;
    private long sourceKey;
    private long captureId;
    private long captureStartedTick;
    private long captureLastGoodTick = Long.MIN_VALUE;
    private int captureCount;
    private int captureRequired = 3;
    private int captureMinTicks = 20;
    private boolean captureConfirmed;
    /** One bounded acquisition window per selection, never renewed by repeated capture requests. */
    private long capturePriorityStartedTick = Long.MIN_VALUE;

    /** Changing receiver/antenna identity cannot inherit another receiver's old lock. */
    public void setSourceKey(long key) {
        if (key == sourceKey) return;
        clear();
        sourceKey = key;
    }

    public void setCapturePolicy(int requiredSamples, int minTicks) {
        int count = Math.max(2, Math.min(16, requiredSamples));
        int ticks = Math.max(1, Math.min(200, minTicks));
        if (count == captureRequired && ticks == captureMinTicks) return;
        captureRequired = count;
        captureMinTicks = ticks;
        capturePriorityStartedTick = Long.MIN_VALUE;
        resetCaptureSamples(captureStartedTick);
    }

    public boolean requestCapture(long id, long now) {
        AirborneTrackSlot slot = slots.get(id);
        if (slot == null || now < slot.tick || age(id, now) >= MEMORY_TICKS) return false;
        if (captureId == id) return true;
        captureId = id;
        capturePriorityStartedTick = now;
        resetCaptureSamples(now);
        if (!slot.jammed && slot.hasReliable && slot.quality >= AirborneTrackQuality.RELIABLE_MIN
                && slot.echoMargin >= 1.0 && AirborneTrackQuality.age(slot.observedTick, now) <= freshWindow()) {
            captureCount = 1;
            captureLastGoodTick = slot.observedTick;
        }
        return true;
    }

    public void releaseCapture(long id) {
        if (id != captureId) return;
        captureId = 0L;
        capturePriorityStartedTick = Long.MIN_VALUE;
        resetCaptureSamples(0L);
    }

    /**
     * Temporarily spend existing TWS query slots on the selected fresh echo. This changes
     * beam allocation only: at most two dwell intervals, with no extra receiver queries.
     * Confirmation, an unreliable return, receiver loss or expiry restores the normal schedule.
     */
    public boolean prioritizeCapture(long id, long now, int dwellTicks) {
        if (id == 0L || id != captureId || captureConfirmed
                || capturePriorityStartedTick == Long.MIN_VALUE || now < capturePriorityStartedTick
                || AirborneTrackQuality.age(capturePriorityStartedTick, now) > 2L * Math.max(1, dwellTicks)) {
            return false;
        }
        RadarObservation observation = observation(id, now);
        return observation != null && observation.fresh();
    }

    public RadarObservation observation(long id, long now) {
        AirborneTrackSlot slot = slots.get(id);
        if (slot == null) return null;
        boolean requested = captureId == id;
        float count = captureCount / (float) Math.max(1, captureRequired);
        long duration = captureLastGoodTick == Long.MIN_VALUE ? 0 : Math.max(0L, captureLastGoodTick - captureStartedTick);
        float progress = Math.min(count, duration / (float) Math.max(1, captureMinTicks));
        return new RadarObservation(sourceKey, slot, now, requested, requested && captureConfirmed,
                requested ? progress : 0f, false);
    }

    private int freshWindow() { return Math.max(10, Math.min(60, revisitTicks + 10)); }

    private void resetCaptureSamples(long now) {
        captureStartedTick = now;
        captureLastGoodTick = Long.MIN_VALUE;
        captureCount = 0;
        captureConfirmed = false;
    }

    private void captureSample(long id, long tick, boolean reliable, double margin) {
        if (id != captureId) return;
        if (!reliable || !Double.isFinite(margin) || margin < 1.0) {
            capturePriorityStartedTick = Long.MIN_VALUE;
            resetCaptureSamples(tick);
            return;
        }
        if (tick <= captureLastGoodTick) return;
        if (captureLastGoodTick != Long.MIN_VALUE && AirborneTrackQuality.age(captureLastGoodTick, tick) > freshWindow()) {
            capturePriorityStartedTick = Long.MIN_VALUE;
            resetCaptureSamples(tick);
        }
        // Time waiting for the first reliable measurement (including receiver outage) is not acquisition evidence.
        if (captureLastGoodTick == Long.MIN_VALUE) captureStartedTick = tick;
        captureCount = Math.min(captureRequired, captureCount + 1);
        captureLastGoodTick = tick;
        captureConfirmed = captureCount >= captureRequired && tick - captureStartedTick >= captureMinTicks;
        if (captureConfirmed) capturePriorityStartedTick = Long.MIN_VALUE;
    }

    /** Expected full-volume revisit, not the interval between individual bars. */
    public void setRevisitTicks(int ticks) {
        int next = Math.max(1, Math.min(120, ticks));
        if (next == revisitTicks) return;
        revisitTicks = next;
        for (Map.Entry<Long, AirborneTrackSlot> entry : slots.entrySet()) {
            AirborneTrackSlot slot = entry.getValue();
            entry.setValue(new AirborneTrackSlot(slot.id, slot.x, slot.y, slot.z, slot.vx, slot.vy, slot.vz,
                    slot.tick, slot.jammed, slot.friend, slot.lastReliableTick, slot.observedTick,
                    slot.quality, slot.hasReliable, revisitTicks,
                    slot.echoMargin, slot.positionErrorMeters, slot.velocityErrorMps, slot.targetDomain, slot.sizeClass));
        }
    }

    /** Receiver loss ends live observation without inventing interference or renewing any track time. */
    public void loseObservations() {
        capturePriorityStartedTick = Long.MIN_VALUE;
        resetCaptureSamples(captureStartedTick);
        for (Map.Entry<Long, AirborneTrackSlot> entry : slots.entrySet()) {
            AirborneTrackSlot slot = entry.getValue();
            if (!slot.friend) entry.setValue(copyFlags(slot, false, false, 0f));
        }
    }

    public void paint(long id, double x, double y, double z, double vx, double vy, double vz,
                      long tick, boolean jammed, boolean friend) {
        observe(id, x, y, z, vx, vy, vz, tick, jammed, friend, 1f);
    }

    /**
     * @return true only when a reliable observation renews lock observation time. Weak corrections
     * return false, even when their estimate changes. Suppressed samples never consume raw coordinates.
     */
    public boolean observe(long id, double x, double y, double z, double vx, double vy, double vz,
                           long tick, boolean jammed, boolean friend, float quality) {
        double margin = -Math.log(Math.max(1e-6, 1.0 - AirborneTrackQuality.clamp(quality)));
        return observe(id, x, y, z, vx, vy, vz, tick, jammed, friend, quality, margin, 0f, 0f);
    }

    /** Actual receiver measurement. Callers must not relabel an old sample with the current tick. */
    public boolean observe(long id, double x, double y, double z, double vx, double vy, double vz,
                           long tick, boolean jammed, boolean friend, float quality,
                           double margin, float positionErrorMeters, float velocityErrorMps) {
        return observe(id, x, y, z, vx, vy, vz, tick, jammed, friend, quality, margin,
                positionErrorMeters, velocityErrorMps, 0, 0);
    }

    public boolean observe(long id, double x, double y, double z, double vx, double vy, double vz,
                           long tick, boolean jammed, boolean friend, float quality,
                           double margin, float positionErrorMeters, float velocityErrorMps,
                           int targetDomain, int sizeClass) {
        if (id == 0L) return false;
        AirborneTrackSlot previous = slots.get(id);
        if (previous != null && tick < previous.tick) return false;
        if (previous != null && AirborneTrackQuality.age(previous.lastReliableTick, tick) >= MEMORY_TICKS) {
            slots.remove(id);
            associationAnchors.remove(id);
            retire(id);
            previous = null;
            if (!friend && (jammed || AirborneTrackQuality.clamp(quality) < AirborneTrackQuality.RELIABLE_MIN)) {
                return false;
            }
        }
        if (jammed && !friend) {
            if (previous != null) {
                slots.put(id, copyFlags(previous, true, previous.friend,
                        Math.min(previous.quality, 0.35f)));
            }
            captureSample(id, tick, false, margin);
            return false;
        }
        if (previous != null && tick <= previous.observedTick) return false;
        if (!finite(x, y, z) || !finite(vx, vy, vz)) return false;
        if (!AirborneCaptureState.validErrors(positionErrorMeters, velocityErrorMps)
                || !Double.isFinite(margin) || margin < 0) return false;
        float q = friend ? 1f : AirborneTrackQuality.clamp(quality);
        if (q < AirborneTrackQuality.MIN_OBSERVATION) return false;
        AirborneTrackSlot association = associationAnchors.getOrDefault(id, previous);
        if (!friend && previous != null && previous.hasReliable && positionErrorMeters > 0f) {
            double[] predicted = associationPosition(association, tick);
            double tolerance = Math.max(4.0, associationUncertainty(association, tick) + positionErrorMeters);
            double dx = x - predicted[0], dy = y - predicted[1], dz = z - predicted[2];
            double excess = Math.max(0.0, Math.sqrt(dx * dx + dy * dy + dz * dz) / tolerance - 1.0);
            q = AirborneTrackQuality.clamp((float) (q / Math.sqrt(1.0 + excess * excess)));
        }
        if (q >= AirborneTrackQuality.RELIABLE_MIN) {
            retired.remove(id);
            if (!friend && previous != null && previous.hasReliable && positionErrorMeters > 0f
                    && AirborneTrackQuality.age(previous.lastReliableTick, tick) < MAX_EXTRAP_TICKS) {
                double[] predicted = associationPosition(association, tick);
                double prior = associationUncertainty(association, tick);
                double priorVariance = Math.max(1.0, prior * prior);
                double gain = Math.max(0.25, Math.min(0.9, priorVariance
                        / (priorVariance + Math.max(1.0, positionErrorMeters * positionErrorMeters))));
                x = predicted[0] + (x - predicted[0]) * gain;
                y = predicted[1] + (y - predicted[1]) * gain;
                z = predicted[2] + (z - predicted[2]) * gain;
                vx = association.vx + (vx - association.vx) * gain;
                vy = association.vy + (vy - association.vy) * gain;
                vz = association.vz + (vz - association.vz) * gain;
                positionErrorMeters = (float) Math.max(positionErrorMeters * 0.5, Math.sqrt((1.0 - gain) * priorVariance));
            }
            AirborneTrackSlot accepted = new AirborneTrackSlot(id, x, y, z, vx, vy, vz, tick, false, friend,
                    tick, tick, q, true, revisitTicks, margin, positionErrorMeters, velocityErrorMps, targetDomain, sizeClass);
            slots.put(id, accepted);
            associationAnchors.put(id, accepted);
            captureSample(id, tick, true, margin);
            return true;
        }
        captureSample(id, tick, false, margin);
        if (previous == null) {
            if (retired.contains(id)) return false;
            // An unconfirmed echo may appear, but it must earn a reliable observation before its TTL renews.
            slots.put(id, new AirborneTrackSlot(id, x, y, z, vx * q, vy * q, vz * q, tick,
                    false, friend, tick, tick, q, false, revisitTicks, margin, positionErrorMeters, velocityErrorMps, targetDomain, sizeClass));
            return false;
        }
        int age = AirborneTrackQuality.age(previous.lastReliableTick, tick);
        if (age >= MAX_EXTRAP_TICKS) {
            // Repeated marginal returns cannot keep a lost track moving forever.
            slots.put(id, copyFlags(previous, false, friend, Math.min(previous.quality, q)));
            return false;
        }
        double[] predicted = extrapolate(previous, tick);
        double weight = (0.08 + 0.18 * (q - AirborneTrackQuality.MIN_OBSERVATION)
                / (AirborneTrackQuality.RELIABLE_MIN - AirborneTrackQuality.MIN_OBSERVATION))
                * (1.0 - age / (double) MAX_EXTRAP_TICKS);
        double dx = x - predicted[0], dy = y - predicted[1], dz = z - predicted[2];
        double error = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double correction = error > MAX_WEAK_CORRECTION ? MAX_WEAK_CORRECTION / error : 1.0;
        double velocityWeight = weight * 0.5;
        slots.put(id, new AirborneTrackSlot(id,
                predicted[0] + dx * correction * weight,
                predicted[1] + dy * correction * weight,
                predicted[2] + dz * correction * weight,
                previous.vx + (vx - previous.vx) * velocityWeight,
                previous.vy + (vy - previous.vy) * velocityWeight,
                previous.vz + (vz - previous.vz) * velocityWeight,
                tick, false, friend, previous.lastReliableTick, tick, q, previous.hasReliable, revisitTicks,
                margin, Math.max(previous.positionErrorMeters, positionErrorMeters),
                Math.max(previous.velocityErrorMps, velocityErrorMps), targetDomain, sizeClass));
        return false;
    }

    private static AirborneTrackSlot copyFlags(AirborneTrackSlot slot, boolean jammed, boolean friend, float quality) {
        return new AirborneTrackSlot(slot.id, slot.x, slot.y, slot.z, slot.vx, slot.vy, slot.vz,
                slot.tick, jammed, friend, slot.lastReliableTick, slot.observedTick, quality,
                slot.hasReliable, slot.revisitTicks, slot.echoMargin, slot.positionErrorMeters, slot.velocityErrorMps, slot.targetDomain, slot.sizeClass);
    }

    private static boolean finite(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }

    /** Internal measurement prediction only. HUD/weapon memory still uses bounded extrapolate(). */
    private static double[] associationPosition(AirborneTrackSlot anchor, long tick) {
        double seconds = AirborneTrackQuality.age(anchor.tick, tick) / 20.0;
        return new double[]{anchor.x + anchor.vx * seconds, anchor.y + anchor.vy * seconds,
                anchor.z + anchor.vz * seconds};
    }

    private static double associationUncertainty(AirborneTrackSlot anchor, long tick) {
        double seconds = AirborneTrackQuality.age(anchor.tick, tick) / 20.0;
        return anchor.positionErrorMeters + anchor.velocityErrorMps * seconds
                + 0.5 * ASSOCIATION_ACCELERATION_MPS2 * seconds * seconds;
    }

    private void retire(long id) {
        retired.add(id);
        if (retired.size() > MAX_RETIRED) {
            Iterator<Long> oldest = retired.iterator();
            oldest.next();
            oldest.remove();
        }
    }

    public AirborneTrackSlot get(long id) {
        return slots.get(id);
    }

    /** Ticks since a reliable observation (or the initial unconfirmed echo); absent = -1. */
    public int age(long id, long now) {
        AirborneTrackSlot s = slots.get(id);
        if (s == null) return -1;
        return AirborneTrackQuality.age(s.lastReliableTick, now);
    }

    /** 外推位置 {x,y,z}；没有这条航迹返回 null。 */
    public double[] extrapolate(long id, long now) {
        AirborneTrackSlot s = slots.get(id);
        return s == null ? null : extrapolate(s, now);
    }

    public static double[] extrapolate(AirborneTrackSlot s, long now) {
        double elapsed = AirborneTrackQuality.coastSeconds(AirborneTrackQuality.age(s.lastReliableTick, now));
        double anchored = AirborneTrackQuality.coastSeconds(AirborneTrackQuality.age(s.lastReliableTick, s.tick));
        double sec = Math.max(0.0, elapsed - anchored);
        return new double[]{s.x + s.vx * sec, s.y + s.vy * sec, s.z + s.vz * sec};
    }

    public void prune(long now) {
        Iterator<AirborneTrackSlot> it = slots.values().iterator();
        while (it.hasNext()) {
            AirborneTrackSlot s = it.next();
            if (AirborneTrackQuality.age(s.lastReliableTick, now) >= MEMORY_TICKS || now < s.tick) {
                retire(s.id);
                it.remove();
                associationAnchors.remove(s.id);
                releaseCapture(s.id);
            }
        }
    }

    public void remove(long id) {
        if (slots.remove(id) != null) retire(id);
        associationAnchors.remove(id);
        releaseCapture(id);
    }

    public void clear() {
        slots.clear();
        associationAnchors.clear();
        retired.clear();
        captureId = 0L;
        capturePriorityStartedTick = Long.MIN_VALUE;
        resetCaptureSamples(0L);
    }

    public int size() {
        return slots.size();
    }

    public List<AirborneTrackSlot> slots() {
        return new ArrayList<>(slots.values());
    }
}
