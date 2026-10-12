package com.yourname.radaraddon.navalfc;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.firecontrol.FireControlSolver;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 反炮兵：截获 CBC 弹道，反向积分求发射点，按船/格点聚类射速。
 * 只扫已加载实体，不碰船坞 chunk。
 */
public final class CounterBatteryOps {

    public static final double RANGE = 640.0;
    private static final int BACK_STEPS = 280;
    private static final int RPM_WINDOW = 200;
    private static final int STALE = 300;

    private static final Map<Long, CounterBatteryShipState> BY_SHIP = new ConcurrentHashMap<>();

    private CounterBatteryOps() {}

    public static void clearDimension(ResourceKey<Level> dim) {
        BY_SHIP.clear();
    }

    public static boolean shipHasDish(Level level, long shipId) {
        if (level == null || shipId == 0L) return false;
        for (AntennaIndex.Entry e : AntennaIndex.entries(level)) {
            if (e.shipId() != shipId) continue;
            if (AntennaIndex.getIfPresent(level, e.pos()) != null) return true;
        }
        return false;
    }

    public static void tick(ServerLevel sl, long shipId, BlockPos console) {
        if (sl == null || shipId == 0L) return;
        CounterBatteryShipState st = BY_SHIP.computeIfAbsent(shipId, k -> new CounterBatteryShipState());
        long now = sl.getGameTime();
        if (st.lastGameTime == now) return;
        st.lastGameTime = now;
        if (!shipHasDish(sl, shipId)) {
            st.tracks.clear();
            return;
        }
        Vec3 own = VsShipCache.get(sl, shipId).map(VsShipCache.CachedShip::pos)
                .orElse(VsShipCache.getBlockWorldPos(sl, console));
        AABB box = new AABB(own.x - RANGE, own.y - 80, own.z - RANGE,
                own.x + RANGE, own.y + 220, own.z + RANGE);
        List<AbstractCannonProjectile> shells = VS2ReflectionHelper.getEntitiesOfClassSafe(
                sl, AbstractCannonProjectile.class, box, Entity::isAlive);
        st.tracks.clear();
        for (CounterBatteryAcc a : st.acc.values()) a.inflight = 0;
        int nowTick = (int) now;
        int n = 0;
        for (AbstractCannonProjectile shell : shells) {
            if (n >= 16) break;
            if (IncomingMunitionFilter.ignoreForWarnAndAps(sl, shipId, own, shell)) continue;
            if (shell.tickCount < 4) continue;
            Vec3 origin = backProject(sl, shipId, shell.position(), shell.getDeltaMovement());
            long src = IncomingMunitionFilter.resolveLaunchShip(sl, shell);
            if (src == 0L) src = shipAt(sl, origin, shipId);
            if (src == shipId) continue;
            if (src != 0L && IffRegistry.isFriend(sl, shipId, src)) continue;
            if (src != 0L) {
                Vec3 sp = VsShipCache.get(sl, src).map(VsShipCache.CachedShip::pos).orElse(origin);
                origin = sp;
            }
            int id = shell.getId();
            st.tracks.add(new CounterBatteryTrack(id, shell.position(), origin, src, shell.tickCount));
            noteFire(st, src, origin, nowTick, id);
            n++;
        }
        prune(st, nowTick);
    }

    public static List<CounterBatteryTrack> tracks(long shipId) {
        CounterBatteryShipState st = BY_SHIP.get(shipId);
        return st == null ? List.of() : List.copyOf(st.tracks);
    }

    public static List<CounterBatteryBattery> batteries(long shipId) {
        CounterBatteryShipState st = BY_SHIP.get(shipId);
        if (st == null) return List.of();
        List<CounterBatteryBattery> out = new ArrayList<>();
        int now = st.lastGameTime == Long.MIN_VALUE ? 0 : (int) st.lastGameTime;
        for (var e : st.acc.entrySet()) {
            CounterBatteryAcc a = e.getValue();
            if (now - a.lastTick > STALE) continue;
            int rpm = rpmOf(a.fires, now);
            int conf = Math.min(99, a.fires.size() * 12 + a.inflight * 8);
            out.add(new CounterBatteryBattery(a.shipId, a.pos, rpm, conf, a.inflight, a.lastTick));
        }
        out.sort(Comparator.comparingInt((CounterBatteryBattery b) -> -b.conf()));
        if (out.size() > 8) return new ArrayList<>(out.subList(0, 8));
        return out;
    }

    private static void noteFire(CounterBatteryShipState st, long shipId, Vec3 origin, int now, int entityId) {
        long key = shipId != 0L ? shipId : gpsKey(origin);
        CounterBatteryAcc a = st.acc.computeIfAbsent(key, k -> {
            CounterBatteryAcc n = new CounterBatteryAcc();
            n.shipId = shipId;
            return n;
        });
        if (shipId != 0L) a.shipId = shipId;
        a.pos = origin;
        a.inflight++;
        a.lastTick = now;
        boolean dup = false;
        if (!a.fires.isEmpty() && now - a.fires.get(a.fires.size() - 1) < 4) dup = true;
        if (!dup) a.fires.add(now);
        while (a.fires.size() > 48) a.fires.remove(0);
    }

    private static void prune(CounterBatteryShipState st, int now) {
        Iterator<Map.Entry<Long, CounterBatteryAcc>> it = st.acc.entrySet().iterator();
        while (it.hasNext()) {
            CounterBatteryAcc a = it.next().getValue();
            a.fires.removeIf(t -> now - t > RPM_WINDOW);
            if (now - a.lastTick > STALE && a.inflight == 0) it.remove();
        }
    }

    private static int rpmOf(List<Integer> fires, int now) {
        int n = 0;
        for (int t : fires) if (now - t <= RPM_WINDOW) n++;
        return n * 6;
    }

    private static long gpsKey(Vec3 p) {
        int gx = (int) Math.floor(p.x / 32.0);
        int gz = (int) Math.floor(p.z / 32.0);
        return 0x4000000000000000L ^ (((long) gx) << 32) ^ (gz & 0xFFFFFFFFL);
    }

    private static Vec3 backProject(ServerLevel sl, long ownShip, Vec3 pos, Vec3 vel) {
        Vec3 p = pos;
        Vec3 v = vel;
        if (v == null) v = Vec3.ZERO;
        for (int i = 0; i < BACK_STEPS; i++) {
            Vec3 f = cbcForce(v);
            v = v.subtract(f);
            p = p.subtract(v).subtract(f.scale(0.5));
            if ((i & 3) == 0) {
                long hit = shipAt(sl, p, ownShip);
                if (hit != 0L) return p;
            }
            if (p.y < -64 || p.y > 400) break;
        }
        return p;
    }

    private static Vec3 cbcForce(Vec3 vel) {
        double speed = vel.length();
        Vec3 drag = speed < 1.0e-8
                ? Vec3.ZERO
                : vel.normalize().scale(-Math.min(FireControlSolver.DEFAULT_DRAG, speed));
        return new Vec3(drag.x, drag.y + FireControlSolver.DEFAULT_GRAVITY, drag.z);
    }

    private static long shipAt(ServerLevel sl, @Nullable Vec3 p, long ownShip) {
        if (p == null) return 0L;
        long best = 0L;
        double bestD = 24.0 * 24.0;
        for (VsShipCache.CachedShip s : VsShipCache.all(sl)) {
            if (s.id() == ownShip) continue;
            double hx = Math.max(8.0, s.dx() * 0.55 + 6);
            double hy = Math.max(8.0, s.dy() * 0.55 + 8);
            double hz = Math.max(8.0, s.dz() * 0.55 + 6);
            double dx = Math.abs(p.x - s.pos().x);
            double dy = Math.abs(p.y - s.pos().y);
            double dz = Math.abs(p.z - s.pos().z);
            if (dx > hx || dy > hy || dz > hz) continue;
            double d = s.pos().distanceToSqr(p);
            if (d < bestD) {
                bestD = d;
                best = s.id();
            }
        }
        return best;
    }
}
