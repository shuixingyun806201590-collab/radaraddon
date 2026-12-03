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
    private static final double MAX_WEAK_CORRECTION = 32.0;
    private static final int MAX_RETIRED = 1024;

    private final Map<Long, AirborneTrackSlot> slots = new LinkedHashMap<>();
    /** Expired weak echoes require a reliable reacquisition, not a fresh TTL on the next scan. */
    private final Set<Long> retired = new LinkedHashSet<>();
    private int revisitTicks = AirborneTrackQuality.DEFAULT_REVISIT_TICKS;

    /** Expected full-volume revisit, not the interval between individual bars. */
    public void setRevisitTicks(int ticks) {
        int next = Math.max(1, Math.min(120, ticks));
        if (next == revisitTicks) return;
        revisitTicks = next;
        for (Map.Entry<Long, AirborneTrackSlot> entry : slots.entrySet()) {
            AirborneTrackSlot slot = entry.getValue();
            entry.setValue(new AirborneTrackSlot(slot.id, slot.x, slot.y, slot.z, slot.vx, slot.vy, slot.vz,
                    slot.tick, slot.jammed, slot.friend, slot.lastReliableTick, slot.observedTick,
                    slot.quality, slot.hasReliable, revisitTicks));
        }
    }

    /** Receiver loss ends live observation without inventing interference or renewing any track time. */
    public void loseObservations() {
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
        if (id == 0L) return false;
        AirborneTrackSlot previous = slots.get(id);
        if (previous != null && tick < previous.tick) return false;
        if (previous != null && AirborneTrackQuality.age(previous.lastReliableTick, tick) >= MEMORY_TICKS) {
            slots.remove(id);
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
            return false;
        }
        if (!finite(x, y, z) || !finite(vx, vy, vz)) return false;
        float q = friend ? 1f : AirborneTrackQuality.clamp(quality);
        if (q < AirborneTrackQuality.MIN_OBSERVATION) return false;
        if (q >= AirborneTrackQuality.RELIABLE_MIN) {
            retired.remove(id);
            slots.put(id, new AirborneTrackSlot(id, x, y, z, vx, vy, vz, tick, false, friend,
                    tick, tick, q, true, revisitTicks));
            return true;
        }
        if (previous == null) {
            if (retired.contains(id)) return false;
            // An unconfirmed echo may appear, but it must earn a reliable observation before its TTL renews.
            slots.put(id, new AirborneTrackSlot(id, x, y, z, vx * q, vy * q, vz * q, tick,
                    false, friend, tick, tick, q, false, revisitTicks));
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
                tick, false, friend, previous.lastReliableTick, tick, q, previous.hasReliable, revisitTicks));
        return false;
    }

    private static AirborneTrackSlot copyFlags(AirborneTrackSlot slot, boolean jammed, boolean friend, float quality) {
        return new AirborneTrackSlot(slot.id, slot.x, slot.y, slot.z, slot.vx, slot.vy, slot.vz,
                slot.tick, jammed, friend, slot.lastReliableTick, slot.observedTick, quality,
                slot.hasReliable, slot.revisitTicks);
    }

    private static boolean finite(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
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
            }
        }
    }

    public void remove(long id) {
        if (slots.remove(id) != null) retire(id);
    }

    public void clear() {
        slots.clear();
        retired.clear();
    }

    public int size() {
        return slots.size();
    }

    public List<AirborneTrackSlot> slots() {
        return new ArrayList<>(slots.values());
    }
}
