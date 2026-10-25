package com.yourname.radaraddon.client.observer.replay;

import java.util.UUID;

/** Only client-visible projectile positions are recorded. Missing objects are not predicted into the recording. */
public record ReplayProjectile(UUID id, String kind, ReplayVec3 position) {}
