package com.yourname.radaraddon.eo;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** Spatial broadphase shared by every EO observer in a dimension, with explicit expiry. */
public final class OpticalSmokeField {
    private final Map<UUID, OpticalSmokeVolume> volumes = new LinkedHashMap<>();
    private final Map<Long, Set<UUID>> cells = new HashMap<>();
    public void put(OpticalSmokeVolume volume) {
        if (volume == null || !OpticalTargetRef.finite(volume.center()) || !Double.isFinite(volume.radius()) || volume.radius() <= 0) return;
        remove(volume.id()); volumes.put(volume.id(), volume); index(volume, true);
        // Merge/creation policy remains gameplay-driven; never drop a live blocker to meet a display budget.
    }
    public void remove(UUID id) {
        OpticalSmokeVolume old = volumes.remove(id); if (old != null) index(old, false);
    }
    public void expire(long tick) {
        var expired = volumes.values().stream().filter(v -> !v.active(tick)).map(OpticalSmokeVolume::id).toList();
        for (UUID id : expired) remove(id);
    }
    public int size() { return volumes.size(); }
    public double transmission(Vec3 a, Vec3 b, OpticalChannel channel, long tick) {
        if (!OpticalTargetRef.finite(a) || !OpticalTargetRef.finite(b)) return 0;
        Set<UUID> candidates = new HashSet<>();
        int steps = Math.max(1, (int)Math.ceil(a.distanceTo(b) / 16));
        for (int i = 0; i <= steps; i++) {
            Vec3 p = a.lerp(b, i / (double)steps);
            int x = cell(p.x), z = cell(p.z);
            // Neighbour cells cover lines exactly on a cell boundary.
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                Set<UUID> found = cells.get(key(x + dx, z + dz)); if (found != null) candidates.addAll(found);
            }
        }
        double depth = 0;
        for (UUID id : candidates) { OpticalSmokeVolume v = volumes.get(id); if (v != null) depth += v.opticalDepth(a, b, channel, tick); }
        return Math.exp(-depth);
    }
    private void index(OpticalSmokeVolume v, boolean add) {
        for (int x = cell(v.center().x - v.radius()); x <= cell(v.center().x + v.radius()); x++)
            for (int z = cell(v.center().z - v.radius()); z <= cell(v.center().z + v.radius()); z++) {
                long key = key(x, z);
                if (add) cells.computeIfAbsent(key, unused -> new HashSet<>()).add(v.id());
                else { Set<UUID> ids = cells.get(key); if (ids != null) { ids.remove(v.id()); if (ids.isEmpty()) cells.remove(key); } }
            }
    }
    private static int cell(double p) { return ((int)Math.floor(p)) >> 6; }
    private static long key(int x, int z) { return ((long)x << 32) ^ (z & 0xffffffffL); }
}
