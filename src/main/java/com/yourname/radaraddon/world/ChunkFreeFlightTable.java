package com.yourname.radaraddon.world;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class ChunkFreeFlightTable {
    private static final ChunkFreeFlightEntry[] EMPTY = {};
    final ConcurrentHashMap<UUID, ChunkFreeFlightEntry> entries = new ConcurrentHashMap<>();
    private volatile ChunkFreeFlightEntry[] snapshot = EMPTY;
    long overflow, contacts, forcedRemoval, missingSamples, unresolvedExpired, visualSent, hitFailures;
    long hullContacts, hullUnresolved, hullWatchAccepted, hullWatchRefused;
    long hullExpired, hullNoDriver, hullIncomplete;
    int shipRayBudget;

    synchronized boolean add(UUID id, ChunkFreeFlightEntry entry) {
        if (!ChunkFreePolicy.admit(true, true, true, true, false, true, entries.size())) {
            overflow++;
            return false;
        }
        if (entries.putIfAbsent(id, entry) != null) return false;
        snapshot = null;
        return true;
    }

    synchronized boolean remove(UUID id, ChunkFreeFlightEntry entry) {
        if (!entries.remove(id, entry)) return false;
        if (entry.hull != null) entry.hull.cancel();
        snapshot = entries.isEmpty() ? EMPTY : null;
        return true;
    }

    // Removal during a contact callback is allowed. A stable array belongs to one membership revision.
    ChunkFreeFlightEntry[] snapshot() {
        ChunkFreeFlightEntry[] current = snapshot;
        if (current != null) return current;
        synchronized (this) {
            if (snapshot == null) snapshot = entries.values().toArray(EMPTY);
            return snapshot;
        }
    }
}
