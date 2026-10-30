package com.yourname.radaraddon.firecontrol;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 火控视线随动（PL-008 FC-3）：操作台火控席手动跟踪且 {@code ext.fc_slave} 开时，每 tick 把火控视线点写到这里；
 * TAOV 控制器的视线火控（{@code FcrAaSlewBridgeInner}）在<b>没有任何火控锁</b>时退而读它，把同一批炮座 / 发射架拧向视线点。
 * 锁定永远优先（原火控联动语义不变）。选点规则同 {@link FireControlTarget}：炮位在船上 → 只认同船火控（任意距离）；
 * 地面 → {@link FireControlTarget#SEARCH} 格内最近。只存内存，{@link #HOLD_TICKS} 不续即作废，不进 NBT。
 */
public final class FcrDirector {

    /** 不续写多久作废（tick） */
    public static final long HOLD_TICKS = 4L;

    private static final Map<ResourceKey<Level>, Map<BlockPos, FcrDirectorAim>> AIMS = new ConcurrentHashMap<>();

    private FcrDirector() {}

    public static void set(ServerLevel sl, BlockPos fcrPos, long shipId, Vec3 point) {
        if (sl == null || fcrPos == null || point == null) return;
        AIMS.computeIfAbsent(sl.dimension(), k -> new ConcurrentHashMap<>())
                .put(fcrPos.immutable(), new FcrDirectorAim(point, shipId, sl.getGameTime()));
    }

    public static void clear(ServerLevel sl, BlockPos fcrPos) {
        if (sl == null || fcrPos == null) return;
        Map<BlockPos, FcrDirectorAim> m = AIMS.get(sl.dimension());
        if (m != null) m.remove(fcrPos);
    }

    /** 炮位 {@code origin} 能用的最近一条新鲜视线；没有 → 空。顺手清掉过期项。 */
    public static Optional<FireControlTrack> nearest(ServerLevel sl, BlockPos origin) {
        if (sl == null || origin == null) return Optional.empty();
        Map<BlockPos, FcrDirectorAim> m = AIMS.get(sl.dimension());
        if (m == null || m.isEmpty()) return Optional.empty();
        long now = sl.getGameTime();
        Object own = VS2ReflectionHelper.getShipManagingPos(sl, origin);
        long ownShip = own == null ? 0L : VS2ReflectionHelper.getShipId(own);
        Vec3 o = VsShipCache.getBlockWorldPos(sl, origin);
        BlockPos best = null;
        FcrDirectorAim bestAim = null;
        double bestD = Double.POSITIVE_INFINITY;
        for (Iterator<Map.Entry<BlockPos, FcrDirectorAim>> it = m.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockPos, FcrDirectorAim> e = it.next();
            FcrDirectorAim a = e.getValue();
            if (!fresh(a.tick(), now)) {
                it.remove();
                continue;
            }
            double d = VsShipCache.getBlockWorldPos(sl, e.getKey()).distanceToSqr(o);
            if (!eligible(ownShip, a.shipId(), d) || d >= bestD) continue;
            bestD = d;
            best = e.getKey();
            bestAim = a;
        }
        if (bestAim == null) return Optional.empty();
        Vec3 p = bestAim.point();
        return Optional.of(new FireControlTrack(0L, p, Vec3.ZERO, 0, 0, 0, best));
    }

    /** 写入后 {@link #HOLD_TICKS} 内有效（时间倒流 = 无效）。 */
    public static boolean fresh(long tick, long now) {
        return now >= tick && now - tick <= HOLD_TICKS;
    }

    /** 船上炮位只认同船火控；地面炮位认 {@link FireControlTarget#SEARCH} 格内的。 */
    public static boolean eligible(long ownShip, long aimShip, double distSq) {
        if (ownShip != 0L) return aimShip == ownShip;
        return distSq <= FireControlTarget.SEARCH * FireControlTarget.SEARCH;
    }
}
