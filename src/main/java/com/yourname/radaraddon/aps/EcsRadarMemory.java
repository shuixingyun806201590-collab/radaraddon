package com.yourname.radaraddon.aps;

import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Per-console, non-persistent measurements; no cross-world/static target cache. */
public final class EcsRadarMemory {
    public static final int CAP = 64;
    public static final int FIRE_AGE = 20;
    public static final int DISPLAY_AGE = 100;
    private final Map<UUID, EcsRadarContact> samples = new LinkedHashMap<>();

    public void clear() { samples.clear(); }
    public void expire(long now) {
        samples.values().removeIf(c -> now < c.observedAt() || now - c.observedAt() > DISPLAY_AGE);
    }
    public void observe(UUID id, Vec3 pos, Vec3 velocity, String type, long now) {
        if (id == null || !finite(pos) || !finite(velocity) || type == null || type.length() > 24) return;
        expire(now);
        if (!samples.containsKey(id) && samples.size() >= CAP) {
            UUID oldest = samples.values().stream().min(Comparator.comparingLong(EcsRadarContact::observedAt)).orElseThrow().id();
            samples.remove(oldest);
        }
        samples.put(id, new EcsRadarContact(id, pos, velocity, type, now));
    }
    public boolean authorizes(UUID id, long now) {
        EcsRadarContact c = samples.get(id);
        return c != null && age(c, now) >= 0 && age(c, now) <= FIRE_AGE;
    }
    public List<EcsRadarContact> snapshot(long now) {
        expire(now);
        return List.copyOf(samples.values());
    }
    public static int age(EcsRadarContact c, long now) {
        long age = now - c.observedAt();
        return age < 0 ? -1 : (int) Math.min(Integer.MAX_VALUE, age);
    }
    public static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z);
    }
}
