package com.yourname.radaraddon;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
/** Top-level shared index storage. Writes are made by the owning server thread. */
public final class ActiveMissileDimension {
    final Map<UUID,ActiveMissileSnap> all=new ConcurrentHashMap<>();
    final Map<ActiveMissileCell,Map<UUID,ActiveMissileSnap>> cells=new ConcurrentHashMap<>();
}
