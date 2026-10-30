package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 已组装雷达天线索引。同舰未绑定走船坞就近；跨船必须显式世界距绑定。
 * 索引里的 shipId 只做初筛，选碟前按实时船号复核；客户端与服务端各一份，单人/局域网主机不互相覆盖。
 * 机载控制台只自动用本机（同一 VS 船）上的碟/阵面；地面、他舰只能显式绑定且碟上登记了本台。
 */
public final class AntennaIndex {

    public static final double MAX_BIND_BLOCKS = 48.0;
    /** ANT 列表可见：世界距。超出不出现在 GUI，只能输编号。 */
    public static final double WORLD_RANGE = 96.0;
    /** 输入呼号绑定 / 保持绑定的上限。 */
    public static final double REMOTE_RANGE = 10000.0;

    public record Entry(BlockPos pos, long shipId, String callsign) {}

    public record Nearby(BlockPos pos, long shipId, double distM, RadarAntennaBlockEntity ant) {}

    public record AesaNearby(BlockPos pos, long shipId, double distM, AesaArrayBlockEntity aesa) {}

    private static final Map<ResourceKey<Level>, Map<BlockPos, Entry>> BY_DIM = new ConcurrentHashMap<>();
    /** 客户端方块实体也会 upsert；单人/局域网主机同一 JVM，不能写进服务端那份。 */
    private static final Map<ResourceKey<Level>, Map<BlockPos, Entry>> BY_DIM_CLIENT = new ConcurrentHashMap<>();
    /** 控制台已拆、天线区块当时没在内存：天线下次 tick 再解绑。 */
    private static final Map<ResourceKey<Level>, ConcurrentHashMap<Long, Set<Long>>> PENDING_UNBIND =
            new ConcurrentHashMap<>();

    private AntennaIndex() {}

    public static void upsert(Level level, BlockPos pos, long shipId, boolean assembled) {
        upsert(level, pos, shipId, assembled, "");
    }

    public static void upsert(Level level, BlockPos pos, long shipId, boolean assembled, String callsign) {
        if (level == null || pos == null) return;
        BlockPos key = pos.immutable();
        Map<BlockPos, Entry> map = side(level).computeIfAbsent(level.dimension(), d -> new ConcurrentHashMap<>());
        if (!assembled) {
            map.remove(key);
            return;
        }
        map.put(key, new Entry(key, shipId, callsign == null ? "" : callsign));
    }

    public static void remove(Level level, BlockPos pos) {
        if (level == null || pos == null) return;
        Map<BlockPos, Entry> map = side(level).get(level.dimension());
        if (map != null) map.remove(pos.immutable());
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim != null) {
            BY_DIM.remove(dim);
            BY_DIM_CLIENT.remove(dim);
            PENDING_UNBIND.remove(dim);
        }
    }

    private static Map<ResourceKey<Level>, Map<BlockPos, Entry>> side(Level level) {
        return level.isClientSide ? BY_DIM_CLIENT : BY_DIM;
    }

    private static Map<BlockPos, Entry> dimMap(Level level) {
        return side(level).getOrDefault(level.dimension(), Collections.emptyMap());
    }

    /** 索引 shipId 可能过期（组装/放出/另一侧写入）；选碟前按坐标实时查船。 */
    private static boolean liveOnShip(Level level, BlockPos pos, long shipId) {
        return ScanContext.ownShipId(level, pos) == shipId;
    }

    public static Vec3 worldPos(Level level, BlockPos pos) {
        if (level == null || pos == null) return Vec3.ZERO;
        if (VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
            if (ship != null) {
                Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(
                        ship, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                if (w != null) return w;
            }
        }
        return Vec3.atCenterOf(pos);
    }

    public static boolean inWorldRange(Level level, BlockPos a, BlockPos b) {
        return inRange(level, a, b, WORLD_RANGE);
    }

    public static boolean inBindRange(Level level, BlockPos a, BlockPos b) {
        return inRange(level, a, b, REMOTE_RANGE);
    }

    public static boolean inRange(Level level, BlockPos a, BlockPos b, double range) {
        if (level == null || a == null || b == null) return false;
        return worldPos(level, a).distanceToSqr(worldPos(level, b)) <= range * range;
    }

    public static double worldDist(Level level, BlockPos a, BlockPos b) {
        if (level == null || a == null || b == null) return Double.POSITIVE_INFINITY;
        return worldPos(level, a).distanceTo(worldPos(level, b));
    }

    @Nullable
    public static RadarAntennaBlockEntity get(Level level, BlockPos pos) {
        if (level == null || pos == null) return null;
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof RadarAntennaBlockEntity ant ? ant : null;
    }

    /** 区块已在内存才取，绝不同步加载。 */
    @Nullable
    public static BlockEntity existingBlockEntity(Level level, BlockPos pos) {
        if (level == null || pos == null) return null;
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        if (level instanceof ServerLevel sl) {
            LevelChunk chunk = sl.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) return null;
            return chunk.getBlockEntity(pos);
        }
        if (!level.hasChunk(cx, cz)) return null;
        return level.getBlockEntity(pos);
    }

    @Nullable
    public static RadarAntennaBlockEntity getIfPresent(Level level, BlockPos pos) {
        BlockEntity be = existingBlockEntity(level, pos);
        return be instanceof RadarAntennaBlockEntity ant ? ant : null;
    }

    /**
     * 控制台被拆：天线在内存则立刻解绑；否则记下，等天线区块加载后再解。
     * 区块卸载不要走这里——绑定还在 NBT 里，船回来应保持。
     */
    public static void releaseConsole(Level level, BlockPos dish, BlockPos console) {
        if (level == null || dish == null || console == null) return;
        RadarAntennaBlockEntity ant = getIfPresent(level, dish);
        if (ant != null) {
            ant.unbindConsole(console);
            return;
        }
        if (existingBlockEntity(level, dish) instanceof AesaArrayBlockEntity aesa) {
            aesa.removeConsoleUser(console);
            return;
        }
        PENDING_UNBIND.computeIfAbsent(level.dimension(), d -> new ConcurrentHashMap<>())
                .computeIfAbsent(dish.asLong(), k -> ConcurrentHashMap.newKeySet())
                .add(console.asLong());
    }

    public static void drainPendingUnbinds(Level level, RadarAntennaBlockEntity ant) {
        if (level == null || ant == null || level.isClientSide) return;
        Set<Long> consoles = takePending(level, ant.getBlockPos());
        if (consoles == null) return;
        for (long packed : consoles) {
            ant.unbindConsole(BlockPos.of(packed));
        }
    }

    public static void drainPendingUnbinds(Level level, AesaArrayBlockEntity aesa) {
        if (level == null || aesa == null || level.isClientSide) return;
        Set<Long> consoles = takePending(level, aesa.getBlockPos());
        if (consoles == null) return;
        for (long packed : consoles) {
            aesa.removeConsoleUser(BlockPos.of(packed));
        }
    }

    @Nullable
    private static Set<Long> takePending(Level level, BlockPos dish) {
        ConcurrentHashMap<Long, Set<Long>> map = PENDING_UNBIND.get(level.dimension());
        if (map == null || map.isEmpty()) return null;
        Set<Long> consoles = map.remove(dish.asLong());
        return consoles == null || consoles.isEmpty() ? null : consoles;
    }

    /**
     * 未绑定：仅同舰 96 船坞格（或双方地面 48 格）就近。跨船绝不自动绑。
     * 别的控制台独占的碟跳过；搜索控制台不自动拿只给火控用的碟。
     * 机载控制台不在船上（实时船号 0）时不自动拿任何碟：地面碟只能显式绑定。
     */
    @Nullable
    public static RadarAntennaBlockEntity findForRadar(Level level, BlockPos radarPos, long shipId) {
        if (level == null || radarPos == null) return null;
        Map<BlockPos, Entry> map = dimMap(level);
        if (map.isEmpty()) return null;
        BlockEntity self = existingBlockEntity(level, radarPos);
        if (shipId == 0L && self instanceof AirborneRadarBlockEntity) return null;
        // 同舰就近：大船 CIC 到桅杆常超过 48 船坞格。地面不认 96，免得自动用上隔壁别人的碟。
        double r = shipId != 0L ? 96.0 : MAX_BIND_BLOCKS;
        double best = r * r;
        boolean searchConsole = isSearchConsole(self);
        BlockPos found = null;
        for (Entry e : map.values()) {
            if (e.shipId() != shipId) continue;
            if (e.pos().distSqr(radarPos) >= best) continue;
            if (!liveOnShip(level, e.pos(), shipId)) continue;
            RadarAntennaBlockEntity ant = getIfPresent(level, e.pos());
            if (ant == null) continue;
            if (ant.isExclusive() && !ant.isOwner(radarPos)) continue;
            if (searchConsole && fireControlOnly(level, ant, radarPos)) continue;
            double d = e.pos().distSqr(radarPos);
            if (d < best) {
                best = d;
                found = e.pos();
            }
        }
        return found == null ? null : getIfPresent(level, found);
    }

    /**
     * 有绑用绑（≤10km 世界距 + IFF + 碟上登记了本控制台）。同舰碟丢失才回退就近；跨船/远程断链保持 LOST。
     * 碟上没登记（蓝图复制出来的控制台、存船放出后坐标对不上）不算绑定，不能驱动原船的碟。
     */
    @Nullable
    public static RadarAntennaBlockEntity findAssignedOrAuto(Level level, BlockPos radarPos,
                                                             @Nullable BlockPos bound, long shipId) {
        if (bound != null) {
            if (getAesaIfPresent(level, bound) != null) return null;
            RadarAntennaBlockEntity ant = getIfPresent(level, bound);
            if (ant != null && inBindRange(level, radarPos, bound)
                    && !(ant.isExclusive() && !ant.isOwner(radarPos))
                    && registered(level, ant, radarPos)
                    && iffOk(level, radarPos, bound)) {
                return ant;
            }
            if (sameShipDish(level, radarPos, bound, shipId)) {
                return findForRadar(level, radarPos, shipId);
            }
            return null;
        }
        return findForRadar(level, radarPos, shipId);
    }

    /** 碟上是否登记了这台控制台（独占或共享）。客户端碟数据可能没同步，只在服务端判。 */
    private static boolean registered(Level level, RadarAntennaBlockEntity ant, BlockPos console) {
        if (!(level instanceof ServerLevel)) return true;
        return ant.isOwner(console) || ant.isShareUser(console);
    }

    /** 操作台核心是搜索雷达机，同样不自动拿只给火控用的碟。 */
    private static boolean isSearchConsole(@Nullable BlockEntity be) {
        AntennaBindOps.Kind k = AntennaBindOps.kindOf(be);
        return k == AntennaBindOps.Kind.SEARCH || k == AntennaBindOps.Kind.CONSOLE;
    }

    /** 碟上登记的控制台全是火控（独占 FC 已由独占规则挡掉）。区块没加载的用户不算火控。 */
    private static boolean fireControlOnly(Level level, RadarAntennaBlockEntity ant, BlockPos self) {
        List<BlockPos> users = ant.linkConsoles();
        boolean any = false;
        for (BlockPos p : users) {
            if (p.equals(self)) return false;
            if (!(existingBlockEntity(level, p) instanceof TrackingRadarBlockEntity)) return false;
            any = true;
        }
        return any;
    }

    /** 绑定目标是否本舰（或双方地面且船坞 48 格内）。他舰远程丢失不走这条。按坐标实时查船，不信索引。 */
    private static boolean sameShipDish(Level level, BlockPos radarPos, BlockPos bound, long shipId) {
        if (radarPos == null || bound == null) return false;
        long dishShip = ScanContext.ownShipId(level, bound);
        if (shipId != 0L) return dishShip == shipId;
        return dishShip == 0L && bound.distSqr(radarPos) <= MAX_BIND_BLOCKS * MAX_BIND_BLOCKS;
    }

    @Nullable
    public static BlockPos rfBlockOf(Level level, BlockPos console) {
        AesaArrayBlockEntity aesa = findAesaForConsole(level, console);
        if (aesa != null) return aesa.getBlockPos();
        RadarAntennaBlockEntity ant = findForConsole(level, console);
        if (ant == null || !ant.hasFeed()) return null;
        return ant.getBlockPos();
    }

    @Nullable
    public static AesaArrayBlockEntity getAesaIfPresent(Level level, BlockPos pos) {
        BlockEntity be = existingBlockEntity(level, pos);
        return be instanceof AesaArrayBlockEntity a && a.isAntennaAvailable() ? a : null;
    }

    /**
     * 仅机载控制台。未绑：同舰 48 格就近 AESA。已绑机械锅则不抢。
     * 已绑 AESA：本机阵面直接用；他舰/地面阵面须阵面上登记了本台（ANT 页显式绑过）+ 距离 + IFF。
     * 绑定坐标是绝对坐标，复制/放出的飞机会带着原机的坐标，不登记就会驱动别人的阵面。
     */
    @Nullable
    public static AesaArrayBlockEntity findAesaForConsole(Level level, BlockPos console) {
        if (level == null || console == null) return null;
        BlockEntity cbe = existingBlockEntity(level, console);
        if (!(cbe instanceof AirborneRadarBlockEntity)) return null;
        BlockPos bound = boundOf(level, console);
        long sid = ScanContext.ownShipId(level, console);
        if (bound != null) {
            AesaArrayBlockEntity aesa = getAesaIfPresent(level, bound);
            if (aesa != null && aesaBindHolds(level, console, bound, aesa, sid)) {
                return aesa;
            }
            if (getIfPresent(level, bound) != null) return null;
            if (sameShipDish(level, console, bound, sid)) {
                return findAesaOnShip(level, console, sid);
            }
            return null;
        }
        return findAesaOnShip(level, console, sid);
    }

    private static boolean aesaBindHolds(Level level, BlockPos console, BlockPos bound,
                                         AesaArrayBlockEntity aesa, long sid) {
        if (sid != 0L && liveOnShip(level, bound, sid)) return true;
        return inBindRange(level, console, bound)
                && (!(level instanceof ServerLevel) || aesa.isConsoleUser(console))
                && iffOk(level, console, bound);
    }

    /** 机载自动 AESA：只认本机（实时船号相同且非 0）48 船坞格内的阵面。 */
    @Nullable
    public static AesaArrayBlockEntity findAesaOnShip(Level level, BlockPos radarPos, long shipId) {
        if (level == null || radarPos == null || shipId == 0L) return null;
        Map<BlockPos, Entry> map = dimMap(level);
        if (map.isEmpty()) return null;
        double best = MAX_BIND_BLOCKS * MAX_BIND_BLOCKS;
        BlockPos found = null;
        for (Entry e : map.values()) {
            if (e.shipId() != shipId) continue;
            if (e.pos().distSqr(radarPos) >= best) continue;
            if (!liveOnShip(level, e.pos(), shipId)) continue;
            AesaArrayBlockEntity aesa = getAesaIfPresent(level, e.pos());
            if (aesa == null) continue;
            double d = e.pos().distSqr(radarPos);
            if (d < best) {
                best = d;
                found = e.pos();
            }
        }
        return found == null ? null : getAesaIfPresent(level, found);
    }

    public static List<AesaNearby> listNearbyAesa(Level level, BlockPos from) {
        List<AesaNearby> out = new ArrayList<>();
        if (level == null || from == null) return out;
        Map<BlockPos, Entry> map = dimMap(level);
        if (map.isEmpty()) return out;
        Vec3 origin = worldPos(level, from);
        double max = WORLD_RANGE * WORLD_RANGE;
        for (Entry e : map.values()) {
            Vec3 w = worldPos(level, e.pos());
            double d2 = origin.distanceToSqr(w);
            if (d2 > max) continue;
            AesaArrayBlockEntity aesa = getAesaIfPresent(level, e.pos());
            if (aesa == null) continue;
            out.add(new AesaNearby(e.pos(), e.shipId(), Math.sqrt(d2), aesa));
        }
        out.sort(Comparator.comparingDouble(AesaNearby::distM));
        return out;
    }

    /** 控制台此刻实际在用的碟/阵面（绑定或自动），ANT 页显示用。 */
    @Nullable
    public static BlockPos activeDishOf(Level level, BlockPos console) {
        AesaArrayBlockEntity aesa = findAesaForConsole(level, console);
        if (aesa != null) return aesa.getBlockPos();
        RadarAntennaBlockEntity ant = findForConsole(level, console);
        return ant == null ? null : ant.getBlockPos();
    }

    @Nullable
    public static RadarAntennaBlockEntity findForConsole(Level level, BlockPos console) {
        if (level == null || console == null) return null;
        BlockPos bound = boundOf(level, console);
        if (existingBlockEntity(level, console) instanceof com.yourname.radaraddon.block.entity.MissileWarningBlockEntity) {
            if (bound == null) return null;
            RadarAntennaBlockEntity ant = getIfPresent(level, bound);
            return ant != null && inBindRange(level, console, bound) && iffOk(level, console, bound)
                    && (!ant.isExclusive() || ant.isOwner(console))
                    && (ant.isOwner(console) || ant.isShareUser(console)) ? ant : null;
        }
        long sid = ScanContext.ownShipId(level, console);
        return findAssignedOrAuto(level, console, bound, sid);
    }

    @Nullable
    public static BlockPos boundOf(Level level, BlockPos console) {
        if (level == null || console == null) return null;
        BlockEntity be = existingBlockEntity(level, console);
        if (be instanceof com.yourname.radaraddon.block.entity.MissileWarningBlockEntity e) return e.getBoundAntennaPos();
        if (be instanceof SearchRadarBlockEntity s) return s.getBoundAntennaPos();
        if (be instanceof TrackingRadarBlockEntity t) return t.getBoundAntennaPos();
        if (be instanceof com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity a) {
            return a.getBoundAntennaPos();
        }
        if (be instanceof com.yourname.radaraddon.console.ConsoleCoreBlockEntity c) return c.getBoundAntennaPos();
        return null;
    }

    public static List<Nearby> listNearbyWorld(Level level, BlockPos from) {
        List<Nearby> out = new ArrayList<>();
        if (level == null || from == null) return out;
        Map<BlockPos, Entry> map = dimMap(level);
        if (map.isEmpty()) return out;
        Vec3 origin = worldPos(level, from);
        double max = WORLD_RANGE * WORLD_RANGE;
        for (Entry e : map.values()) {
            Vec3 w = worldPos(level, e.pos());
            double d2 = origin.distanceToSqr(w);
            if (d2 > max) continue;
            RadarAntennaBlockEntity ant = getIfPresent(level, e.pos());
            if (ant == null) continue;
            out.add(new Nearby(e.pos(), e.shipId(), Math.sqrt(d2), ant));
        }
        out.sort(Comparator.comparingDouble(Nearby::distM));
        return out;
    }

    @Nullable
    public static RadarAntennaBlockEntity findByCallsign(Level level, String code) {
        BlockPos pos = findPosByCallsign(level, code);
        return pos == null ? null : get(level, pos);
    }

    @Nullable
    public static BlockPos findPosByCallsign(Level level, String code) {
        if (level == null) return null;
        String want = AntennaBindOps.sanitizeCallsign(code);
        if (want.isEmpty()) return null;
        for (Entry e : entries(level)) {
            if (want.equalsIgnoreCase(e.callsign())) return e.pos();
        }
        return null;
    }

    public static boolean callsignTaken(Level level, String code, @Nullable BlockPos self) {
        if (level == null) return false;
        String want = AntennaBindOps.sanitizeCallsign(code);
        if (want.isEmpty()) return false;
        for (Entry e : entries(level)) {
            if (self != null && self.equals(e.pos())) continue;
            if (want.equalsIgnoreCase(e.callsign())) return true;
        }
        return false;
    }

    public static Iterable<Entry> entries(Level level) {
        if (level == null) return List.of();
        return dimMap(level).values();
    }

    private static boolean iffOk(Level level, BlockPos console, BlockPos dish) {
        if (!(level instanceof ServerLevel sl)) return true;
        return AntennaBindOps.iffAllows(sl, console, dish, null);
    }
}
