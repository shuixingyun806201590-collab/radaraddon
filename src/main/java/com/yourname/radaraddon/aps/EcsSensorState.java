package com.yourname.radaraddon.aps;

/** Stable wire identifiers; a missing sensor is never an empty, healthy scan. */
public enum EcsSensorState {
    OFF, UNBOUND, UNAVAILABLE, OUT_OF_RANGE, DENIED, BUSY, NO_FEED, FLOODED, JAMMED, ACTIVE;

    public static EcsSensorState decode(int id) {
        if (id < 0 || id >= values().length) throw new IllegalArgumentException("ECS sensor state");
        return values()[id];
    }
}
