package com.yourname.radaraddon.firecontrol;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** 同 tick 火控锁缓存。必须独立顶层类，禁止 {@code FireControlTarget$NearbyCache}。 */
public final class FireControlNearbyCache {
    public long gameTime = Long.MIN_VALUE;
    public ResourceKey<Level> dim;
    public final Map<Long, Optional<FireControlTrack>> byOrigin = new HashMap<>();
}
