package com.yourname.radaraddon.client.observer.replay;

import java.util.UUID;

/**
 * A recorded projectile stopped being visible at this frame. position is where it was last seen. This is only a
 * disappearance: it may have hit, detonated, despawned or left the client's tracking range; no cause is recorded.
 */
public record ReplayVanish(UUID id, String kind, ReplayVec3 position) {}
