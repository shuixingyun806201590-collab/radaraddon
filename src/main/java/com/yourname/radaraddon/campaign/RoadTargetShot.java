package com.yourname.radaraddon.campaign;

import java.util.UUID;

/** A delayed terrain commit may outlive its projectile. Only match the same blast origin. */
record RoadTargetShot(UUID player, long expiry) {}
