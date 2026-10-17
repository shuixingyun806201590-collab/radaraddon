package com.yourname.radaraddon.deadlystrike;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** Transient facts belong to one live level, never just a reusable VS ship id. */
public final class DsWeaponWorldState {
    private static final Map<Object, DsWeaponWorldState> WORLDS = new WeakHashMap<>();
    final Map<Long, Long> nextFire = new HashMap<>();
    final Map<Long, Long> lockTarget = new HashMap<>();
    final Map<Long, Long> lockSince = new HashMap<>();
    final Map<Long, DsLoadout> loadouts = new HashMap<>();

    private DsWeaponWorldState() {}

    static synchronized DsWeaponWorldState of(Object level) {
        return WORLDS.computeIfAbsent(level, unused -> new DsWeaponWorldState());
    }

    public static synchronized void invalidateLoadout(long shipId) {
        for (DsWeaponWorldState state : WORLDS.values()) state.loadouts.remove(shipId);
    }

    public static synchronized void forget(long shipId) {
        for (DsWeaponWorldState state : WORLDS.values()) {
            state.nextFire.remove(shipId);
            state.lockTarget.remove(shipId);
            state.lockSince.remove(shipId);
            state.loadouts.remove(shipId);
        }
    }

    public static synchronized void unload(Object level) { WORLDS.remove(level); }
    public static synchronized void clear() { WORLDS.clear(); }
}
