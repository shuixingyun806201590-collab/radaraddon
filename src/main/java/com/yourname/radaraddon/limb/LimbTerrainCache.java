package com.yourname.radaraddon.limb;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.ref.WeakReference;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** Share loaded collision shapes across independent arms for this simulation tick only. */
final class LimbTerrainCache {
    private WeakReference<Level> level=new WeakReference<>(null);
    private long tick;
    private final Long2ObjectOpenHashMap<AABB[]> shapes=new Long2ObjectOpenHashMap<>();

    Long2ObjectOpenHashMap<AABB[]> at(Level current) {
        if(level.get()!=current || tick!=current.getGameTime()) {
            if (level.get()!=current) level=new WeakReference<>(current);
            tick=current.getGameTime();
            shapes.clear();
        }
        return shapes;
    }
}
