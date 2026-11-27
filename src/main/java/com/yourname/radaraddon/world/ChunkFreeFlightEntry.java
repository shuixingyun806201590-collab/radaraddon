package com.yourname.radaraddon.world;

import net.minecraft.world.entity.Entity;
import java.lang.ref.WeakReference;

final class ChunkFreeFlightEntry {
    final java.util.UUID id;
    final WeakReference<Entity> entity;
    long impactAt = Long.MIN_VALUE;
    ChunkFreeFlightEntry(Entity e) { id = e.getUUID(); entity = new WeakReference<>(e); }
}
