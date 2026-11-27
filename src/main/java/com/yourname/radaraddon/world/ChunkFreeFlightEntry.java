package com.yourname.radaraddon.world;

import net.minecraft.world.entity.Entity;
import java.lang.ref.WeakReference;

final class ChunkFreeFlightEntry {
    final WeakReference<Entity> entity;
    long impactAt = Long.MIN_VALUE;
    ChunkFreeFlightEntry(Entity e) { entity = new WeakReference<>(e); }
}
