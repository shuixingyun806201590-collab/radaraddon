package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 弹药库世界空间索引：弹道兜底用<strong>线段×AABB 几何判定</strong>，禁止 {@code Level.clip}/VS 射线。
 * <p>
 * 每 tick 由控制器 {@code touch}：把船坞成员盒的 8 角变换到世界，得到紧致世界 AABB。
 */
public final class MagazineHitIndex {

    /** 弹道段相对库盒的额外膨胀（格）；touch 降频时略加大补偿 */
    private static final double PATH_MARGIN = 10.0;
    /** 世界盒刷新间隔（tick） */
    private static final int TOUCH_INTERVAL = 4;
    /** 超过此时未 touch 视为卸载 */
    private static final int STALE_TICKS = 40;

    private static final Map<ResourceKey<Level>, ConcurrentHashMap<Long, MagazineHitEntry>> BY_DIM =
            new ConcurrentHashMap<>();

    private MagazineHitIndex() {}

    public static void touch(ServerLevel level, MagazineBlockEntity controller) {
        if (level == null || controller == null || !controller.isController()) return;
        BlockPos pos = controller.getBlockPos();
        long key = pos.asLong();
        ConcurrentHashMap<Long, MagazineHitEntry> map = BY_DIM.computeIfAbsent(
                level.dimension(), d -> new ConcurrentHashMap<>());
        MagazineHitEntry e = map.computeIfAbsent(key, k -> new MagazineHitEntry(pos));
        e.touchTick = level.getGameTime();
        // 每 TOUCH_INTERVAL tick 重算世界盒；中间 tick 仅续命
        if (e.worldBox != null && (level.getGameTime() % TOUCH_INTERVAL) != 0) {
            return;
        }
        AABB tight = computeWorldBoxFromMembers(level, controller);
        e.worldBox = tight;
        e.queryBox = tight.inflate(PATH_MARGIN);
    }

    public static void remove(ServerLevel level, BlockPos controllerPos) {
        if (level == null || controllerPos == null) return;
        ConcurrentHashMap<Long, MagazineHitEntry> map = BY_DIM.get(level.dimension());
        if (map != null) map.remove(controllerPos.asLong());
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim != null) BY_DIM.remove(dim);
    }

    public static boolean anyLive(ServerLevel level) {
        if (level == null) return false;
        ConcurrentHashMap<Long, MagazineHitEntry> map = BY_DIM.get(level.dimension());
        if (map == null || map.isEmpty()) return false;
        prune(level, map);
        return !map.isEmpty();
    }

    /** 弹道段是否可能碰到某座库（膨胀盒）。否 → 连几何细判都不必做。 */
    public static boolean segmentMayHit(ServerLevel level, Vec3 from, Vec3 to) {
        ConcurrentHashMap<Long, MagazineHitEntry> map = BY_DIM.get(level.dimension());
        if (map == null || map.isEmpty()) return false;
        prune(level, map);
        if (map.isEmpty()) return false;
        AABB seg = new AABB(from, to).inflate(1.0);
        for (MagazineHitEntry e : map.values()) {
            if (e.queryBox != null && e.queryBox.intersects(seg)) return true;
        }
        return false;
    }

    /**
     * 沿弹道段找最近的弹药库命中（纯几何，无 clip）。
     * {@code t} ∈ [0,1] 为命中参数；取最小 t。
     */
    @Nullable
    public static MagazineHit findHit(ServerLevel level, Vec3 from, Vec3 to) {
        ConcurrentHashMap<Long, MagazineHitEntry> map = BY_DIM.get(level.dimension());
        if (map == null || map.isEmpty()) return null;
        prune(level, map);
        if (map.isEmpty()) return null;

        double bestT = Double.POSITIVE_INFINITY;
        MagazineHitEntry best = null;
        AABB seg = new AABB(from, to).inflate(0.5);
        for (MagazineHitEntry e : map.values()) {
            if (e.worldBox == null || e.queryBox == null || !e.queryBox.intersects(seg)) continue;
            double t = segmentAabbEnterT(from, to, e.worldBox.inflate(0.35));
            if (t < 0.0 || t > 1.0) continue;
            if (t < bestT) {
                bestT = t;
                best = e;
            }
        }
        if (best == null) return null;

        BlockEntity be = ExistingBlockEntities.get(level, best.controller);
        if (!(be instanceof MagazineBlockEntity mag)) return null;
        MagazineBlockEntity c = mag.getController();
        if (c == null || c.isDetonated()) return null;

        Vec3 at = from.add(to.subtract(from).scale(bestT));
        BlockPos approx = BlockPos.containing(at.x, at.y, at.z);
        return new MagazineHit(c, approx, bestT);
    }

    /**
     * 线段进入 AABB 的参数 t（起点=0 终点=1）。未命中返回 -1。
     * Slab method。
     */
    static double segmentAabbEnterT(Vec3 from, Vec3 to, AABB box) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double tMin = 0.0;
        double tMax = 1.0;

        double[] tx = slabT(from.x, dx, box.minX, box.maxX, tMin, tMax);
        if (tx == null) return -1;
        tMin = tx[0];
        tMax = tx[1];

        double[] ty = slabT(from.y, dy, box.minY, box.maxY, tMin, tMax);
        if (ty == null) return -1;
        tMin = ty[0];
        tMax = ty[1];

        double[] tz = slabT(from.z, dz, box.minZ, box.maxZ, tMin, tMax);
        if (tz == null) return -1;
        return tz[0];
    }

    @Nullable
    private static double[] slabT(double o, double d, double min, double max, double tMin, double tMax) {
        if (Math.abs(d) < 1.0e-10) {
            if (o < min || o > max) return null;
            return new double[]{tMin, tMax};
        }
        double inv = 1.0 / d;
        double t1 = (min - o) * inv;
        double t2 = (max - o) * inv;
        if (t1 > t2) {
            double tmp = t1;
            t1 = t2;
            t2 = tmp;
        }
        if (t1 > tMin) tMin = t1;
        if (t2 < tMax) tMax = t2;
        if (tMin > tMax) return null;
        return new double[]{tMin, tMax};
    }

    private static void prune(ServerLevel level, ConcurrentHashMap<Long, MagazineHitEntry> map) {
        long now = level.getGameTime();
        if ((now & 15L) != 0L) return;
        Iterator<Map.Entry<Long, MagazineHitEntry>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            MagazineHitEntry e = it.next().getValue();
            if (now - e.touchTick > STALE_TICKS) it.remove();
        }
    }

    /**
     * 成员船坞 AABB 的 8 角 → 世界包络。船上旋转后仍正确覆盖（略松于 OBB）。
     */
    private static AABB computeWorldBoxFromMembers(ServerLevel level, MagazineBlockEntity c) {
        List<BlockPos> members = c.copyMembers();
        BlockPos ctrl = c.getBlockPos();
        if (members.isEmpty()) {
            Vec3 p = VsShipCache.getBlockWorldPos(level, ctrl);
            return new AABB(p.x - 0.6, p.y - 0.6, p.z - 0.6, p.x + 0.6, p.y + 0.6, p.z + 0.6);
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos m : members) {
            minX = Math.min(minX, m.getX());
            minY = Math.min(minY, m.getY());
            minZ = Math.min(minZ, m.getZ());
            maxX = Math.max(maxX, m.getX());
            maxY = Math.max(maxY, m.getY());
            maxZ = Math.max(maxZ, m.getZ());
        }
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, ctrl);
        double wMinX = Double.POSITIVE_INFINITY, wMinY = Double.POSITIVE_INFINITY, wMinZ = Double.POSITIVE_INFINITY;
        double wMaxX = Double.NEGATIVE_INFINITY, wMaxY = Double.NEGATIVE_INFINITY, wMaxZ = Double.NEGATIVE_INFINITY;
        double[] xs = {minX, maxX + 1.0};
        double[] ys = {minY, maxY + 1.0};
        double[] zs = {minZ, maxZ + 1.0};
        for (double x : xs) {
            for (double y : ys) {
                for (double z : zs) {
                    Vec3 wp;
                    if (ship != null) {
                        wp = VS2ReflectionHelper.shipyardPosToWorld(ship, x, y, z);
                        if (wp == null) wp = new Vec3(x, y, z);
                    } else {
                        wp = new Vec3(x, y, z);
                    }
                    wMinX = Math.min(wMinX, wp.x);
                    wMinY = Math.min(wMinY, wp.y);
                    wMinZ = Math.min(wMinZ, wp.z);
                    wMaxX = Math.max(wMaxX, wp.x);
                    wMaxY = Math.max(wMaxY, wp.y);
                    wMaxZ = Math.max(wMaxZ, wp.z);
                }
            }
        }
        if (!Double.isFinite(wMinX)) {
            Vec3 p = VsShipCache.getBlockWorldPos(level, ctrl);
            return new AABB(p.x - 1, p.y - 1, p.z - 1, p.x + 1, p.y + 1, p.z + 1);
        }
        return new AABB(wMinX, wMinY, wMinZ, wMaxX, wMaxY, wMaxZ);
    }
}
