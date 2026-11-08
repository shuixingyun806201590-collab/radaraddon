package com.yourname.radaraddon.firecontrol;

import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Optional;

/** 从附近 TrackingRadar 锁读取目标位速与外形。 */
public final class FireControlTarget {

    public static final double SEARCH = 96.0;

    private FireControlTarget() {}

    private static final ThreadLocal<FireControlNearbyCache> NEARBY = ThreadLocal.withInitial(FireControlNearbyCache::new);

    public static Optional<FireControlTrack> fromNearbyLock(ServerLevel level, BlockPos origin) {
        FireControlNearbyCache cache = NEARBY.get();
        long gt = level.getGameTime();
        ResourceKey<Level> dim = level.dimension();
        if (cache.gameTime != gt || cache.dim != dim) {
            cache.gameTime = gt;
            cache.dim = dim;
            cache.byOrigin.clear();
        }
        long originKey = origin.asLong();
        Optional<FireControlTrack> hit = cache.byOrigin.get(originKey);
        if (hit != null) return hit;
        Optional<FireControlTrack> computed = computeNearbyLock(level, origin);
        cache.byOrigin.put(originKey, computed);
        return computed;
    }

    private static Optional<FireControlTrack> computeNearbyLock(ServerLevel level, BlockPos origin) {
        Vec3 originWorld = VsShipCache.getBlockWorldPos(level, origin);
        long ownShip = 0;
        Object own = VS2ReflectionHelper.getShipManagingPos(level, origin);
        if (own != null) ownShip = VS2ReflectionHelper.getShipId(own);

        long bestId = 0;
        BlockPos bestRadar = null;
        double bestDist = Double.POSITIVE_INFINITY;

        Map<BlockPos, Long> map = RadarRegistry.getTrackingRadars(level);
        for (var e : map.entrySet()) {
            long lockId = e.getValue() == null ? 0 : e.getValue();
            if (lockId == 0) continue;
            if (ownShip != 0 && lockId == ownShip) continue;
            FireControlCandidate c = consider(level, e.getKey(), lockId, ownShip, originWorld, bestDist);
            if (c != null) {
                bestDist = c.dist;
                bestId = c.lockId;
                bestRadar = c.radarPos;
            }
        }

        // 本舰登记表已有锁：不必再扫区块。漏记时才走已加载 BE（禁止 getBlockEntity 强迫加载）
        if (bestId != 0) {
            if (ownShip != 0 && bestId == ownShip) return Optional.empty();
            return resolve(level, bestId, bestRadar);
        }

        // 登记表漏记时：只扫已加载 chunk 的 TrackingRadar BE，禁止 getBlockEntity 强迫加载
        int r = (int) Math.ceil(SEARCH);
        int y0 = origin.getY() - 8;
        int y1 = origin.getY() + 16;
        int cx0 = (origin.getX() - r) >> 4;
        int cz0 = (origin.getZ() - r) >> 4;
        int cx1 = (origin.getX() + r) >> 4;
        int cz1 = (origin.getZ() + r) >> 4;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(level, cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(TrackingRadarBlockEntity.of(be) instanceof TrackingRadarBlockEntity tr) || !tr.isLocked()) continue;
                    BlockPos rp = tr.getBlockPos();
                    if (rp.getY() < y0 || rp.getY() > y1) continue;
                    if (Math.abs(rp.getX() - origin.getX()) > r) continue;
                    if (Math.abs(rp.getZ() - origin.getZ()) > r) continue;
                    if (map.containsKey(rp)) continue;
                    long lockId = tr.getLockedShipId();
                    if (lockId == 0) continue;
                    if (ownShip != 0 && lockId == ownShip) continue;
                    FireControlCandidate c = consider(level, rp, lockId, ownShip, originWorld, bestDist);
                    if (c != null) {
                        bestDist = c.dist;
                        bestId = c.lockId;
                        bestRadar = c.radarPos;
                    }
                }
            }
        }

        if (bestId == 0 || bestRadar == null) return Optional.empty();
        // 禁止把本舰当目标（锁错/自瞄）
        if (ownShip != 0 && bestId == ownShip) return Optional.empty();
        return resolve(level, bestId, bestRadar);
    }

    /** 指定跟踪雷达的火控锁（CC / 红石绑雷达）。 */
    public static Optional<FireControlTrack> fromRadar(ServerLevel level, BlockPos radarPos) {
        if (level == null || radarPos == null) return Optional.empty();
        BlockEntity be = ExistingBlockEntities.get(level, radarPos);
        if (!(TrackingRadarBlockEntity.of(be) instanceof TrackingRadarBlockEntity tr) || !tr.isLocked()) return Optional.empty();
        long lockId = tr.getLockedShipId();
        if (lockId == 0L) return Optional.empty();
        long ownShip = 0;
        Object own = VS2ReflectionHelper.getShipManagingPos(level, radarPos);
        if (own != null) ownShip = VS2ReflectionHelper.getShipId(own);
        if (ownShip != 0L && lockId == ownShip) return Optional.empty();
        return resolve(level, lockId, radarPos);
    }

    private static FireControlCandidate consider(ServerLevel level, BlockPos radarPos, long lockId,
                                      long ownShipId, Vec3 originWorld, double bestDist) {
        boolean sameShip = false;
        if (ownShipId != 0L) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, radarPos);
            long sid = ship == null ? 0 : VS2ReflectionHelper.getShipId(ship);
            if (sid != ownShipId) return null;
            sameShip = true;
        }
        Vec3 rw = VsShipCache.getBlockWorldPos(level, radarPos);
        double d = rw.distanceToSqr(originWorld);
        // 同船火控：大船雷达和防空座可以相距超过 96 格
        if (!sameShip && d > SEARCH * SEARCH) return null;
        if (d >= bestDist) return null;
        return new FireControlCandidate(lockId, radarPos.immutable(), d);
    }

    public static Optional<FireControlTrack> resolve(ServerLevel level, long id, BlockPos radarPos) {
        Vec3 radarWorld = VsShipCache.getBlockWorldPos(level, radarPos);
        // 优先热读 VS 船（避免缓存里残留船坞坐标）
        Object live = VS2ReflectionHelper.getShipById(level, id);
        if (live != null) {
            Vec3 pos = VS2ReflectionHelper.getShipPos(live);
            Vec3 vel = VS2ReflectionHelper.getShipVelocity(live);
            // 相对本舰雷达仍离谱：再强制船坞→世界，挡住「目标坐标异常」
            if (pos != null && radarWorld.distanceToSqr(pos) > 12_000.0 * 12_000.0) {
                Vec3 yard = VS2ReflectionHelper.getShipPosFromShipyard(live);
                if (yard != null && radarWorld.distanceToSqr(yard) < radarWorld.distanceToSqr(pos)) {
                    pos = yard;
                }
            }
            if (pos != null && radarWorld.distanceToSqr(pos) > 12_000.0 * 12_000.0) {
                // 仍异常：不要把错误坐标交给解算（会显示 3 万 km）
                FireControlDiagLog.event(level, "SOLVE",
                        "BAD_POS target=#" + id
                                + " raw=" + String.format("%.1f,%.1f,%.1f", pos.x, pos.y, pos.z)
                                + " radar=" + String.format("%.1f,%.1f,%.1f", radarWorld.x, radarWorld.y, radarWorld.z));
            } else if (pos != null) {
                double dx = 10, dy = 10, dz = 10;
                var aabb = VS2ReflectionHelper.getShipAABB(live);
                if (aabb != null) {
                    // 尺寸用船坞 AABB，避免被污染的 world AABB 影响框大小
                    var yardBox = VS2ReflectionHelper.getShipyardAABB(live);
                    if (yardBox != null) {
                        dx = yardBox.getXsize();
                        dy = yardBox.getYsize();
                        dz = yardBox.getZsize();
                    } else {
                        dx = aabb.getXsize();
                        dy = aabb.getYsize();
                        dz = aabb.getZsize();
                    }
                }
                if (vel == null) vel = Vec3.ZERO;
                return Optional.of(new FireControlTrack(id, pos, vel, dx, dy, dz, radarPos));
            }
        }
        var ship = VsShipCache.get(level, id);
        if (ship.isPresent()) {
            var s = ship.get();
            Vec3 pos = s.predictedPos(level.getGameTime());
            if (radarWorld.distanceToSqr(pos) <= 12_000.0 * 12_000.0) {
                return Optional.of(new FireControlTrack(id, pos, s.vel(), s.dx(), s.dy(), s.dz(), radarPos));
            }
        }
        var campaign = com.yourname.radaraddon.campaign.CampaignRuntime.unit(level, id);
        if(campaign != null && campaign.alive()) { // observed intel only; an undetected campaign unit yields no track
            Vec3 seen = com.yourname.radaraddon.campaign.CampaignIntel.sharedPos(level, campaign);
            return seen == null ? Optional.empty() : Optional.of(new FireControlTrack(id,seen,com.yourname.radaraddon.campaign.CampaignIntel.sharedVel(level, campaign),campaign.kind.dx,campaign.kind.dy,campaign.kind.dz,radarPos));
        }
        var vir = VirtualTargetRegistry.get(level, id);
        if (vir.isPresent()) {
            Vec3 p = vir.get().worldPos();
            if (radarWorld.distanceToSqr(p) <= 12_000.0 * 12_000.0) {
                return Optional.of(new FireControlTrack(id, p, Vec3.ZERO, 4, 4, 4, radarPos));
            }
        }
        var ghost = com.yourname.radaraddon.carrier.GhostAircraftRegistry.get(level, id);
        if (ghost.isPresent()) {
            var g = ghost.get();
            if (radarWorld.distanceToSqr(g.pos()) <= 12_000.0 * 12_000.0) {
                return Optional.of(new FireControlTrack(id, g.pos(), g.vel(), g.dx(), g.dy(), g.dz(), radarPos));
            }
        }
        return Optional.empty();
    }
}
