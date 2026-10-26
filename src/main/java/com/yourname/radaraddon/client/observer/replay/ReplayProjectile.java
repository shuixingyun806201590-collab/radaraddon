package com.yourname.radaraddon.client.observer.replay;

import java.util.UUID;

/**
 * Only client-visible projectile positions are recorded. Missing objects are not predicted into the recording.
 * velocity (blocks per second, from the client's own tick-to-tick motion) is stored from v3; older files have null.
 */
public record ReplayProjectile(UUID id, String kind, ReplayVec3 position, ReplayVec3 velocity) {
    public ReplayProjectile(UUID id, String kind, ReplayVec3 position) { this(id, kind, position, null); }
}
