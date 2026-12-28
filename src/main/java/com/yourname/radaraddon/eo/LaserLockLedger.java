package com.yourname.radaraddon.eo;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Server-thread receipts, independent of the camera lifetime. No world/entity strong references. */
public final class LaserLockLedger {
    private static final Map<ServerLevel, Map<UUID, LaserLockLedger>> WORLDS = new WeakHashMap<>();
    private final Map<UUID, Long> receivers = new HashMap<>();
    private UUID source;
    private int code, group;
    private long tick, lastSent = Long.MIN_VALUE, failureUntil = Long.MIN_VALUE;
    private String reason = "", failure = "";
    private boolean active;
    private Vec3 point;

    private LaserLockLedger() {}

    public static LaserLockLedger find(ServerLevel level, UUID owner) {
        Map<UUID, LaserLockLedger> users = WORLDS.get(level);
        return users == null || owner == null ? null : users.get(owner);
    }
    public static void status(ServerLevel level, UUID owner, UUID source, int code, int group,
                              boolean enabled, Vec3 point, String reason) {
        if (owner == null || level == null) return;
        Map<UUID, LaserLockLedger> users = WORLDS.computeIfAbsent(level, unused -> new HashMap<>());
        long now = level.getGameTime();
        if (users.size() >= 512 && !users.containsKey(owner)) {
            users.values().removeIf(l -> now - l.tick > 40 || now < l.tick);
            if (users.size() >= 512) return;
        }
        LaserLockLedger l = users.computeIfAbsent(owner, unused -> new LaserLockLedger());
        if (!enabled && source != null && !source.equals(l.source)) return;
        if (!enabled || !source.equals(l.source) || l.code != code || l.group != group || now < l.tick) {
            l.receivers.clear();
            l.failureUntil = Long.MIN_VALUE;
        }
        if (enabled != l.active || !l.reason.equals(reason) || code != l.code) l.lastSent = Long.MIN_VALUE;
        l.source = source;
        l.active = enabled;
        l.code = code;
        l.group = group;
        l.tick = now;
        l.reason = reason;
        l.point = point;
    }
    /** Only an actual missile-side, visible, in-cone observation generates a receipt. */
    public static void sample(ServerLevel level, UUID owner, UUID source, UUID receiver, String failure) {
        LaserLockLedger l = find(level, owner);
        if (l == null || !l.active || source == null || !source.equals(l.source)) return;
        long now = level.getGameTime();
        if (failure.isEmpty()) {
            if (l.receivers.size() < 512 || l.receivers.containsKey(receiver)) l.receivers.put(receiver, now);
        } else {
            l.receivers.remove(receiver);
            l.failure = failure;
            l.failureUntil = now + 5;
        }
    }
    public boolean due(long now) {
        if (now < tick || now - tick > (active ? OpticalLaserSources.STATION_TTL : 20)) return false;
        if (lastSent != Long.MIN_VALUE && now - lastSent < (active ? 3 : 21)) return false;
        lastSent = now;
        // Staggered seeker observations run every two ticks. Allow one missed observation.
        receivers.values().removeIf(t -> now < t || now - t > 4);
        return true;
    }
    public int code() { return code; }
    public boolean active() { return active; }
    public Vec3 point() { return point; }
    public int locks() { return point == null || !active ? 0 : receivers.size(); }
    public String reason() {
        return reason.isEmpty() && locks() == 0 && lastSent <= failureUntil ? failure : reason;
    }
    public static void clear(ServerLevel level) { WORLDS.remove(level); }
}
