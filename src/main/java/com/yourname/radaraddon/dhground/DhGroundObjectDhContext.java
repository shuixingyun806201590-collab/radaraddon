package com.yourname.radaraddon.dhground;

/** Immutable API handle selected by exact live-world identity, never by dimension name alone. */
public record DhGroundObjectDhContext(DhGroundObjectDhAccess access, Object repository, Object wrapper,
        Object worldIdentity, int minY, int maxY, boolean skyLight) {}
