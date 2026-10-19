package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.radar.SensorAiLease;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class VsShipCache {
    private static final Map<ResourceKey<Level>, Map<Long, CachedShip>> CACHE = new ConcurrentHashMap<>();

    public static int cachedCount(Level level) {
        if (level == null) return 0;
        Map<Long, CachedShip> map = CACHE.get(level.dimension());
        return map == null ? 0 : map.size();
    }

    public static void update(ServerLevel level) {
        Map<Long, CachedShip> previous = CACHE.get(level.dimension());
        Map<Long, CachedShip> map = new ConcurrentHashMap<>();
        List<Object> ships = VS2ReflectionHelper.getAllShips(level);

        for (Object ship : ships) {
            long id = VS2ReflectionHelper.getShipId(ship);
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);  // ← 改这里
            Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
            AABB aabb = VS2ReflectionHelper.getShipAABB(ship);
            if (pos == null) continue;

            double dx = 10, dy = 10, dz = 10;
            if (aabb != null) {
                dx = aabb.getXsize();
                dy = aabb.getYsize();
                dz = aabb.getZsize();
            } else {
                AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
                if (yard != null) {
                    dx = Math.max(1.0, yard.getXsize());
                    dy = Math.max(1.0, yard.getYsize());
                    dz = Math.max(1.0, yard.getZsize());
                }
            }
            if (!Double.isFinite(dx) || dx > 4096.0) dx = 10;
            if (!Double.isFinite(dy) || dy > 4096.0) dy = 10;
            if (!Double.isFinite(dz) || dz > 4096.0) dz = 10;

            map.put(id, new CachedShip(id, pos, vel, dx, dy, dz, level.getGameTime()));
        }

        if (previous != null) {
            for (Long id : previous.keySet()) {
                if (!map.containsKey(id)) {
                    SensorAiLease.release(id);
                    com.yourname.radaraddon.ai.AiRwrSense.releaseShip(id);
                    com.yourname.radaraddon.ai.AiRadarEvade.releaseShip(id);
                    // 船已从 VS 船表消失（删除/回收）。整表突然变空多半是查询失败，不清 AI 等效质量账。
                    // 只缺坐标的船还在船表里，也不清。
                    if (!map.isEmpty() && VS2ReflectionHelper.getShipById(level, id) == null) {
                        com.yourname.radaraddon.munitions.AiCombatMass.clear(id);
                    }
                }
            }
        }
        CACHE.put(level.dimension(), map);
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim == null) return;
        Map<Long, CachedShip> previous = CACHE.remove(dim);
        if (previous == null) return;
        for (Long id : previous.keySet()) {
            SensorAiLease.release(id);
            com.yourname.radaraddon.ai.AiRwrSense.releaseShip(id);
            com.yourname.radaraddon.ai.AiRadarEvade.releaseShip(id);
        }
    }

    public static Optional<CachedShip> get(ServerLevel level, long shipId) {
        if(com.yourname.radaraddon.campaign.CampaignSavedData.contactId(shipId)){
            // Shared lookup with no requester: a virtual campaign unit only exposes observed intel, never ground truth.
            var unit=com.yourname.radaraddon.campaign.CampaignRuntime.unit(level,shipId);if(unit==null||!unit.alive())return Optional.empty();
            Vec3 seen=com.yourname.radaraddon.campaign.CampaignIntel.sharedPos(level,unit);
            return seen==null?Optional.empty():Optional.of(new CachedShip(unit.contact,seen,com.yourname.radaraddon.campaign.CampaignIntel.sharedVel(level,unit),unit.kind.dx,unit.kind.dy,unit.kind.dz,level.getGameTime()));
        }
        Map<Long, CachedShip> map = CACHE.get(level.dimension());
        return map == null ? Optional.empty() : Optional.ofNullable(map.get(shipId));
    }

    /** 当前维度缓存；可能为空（尚未 {@link #update}）。不触发扫船。 */
    public static Collection<CachedShip> all(ServerLevel level) {
        if (level == null) return List.of();
        Map<Long, CachedShip> map = CACHE.get(level.dimension());
        if (map == null || map.isEmpty()) return List.of();
        return Collections.unmodifiableCollection(map.values());
    }

    public static List<CachedShip> query(ServerLevel level, BlockPos radarPos, double radius, double minY) {
        // 远距粗扫用舰体重心；近距天线几何请调用方自行 getBlockWorldPos 再 queryAround
        return queryAround(level, getRadarWorldPos(level, radarPos), radius, minY);
    }

    /**
     * 以世界坐标原点查询（调用方负责传入正确的世界坐标，禁止把船坞 BlockPos 当地图坐标）。
     * 仅服务端；缓存由 {@link #update} 刷新。
     */
    public static List<CachedShip> queryAround(ServerLevel level, Vec3 origin, double radius, double minY) {
        List<CachedShip> list = new ArrayList<>();
        if (level == null || origin == null) return list;
        Map<Long, CachedShip> map = CACHE.get(level.dimension());
        if (map == null || map.isEmpty()) {
            update(level);
            map = CACHE.get(level.dimension());
        }
        if (map == null) return list;

        double rSq = radius * radius;
        for (CachedShip ship : map.values()) {
            if (ship.pos.y < minY) continue;
            if (ship.pos.distanceToSqr(origin) > rSq) continue;
            list.add(ship);
        }
        list.sort(Comparator.comparingDouble(s -> s.pos.distanceToSqr(origin)));
        return list;
    }

    /** 把缓存船转成搜索雷达用的 ScanResult（不再二次反射扫船）。 */
    public static List<ShipScanResult> scanCached(ServerLevel level, Vec3 origin, double radius) {
        List<ShipScanResult> out = new ArrayList<>();
        for (CachedShip ship : queryAround(level, origin, radius, Double.NEGATIVE_INFINITY)) {
            double dist = origin.distanceTo(ship.pos);
            out.add(new ShipScanResult(ship.id, ship.pos, ship.vel, ship.dx, ship.dy, ship.dz, dist));
        }
        return out;
    }

    public static boolean exists(ServerLevel level, long shipId) {
        Map<Long, CachedShip> map = CACHE.get(level.dimension());
        return map != null && map.containsKey(shipId);
    }

    /**
     * 雷达用：船上设备通常取整舰世界中心（远距探测 / 本舰排除）。
     * 近距方块逻辑请用 {@link #getBlockWorldPos}。
     */
    public static Vec3 getRadarWorldPos(ServerLevel level, BlockPos pos) {
        // Dedicated Server 上不能依赖 AABB.contains 匹配 Shipyard 坐标
        // 改用 ChunkClaim.contains 查找管理该 Shipyard BlockPos 的 Ship
        Object ship = VS2ReflectionHelper.shipManaging(level, pos);
        if (ship != null) {
            Vec3 worldPos = VS2ReflectionHelper.getShipPos(ship);
            if (worldPos != null) return worldPos;
        }
        return Vec3.atCenterOf(pos);
    }

    /**
     * 方块真实世界坐标。航母上的库坞/雷达块等近距判定必须用这个，
     * 不能用舰体重心（大船上会偏出几十上百米）。
     * <p>
     * 变换失败时回退舰体重心，绝不能回退到船坞 BlockPos（常为 1e5+，
     * 声纳/雷达会把全部世界目标判成「超距」）。
     */
    public static Vec3 getBlockWorldPos(ServerLevel level, BlockPos pos) {
        Object ship = VS2ReflectionHelper.shipManaging(level, pos);
        if (ship != null) {
            Vec3 world = VS2ReflectionHelper.shipyardPosToWorld(
                    ship, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (world != null) return world;
            Vec3 shipPos = VS2ReflectionHelper.getShipPos(ship);
            if (shipPos != null) return shipPos;
        }
        return Vec3.atCenterOf(pos);
    }

    public record CachedShip(long id, Vec3 pos, Vec3 vel, double dx, double dy, double dz, long updateTick) {
        public double maxDim() {
            return Math.max(dx, Math.max(dy, dz));
        }

        public Vec3 predictedPos(long gameTime) {
            if (vel == null || vel.lengthSqr() < 1e-12) return pos;
            double dt = Math.max(0, gameTime - updateTick) / 20.0;
            dt = Math.min(dt, 3.0);
            return pos.add(vel.scale(dt));
        }
    }
}