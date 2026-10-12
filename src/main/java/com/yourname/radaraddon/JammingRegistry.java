package com.yourname.radaraddon;

import com.yourname.radaraddon.ew.EwJamSpot;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class JammingRegistry {
    private static final Map<ResourceKey<Level>, Map<Long, JammingEntry>> JAMMERS = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Map<Long, EwJamSpot>> VICTIMS = new ConcurrentHashMap<>();

    public static void startJamming(ServerLevel level, BlockPos jammerPos, long targetShipId, int durationTicks, double range) {
        JAMMERS.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>())
                .put(targetShipId, new JammingEntry(jammerPos.immutable(), level.getGameTime(), durationTicks, range));
    }

    public static void stopJamming(ServerLevel level, long targetShipId) {
        Map<Long, JammingEntry> map = JAMMERS.get(level.dimension());
        if (map != null) map.remove(targetShipId);
    }

    public static boolean isJamming(ServerLevel level, long shipId, Vec3 radarWorldPos, double radarRange) {
        if (isVictimJammed(level, radarWorldPos)) return true;
        Map<Long, JammingEntry> map = JAMMERS.get(level.dimension());
        if (map == null) return false;
        JammingEntry entry = map.get(shipId);
        if (entry == null) return false;
        if (level.getGameTime() > entry.startTick() + entry.duration()) {
            map.remove(shipId);
            return false;
        }
        Vec3 jammerWorldPos = VsShipCache.getRadarWorldPos(level, entry.jammerPos());
        double distSq = jammerWorldPos.distanceToSqr(radarWorldPos);
        return distSq <= entry.range() * entry.range();
    }

    public static void startVictimJam(ServerLevel level, long jammerShipId, Vec3 center, double radius, float power, int ttl) {
        if (level == null || center == null || jammerShipId == 0) return;
        long exp = level.getGameTime() + Math.max(4, ttl);
        VICTIMS.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>())
                .put(jammerShipId, new EwJamSpot(jammerShipId, center.x, center.y, center.z, radius, power, exp));
    }

    public static void startVictimBeam(ServerLevel level, long jammerShipId, Vec3 origin, Vec3 aim,
                                       double length, double halfDeg, float power, int ttl) {
        if (level == null || origin == null || aim == null || jammerShipId == 0) return;
        long exp = level.getGameTime() + Math.max(4, ttl);
        double len = Math.max(24.0, length);
        VICTIMS.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>())
                .put(jammerShipId, new EwJamSpot(jammerShipId, aim.x, aim.y, aim.z, len, power, exp,
                        origin.x, origin.y, origin.z, halfDeg, len));
    }

    @org.jetbrains.annotations.Nullable
    public static EwJamSpot covering(ServerLevel level, Vec3 radarWorldPos) {
        if (level == null || radarWorldPos == null) return null;
        Map<Long, EwJamSpot> map = VICTIMS.get(level.dimension());
        if (map == null || map.isEmpty()) return null;
        long now = level.getGameTime();
        EwJamSpot best = null;
        for (var it = map.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            EwJamSpot spot = e.getValue();
            if (now > spot.expireTick) {
                it.remove();
                continue;
            }
            if (spot.covers(radarWorldPos, now) && (best == null || spot.power > best.power)) {
                best = spot;
            }
        }
        return best;
    }

    public static void stopVictimJam(ServerLevel level, long jammerShipId) {
        Map<Long, EwJamSpot> map = VICTIMS.get(level.dimension());
        if (map != null) map.remove(jammerShipId);
    }

    public static boolean isVictimJammed(ServerLevel level, Vec3 radarWorldPos) {
        if (level == null || radarWorldPos == null) return false;
        Map<Long, EwJamSpot> map = VICTIMS.get(level.dimension());
        if (map == null || map.isEmpty()) return false;
        long now = level.getGameTime();
        for (var it = map.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            EwJamSpot spot = e.getValue();
            if (now > spot.expireTick) {
                it.remove();
                continue;
            }
            if (spot.covers(radarWorldPos, now)) return true;
        }
        return false;
    }

    public static float victimPower(ServerLevel level, Vec3 radarWorldPos) {
        if (level == null || radarWorldPos == null) return 0f;
        Map<Long, EwJamSpot> map = VICTIMS.get(level.dimension());
        if (map == null) return 0f;
        long now = level.getGameTime();
        float best = 0f;
        for (EwJamSpot spot : map.values()) {
            if (spot.covers(radarWorldPos, now) && spot.power > best) best = spot.power;
        }
        return best;
    }

    public static Collection<EwJamSpot> allVictimSpots(ServerLevel level) {
        Map<Long, EwJamSpot> map = VICTIMS.get(level.dimension());
        if (map == null || map.isEmpty()) return List.of();
        long now = level.getGameTime();
        map.entrySet().removeIf(e -> now > e.getValue().expireTick);
        return new ArrayList<>(map.values());
    }

    public static void cleanup(ServerLevel level) {
        Map<Long, JammingEntry> map = JAMMERS.get(level.dimension());
        if (map != null) {
            long now = level.getGameTime();
            map.entrySet().removeIf(e -> now > e.getValue().startTick() + e.getValue().duration());
        }
        Map<Long, EwJamSpot> v = VICTIMS.get(level.dimension());
        if (v != null) {
            long now = level.getGameTime();
            v.entrySet().removeIf(e -> now > e.getValue().expireTick);
        }
    }

    public static Collection<JammingEntry> allActive(ServerLevel level) {
        Map<Long, JammingEntry> map = JAMMERS.get(level.dimension());
        if (map == null || map.isEmpty()) return List.of();
        long now = level.getGameTime();
        ArrayList<JammingEntry> out = new ArrayList<>();
        map.entrySet().removeIf(e -> now > e.getValue().startTick() + e.getValue().duration());
        out.addAll(map.values());
        return out;
    }

    public static boolean hasActiveJamming(ServerLevel level, long shipId) {
        if (hasActiveVictim(level, shipId)) return true;
        Map<Long, JammingEntry> map = JAMMERS.get(level.dimension());
        if (map == null) return false;
        JammingEntry entry = map.get(shipId);
        if (entry == null) return false;
        if (level.getGameTime() > entry.startTick() + entry.duration()) {
            map.remove(shipId);
            return false;
        }
        return true;
    }

    public static boolean hasActiveVictim(ServerLevel level, long jammerShipId) {
        Map<Long, EwJamSpot> map = VICTIMS.get(level.dimension());
        if (map == null) return false;
        EwJamSpot s = map.get(jammerShipId);
        if (s == null) return false;
        if (level.getGameTime() > s.expireTick) {
            map.remove(jammerShipId);
            return false;
        }
        return true;
    }
}
