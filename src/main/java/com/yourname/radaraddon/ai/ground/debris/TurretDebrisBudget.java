package com.yourname.radaraddon.ai.ground.debris;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.world.level.Level;

/** Loaded wrecks only; unload removes the UUID and a weak level key cannot retain an old server. */
final class TurretDebrisBudget {
    static final int LIMIT=64;
    private static final Map<Level,Set<UUID>> LIVE=new WeakHashMap<>();
    private TurretDebrisBudget(){}
    static boolean admit(Level level,UUID id) {
        Set<UUID> ids=LIVE.computeIfAbsent(level,key->new HashSet<>());
        if(ids.contains(id))return true;
        if(ids.size()>=LIMIT)return false;
        ids.add(id);return true;
    }
    static void remove(Level level,UUID id) {
        Set<UUID> ids=LIVE.get(level);if(ids==null)return;
        ids.remove(id);if(ids.isEmpty())LIVE.remove(level);
    }
}
