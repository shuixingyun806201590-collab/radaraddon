package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.item.LaserPointerOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 联合激光照射登记。手持 P1/P3、本舰光电吊舱 P2。
 */
public final class LaserIlluminationIndex {

    private static final Map<ResourceKey<Level>, Map<UUID, LaserIlluminationSnap>> HANDHELD = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Map<BlockPos, LaserIlluminationSnap>> PODS = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Map<UUID, Boolean>> WIRED = new ConcurrentHashMap<>();

    private LaserIlluminationIndex() {}

    public static void putHandheld(ServerLevel level, UUID player, LaserIlluminationSnap snap) {
        if (level == null || player == null || snap == null) return;
        HANDHELD.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>()).put(player, snap);
        publishOpticalSource(level, player, snap);
    }

    public static void removeHandheld(ServerLevel level, UUID player) {
        if (level == null || player == null) return;
        Map<UUID, LaserIlluminationSnap> map = HANDHELD.get(level.dimension());
        if (map != null) map.remove(player);
        com.yourname.radaraddon.eo.OpticalLaserSources.remove(level, player);
    }

    @Nullable
    public static LaserIlluminationSnap handheld(ServerLevel level, UUID player) {
        if (level == null || player == null) return null;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        Map<UUID, LaserIlluminationSnap> map = HANDHELD.get(level.dimension());
        return map == null ? null : map.get(player);
    }

    @Nullable
    public static LaserIlluminationSnap handheldIff(ServerLevel level, int iff) {
        if (level == null || iff <= 0) return null;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        Map<UUID, LaserIlluminationSnap> map = HANDHELD.get(level.dimension());
        if (map == null || map.isEmpty()) return null;
        for (LaserIlluminationSnap s : map.values()) {
            if (s != null && s.aim != null && s.iff == iff) return s;
        }
        return null;
    }

    public static void putPod(ServerLevel level, BlockPos pos, LaserIlluminationSnap snap) {
        if (level == null || pos == null || snap == null) return;
        PODS.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>()).put(pos.immutable(), snap);
        // New EO pods publish their own persisted device UUID. Bridge only legacy weapon stations here.
        if (snap.source == LaserIlluminationSnap.GUN) publishOpticalSource(level, legacySourceId(level, pos), snap);
    }

    public static void removePod(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        Map<BlockPos, LaserIlluminationSnap> map = PODS.get(level.dimension());
        if (map != null) map.remove(pos);
        com.yourname.radaraddon.eo.OpticalLaserSources.remove(level, legacySourceId(level, pos));
    }

    public static void markWired(ServerLevel level, UUID munitionId, boolean on) {
        if (level == null || munitionId == null) return;
        Map<UUID, Boolean> map = WIRED.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
        if (on) map.put(munitionId, Boolean.TRUE);
        else map.remove(munitionId);
    }

    private static UUID legacySourceId(ServerLevel level, BlockPos pos) {
        return UUID.nameUUIDFromBytes((level.dimension().location() + ":laser-station:" + pos.asLong())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    private static void publishOpticalSource(ServerLevel level, UUID id, LaserIlluminationSnap s) {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || s.operatorPos == null || s.aim == null) return;
        Vec3 ray = s.aim.subtract(s.operatorPos);
        var observation = com.yourname.radaraddon.eo.OpticalVisibilityService.acquire(level, s.operatorPos, ray,
                ray.length() + 0.25, com.yourname.radaraddon.eo.OpticalChannel.LASER, s.ownerShipId);
        if (observation != null && observation.target() != null && observation.position() != null
                && observation.position().distanceToSqr(s.aim) <= 0.25
                && observation.visibility().clear() && observation.quality() > 0.0) {
            com.yourname.radaraddon.eo.OpticalLaserSources.publish(level,
                    new com.yourname.radaraddon.eo.OpticalLaserSpot(id, 1688, 0, s.operatorPos,
                            observation.position(), observation.target(), level.getGameTime(), s.playerId));
        } else com.yourname.radaraddon.eo.OpticalLaserSources.remove(level, id);
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim == null) return;
        HANDHELD.remove(dim);
        PODS.remove(dim);
        WIRED.remove(dim);
    }

    @Nullable
    public static LaserIlluminationSnap pick(LevelAccessor world, Entity munition, boolean farRocket) {
        if (!(world instanceof ServerLevel sl) || munition == null) return null;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return null;
        CompoundTag nbt = munition.getPersistentData();
        long launchShip = nbt.getLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP);
        int munitionIff = nbt.getInt(LaserPointerOps.NBT_LAUNCH_IFF);
        if (munitionIff == 0 && launchShip != 0L) munitionIff = IffRegistry.get(sl, launchShip);

        LaserIlluminationSnap best = null;
        int bestPri = 99;
        double bestD = Double.MAX_VALUE;
        Vec3 pos = munition.position();
        double gate = farRocket ? LaserPointerOps.FAR_ACQUIRE : LaserPointerOps.FAR_GATE;
        double gate2 = gate * gate;

        Map<UUID, LaserIlluminationSnap> hands = HANDHELD.get(sl.dimension());
        if (hands != null) {
            for (LaserIlluminationSnap s : hands.values()) {
                if (s == null || s.aim == null) continue;
                if (!handheldMatches(s, munitionIff, launchShip)) continue;
                if (farRocket && !nearLaser(s, pos, gate2)) continue;
                double d = s.aim.distanceToSqr(pos);
                if (s.priority < bestPri || (s.priority == bestPri && d < bestD)) {
                    bestPri = s.priority;
                    bestD = d;
                    best = s;
                }
            }
        }
        Map<BlockPos, LaserIlluminationSnap> pods = PODS.get(sl.dimension());
        if (pods != null) {
            for (LaserIlluminationSnap s : pods.values()) {
                if (s == null || s.aim == null) continue;
                if (s.source == LaserIlluminationSnap.GUN) {
                    if (!gunMatches(s, munitionIff, launchShip)) continue;
                } else if (launchShip == 0L || s.ownerShipId != launchShip) {
                    continue;
                }
                if (farRocket && !nearLaser(s, pos, gate2)) continue;
                double d = s.aim.distanceToSqr(pos);
                if (s.priority < bestPri || (s.priority == bestPri && d < bestD)) {
                    bestPri = s.priority;
                    bestD = d;
                    best = s;
                }
            }
        }
        return best;
    }

    /** 吊舱激光：IFF 相同的友军，或者从这架飞机自己打出去的。 */
    private static boolean gunMatches(LaserIlluminationSnap s, int munitionIff, long launchShip) {
        if (s == null) return false;
        if (s.iff != 0 && munitionIff != 0 && s.iff == munitionIff) return true;
        return launchShip != 0L && s.ownerShipId == launchShip;
    }

    private static boolean handheldMatches(LaserIlluminationSnap s, int munitionIff, long launchShip) {
        if (s == null) {
            return false;
        }
        if (munitionIff != 0) {
            return s.iff != 0 && s.iff == munitionIff;
        }
        if (launchShip != 0L && s.ownerShipId == launchShip) {
            return true;
        }
        return launchShip == 0L;
    }

    /** 远火：进光斑或指示员 {@link LaserPointerOps#FAR_ACQUIRE}（600m）。 */
    private static boolean nearLaser(LaserIlluminationSnap s, Vec3 rocket, double gate2) {
        if (s.aim != null && s.aim.distanceToSqr(rocket) <= gate2) return true;
        return s.operatorPos != null && s.operatorPos.distanceToSqr(rocket) <= gate2;
    }

    public static List<LaserIlluminationSnap> near(ServerLevel sl, Vec3 origin, double range) {
        List<LaserIlluminationSnap> out = new ArrayList<>(8);
        if (sl == null || origin == null || range <= 0) return out;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return out;
        double r2 = range * range;
        Map<UUID, LaserIlluminationSnap> hands = HANDHELD.get(sl.dimension());
        if (hands != null) {
            for (LaserIlluminationSnap s : hands.values()) {
                if (s == null || s.aim == null) continue;
                if (s.aim.distanceToSqr(origin) > r2
                        && (s.operatorPos == null || s.operatorPos.distanceToSqr(origin) > r2)) {
                    continue;
                }
                out.add(s);
                if (out.size() >= 8) return out;
            }
        }
        Map<BlockPos, LaserIlluminationSnap> pods = PODS.get(sl.dimension());
        if (pods != null) {
            for (LaserIlluminationSnap s : pods.values()) {
                if (s == null || s.aim == null) continue;
                if (s.aim.distanceToSqr(origin) > r2
                        && (s.operatorPos == null || s.operatorPos.distanceToSqr(origin) > r2)) {
                    continue;
                }
                out.add(s);
                if (out.size() >= 8) return out;
            }
        }
        return out;
    }

    public static double[][] wiresFor(ServerLevel sl, int iff, int max) {
        if (sl == null || iff == 0 || max <= 0) return new double[0][];
        Map<UUID, Boolean> map = WIRED.get(sl.dimension());
        if (map == null || map.isEmpty()) return new double[0][];
        List<double[]> out = new ArrayList<>(Math.min(max, map.size()));
        for (UUID id : List.copyOf(map.keySet())) {
            if (out.size() >= max) break;
            Entity e = sl.getEntity(id);
            if (e == null || !e.isAlive() || e.isRemoved()) {
                map.remove(id);
                continue;
            }
            CompoundTag nbt = e.getPersistentData();
            if (!nbt.getBoolean(LaserPointerOps.NBT_WIRED)) {
                map.remove(id);
                continue;
            }
            int mIff = nbt.getInt(LaserPointerOps.NBT_LAUNCH_IFF);
            long ship = nbt.getLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP);
            if (ship != 0L) {
                int live = IffRegistry.get(sl, ship);
                if (live != 0) mIff = live;
            }
            if (mIff != iff) continue;
            out.add(new double[]{
                    e.getX(), e.getY(), e.getZ(),
                    nbt.getDouble(LaserPointerOps.NBT_AIM_X),
                    nbt.getDouble(LaserPointerOps.NBT_AIM_Y),
                    nbt.getDouble(LaserPointerOps.NBT_AIM_Z)
            });
        }
        return out.toArray(new double[0][]);
    }
}
