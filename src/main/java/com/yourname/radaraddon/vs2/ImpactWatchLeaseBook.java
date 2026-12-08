package com.yourname.radaraddon.vs2;

import java.util.HashMap;
import java.util.HashSet;
import java.util.UUID;

/** Short, bounded watch intent; never modifies VS's or another mod's watch set. */
public final class ImpactWatchLeaseBook {
    private static final long TTL = 5_000_000_000L;
    private final HashMap<UUID, HashMap<Long, Long>> leases = new HashMap<>();
    public synchronized boolean request(UUID player, long ship, long now) {
        prune(now);
        if (player == null || ship <= 0) return false;
        var mine = leases.get(player);
        if (mine != null && mine.containsKey(ship)) { mine.put(ship, now + TTL); return true; }
        int total = 0;
        for (var value : leases.values()) total += value.size();
        if (total >= 8 || mine != null && mine.size() >= 2) return false;
        if (mine == null) { mine = new HashMap<>(); leases.put(player, mine); }
        mine.put(ship, now + TTL);
        return true;
    }
    public synchronized HashSet<Long> merge(UUID player, HashSet<Long> original, long now) {
        if (leases.isEmpty()) return original;
        prune(now);
        var mine = leases.get(player);
        if (mine == null || mine.isEmpty()) return original;
        var merged = new HashSet<>(original);
        merged.addAll(mine.keySet());
        return merged;
    }
    public synchronized void clear() { leases.clear(); }
    private void prune(long now) {
        leases.values().removeIf(mine -> {
            mine.values().removeIf(deadline -> now - deadline >= 0);
            return mine.isEmpty();
        });
    }
}
