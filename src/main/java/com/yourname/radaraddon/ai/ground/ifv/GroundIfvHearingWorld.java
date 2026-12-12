package com.yourname.radaraddon.ai.ground.ifv;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Bounded server-world sound and motion samples. No entity references survive unload. */
final class GroundIfvHearingWorld {
    final Map<UUID, GroundIfvNoise> noises = new HashMap<>();
    final Map<UUID, GroundIfvNoise> motion = new HashMap<>();
    long lastTick = Long.MIN_VALUE;
}
