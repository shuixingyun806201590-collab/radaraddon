package com.yourname.radaraddon.thermal;

import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Client-side set of loaded {@link ThermalEmitter} block entities (10-21: campaign vehicles, fleet / PAC launchers were
 * invisible in thermal because only baked block models and entities were drawn). Common code: no client classes here.
 */
public final class ThermalEmitters {
    private static final Set<BlockEntity> LOADED = Collections.newSetFromMap(new WeakHashMap<>());

    private ThermalEmitters() {}

    /** From BlockEntity.onLoad; server-side calls are ignored. */
    public static void loaded(BlockEntity be) {
        if (be == null || be.getLevel() == null || !be.getLevel().isClientSide || !(be instanceof ThermalEmitter)) return;
        synchronized (LOADED) { LOADED.add(be); }
    }

    /** From BlockEntity.setRemoved / onChunkUnloaded. */
    public static void removed(BlockEntity be) {
        if (be == null) return;
        synchronized (LOADED) { LOADED.remove(be); }
    }

    public static List<BlockEntity> snapshot() {
        synchronized (LOADED) {
            List<BlockEntity> out = new ArrayList<>(LOADED.size());
            for (BlockEntity be : LOADED) if (be != null && !be.isRemoved()) out.add(be);
            return out;
        }
    }
}
