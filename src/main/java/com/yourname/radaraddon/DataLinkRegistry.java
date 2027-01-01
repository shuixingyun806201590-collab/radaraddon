package com.yourname.radaraddon;

import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

/**
 * 搜索 / 机载雷达对外广播的数据链。火控按呼号绑定，同舰搜索优先。
 */
public class DataLinkRegistry {
    public static final int LIVE_TICKS = 200;
    public static final int CLEANUP_TICKS = 400;
    public static final int MAX_DIR = 8;

    public enum Kind {
        SEARCH, AIRBORNE
    }

    private static final Map<ResourceKey<Level>, Map<String, DataLinkEntry>> REGISTRY = new ConcurrentHashMap<>();

    public record DataLinkEntry(
            BlockPos radarPos,
            long updateTick,
            List<Long> targetShipIds,
            Set<Long> radarSourceIds,
            boolean active,
            Kind kind,
            long shipId,
            String callsign,
            int iffCode
    ) {}

    public record ChannelInfo(
            String channel,
            String callsign,
            Kind kind,
            int contacts,
            boolean sameShip,
            double distance
    ) {}

    public static void register(ServerLevel level, BlockPos radarPos, List<Long> targetShipIds) {
        register(level, radarPos, targetShipIds, Collections.emptySet());
    }

    public static void register(ServerLevel level, BlockPos radarPos, List<Long> targetShipIds, Set<Long> radarSourceIds) {
        register(level, radarPos, targetShipIds, radarSourceIds, Kind.SEARCH, 0L,
                defaultCallsign(Kind.SEARCH, radarPos));
    }

    public static void register(ServerLevel level, BlockPos radarPos, List<Long> targetShipIds, Set<Long> radarSourceIds,
                                Kind kind, long shipId, String callsign) {
        register(level, radarPos, targetShipIds, radarSourceIds, kind, shipId, callsign, 0);
    }

    public static void register(ServerLevel level, BlockPos radarPos, List<Long> targetShipIds, Set<Long> radarSourceIds,
                                Kind kind, long shipId, String callsign, int iffCode) {
        if (level == null || radarPos == null) return;
        String channel = generateChannelName(level, radarPos);
        String cs = sanitizeCallsign(callsign);
        if (cs.isEmpty()) cs = defaultCallsign(kind, radarPos);
        REGISTRY.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>())
                .put(channel, new DataLinkEntry(
                        radarPos.immutable(),
                        level.getGameTime(),
                        new ArrayList<>(targetShipIds != null ? targetShipIds : List.of()),
                        new HashSet<>(radarSourceIds != null ? radarSourceIds : Set.of()),
                        true,
                        kind == null ? Kind.SEARCH : kind,
                        shipId,
                        cs,
                        iffCode));
    }

    /** 同舰可链；跨船须双方 IFF 均非 0 且相同。OP 可绕过。IFF=0 不开放远程链。 */
    public static boolean linkAllows(ServerLevel level, BlockPos receiver, long receiverShip,
                                     int receiverIff, DataLinkEntry entry, boolean op) {
        if (entry == null) return false;
        if (op) return true;
        if (receiverShip != 0L && receiverShip == entry.shipId()) return true;
        int rx = receiverIff != 0 ? receiverIff : IffRegistry.get(level, receiverShip);
        if (rx == 0) rx = radarIff(level, receiver);
        return rx != 0 && rx == transmitterIff(level, entry, null);
    }

    private static int radarIff(ServerLevel level, BlockPos pos) {
        var be = ExistingBlockEntities.get(level, pos);
        if (be instanceof TrackingRadarBlockEntity t) return t.getIffCode();
        if (be instanceof SearchRadarBlockEntity s) return s.getIffCode();
        return 0;
    }

    private static int transmitterIff(ServerLevel level, DataLinkEntry entry, Map<DataLinkEntry, Integer> codes) {
        if (entry.iffCode() != 0) return entry.iffCode();
        Integer known = codes == null ? null : codes.get(entry);
        if (known != null) return known;
        int tx = IffRegistry.get(level, entry.shipId());
        if (tx == 0 && ExistingBlockEntities.get(level, entry.radarPos()) instanceof SearchRadarBlockEntity s) {
            tx = s.getIffCode();
        }
        if (codes != null) codes.put(entry, tx); // Cache misses too, only for the current frame.
        return tx;
    }

    public static void unregister(ServerLevel level, BlockPos radarPos) {
        String channel = generateChannelName(level, radarPos);
        Map<String, DataLinkEntry> map = REGISTRY.get(level.dimension());
        if (map != null) map.remove(channel);
    }

    public static DataLinkEntry getEntry(ServerLevel level, String channel) {
        Map<String, DataLinkEntry> map = REGISTRY.get(level.dimension());
        return map == null ? null : map.get(channel);
    }

    public static boolean isLive(ServerLevel level, DataLinkEntry entry) {
        return level != null && entry != null && level.getGameTime() - entry.updateTick() <= LIVE_TICKS;
    }

    public static String findNearestChannel(ServerLevel level, BlockPos pos, double maxDist) {
        long sid = 0L;
        if (com.yourname.radaraddon.vs2.VS2ReflectionHelper.isVS2Present()) {
            Object ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(level, pos);
            if (ship != null) sid = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ship);
        }
        List<ChannelInfo> list = snapshot(level, pos, sid);
        if (maxDist > 0) {
            list.removeIf(c -> c.distance > maxDist);
        }
        return list.isEmpty() ? "" : list.get(0).channel();
    }

    public static String findBestAutoChannel(ServerLevel level, BlockPos fcrPos, long fcrShipId) {
        List<ChannelInfo> list = snapshot(level, fcrPos, fcrShipId);
        for (ChannelInfo c : list) {
            if (c.sameShip() && c.kind() == Kind.SEARCH) return c.channel();
        }
        for (ChannelInfo c : list) {
            if (c.sameShip()) return c.channel();
        }
        for (ChannelInfo c : list) {
            if (c.kind() == Kind.SEARCH) return c.channel();
        }
        return list.isEmpty() ? "" : list.get(0).channel();
    }

    public static void cleanup(ServerLevel level) {
        Map<String, DataLinkEntry> map = REGISTRY.get(level.dimension());
        if (map == null) return;
        long now = level.getGameTime();
        map.entrySet().removeIf(e -> now - e.getValue().updateTick() > CLEANUP_TICKS);
    }

    public static List<ChannelInfo> findAvailableChannels(ServerLevel level, BlockPos pos, double maxDist) {
        long sid = 0L;
        if (com.yourname.radaraddon.vs2.VS2ReflectionHelper.isVS2Present()) {
            Object ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(level, pos);
            if (ship != null) sid = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ship);
        }
        List<ChannelInfo> list = snapshot(level, pos, sid);
        if (maxDist > 0) list.removeIf(c -> c.distance > maxDist);
        return list;
    }

    public static List<ChannelInfo> snapshot(ServerLevel level, BlockPos fromPos, long fromShipId) {
        Map<String, DataLinkEntry> map = REGISTRY.get(level.dimension());
        if (map == null || map.isEmpty()) return new ArrayList<>();
        int fromIff = radarIff(level, fromPos);
        if (fromIff == 0) fromIff = IffRegistry.get(level, fromShipId);
        return directory(level, fromPos, fromShipId, fromIff, map, null);
    }

    private static List<ChannelInfo> directory(ServerLevel level, BlockPos fromPos, long fromShipId,
                                                int fromIff, Map<String, DataLinkEntry> map, Map<DataLinkEntry, Integer> codes) {
        Vec3 origin = null;
        List<ChannelInfo> result = new ArrayList<>();
        for (Map.Entry<String, DataLinkEntry> e : map.entrySet()) {
            DataLinkEntry entry = e.getValue();
            if (!isLive(level, entry)) continue;
            if (entry.radarPos().equals(fromPos)) continue;
            boolean same = fromShipId != 0L && fromShipId == entry.shipId();
            if (!same && (fromIff == 0 || fromIff != transmitterIff(level, entry, codes))) continue;
            if (origin == null) origin = VsShipCache.getRadarWorldPos(level, fromPos);
            Vec3 other = VsShipCache.getRadarWorldPos(level, entry.radarPos());
            double dist = origin.distanceTo(other);
            result.add(new ChannelInfo(
                    e.getKey(),
                    entry.callsign(),
                    entry.kind(),
                    entry.targetShipIds().size(),
                    same,
                    dist));
        }
        result.sort(Comparator
                .comparing((ChannelInfo c) -> !c.sameShip())
                .thenComparing(c -> c.kind() != Kind.SEARCH)
                .thenComparingDouble(ChannelInfo::distance));
        if (result.size() > MAX_DIR) {
            return new ArrayList<>(result.subList(0, MAX_DIR));
        }
        return result;
    }

    /** One scan only. Share the transmitter checks, never the receiver's position or intel. */
    public static BiFunction<BlockPos, Long, Set<Long>> campaignLinks(ServerLevel level, long ownShip, Vec3 origin) {
        Map<String, DataLinkEntry> map = REGISTRY.get(level.dimension());
        if (map == null || map.isEmpty()) return (pos, ship) -> Set.of();
        Map<DataLinkEntry, Integer> codes = map.size() > MAX_DIR ? new IdentityHashMap<>() : null;
        Map<Integer, List<DataLinkEntry>> sources = new HashMap<>();
        for (DataLinkEntry entry : map.values()) {
            if (entry.shipId() != ownShip || !entry.active() || entry.targetShipIds().isEmpty() || !isLive(level, entry)) continue;
            if (!(VsShipCache.getRadarWorldPos(level, entry.radarPos()).distanceToSqr(origin) < 16)) continue;
            int tx = transmitterIff(level, entry, codes);
            if (tx == 0) continue;
            sources.computeIfAbsent(tx, k -> new ArrayList<>()).add(entry);
        }
        if (sources.isEmpty()) return (pos, ship) -> Set.of();
        return (pos, ship) -> campaignTargets(level, pos, ship, sources, map, codes);
    }

    /** Player positions are for directory ranking only. A remote player needs their own vessel's IFF. */
    private static Set<Long> campaignTargets(ServerLevel level, BlockPos playerPos, long ship,
                                             Map<Integer, List<DataLinkEntry>> sources, Map<String, DataLinkEntry> map,
                                             Map<DataLinkEntry, Integer> codes) {
        if (ship == 0) return Set.of();
        int rx = IffRegistry.get(level, ship);
        List<DataLinkEntry> matches = sources.get(rx);
        if (rx == 0 || matches == null) return Set.of();
        Set<Long> targets = new HashSet<>();
        // Ranking can only exclude an otherwise eligible transmitter if the directory can overflow.
        if (map.size() <= MAX_DIR) {
            for (DataLinkEntry entry : matches) {
                if (!entry.radarPos().equals(playerPos)) targets.addAll(entry.targetShipIds());
            }
        } else {
            for (ChannelInfo channel : directory(level, playerPos, ship, rx, map, codes)) {
                DataLinkEntry entry = map.get(channel.channel());
                if (entry != null && matches.contains(entry)) targets.addAll(entry.targetShipIds());
            }
        }
        return targets;
    }

    /** 只读内存 registry，不加载远程天线区块。 */
    public static boolean shipHasLiveSearch(ServerLevel level, long shipId) {
        if (level == null || shipId == 0L) return false;
        Map<String, DataLinkEntry> map = REGISTRY.get(level.dimension());
        if (map == null || map.isEmpty()) return false;
        for (DataLinkEntry e : map.values()) {
            if (e.kind() != Kind.SEARCH) continue;
            if (e.shipId() != shipId) continue;
            if (isLive(level, e)) return true;
        }
        return false;
    }

    public static String searchCallsign(ServerLevel level, long shipId) {
        if (level == null || shipId == 0L) return "";
        Map<String, DataLinkEntry> map = REGISTRY.get(level.dimension());
        if (map == null || map.isEmpty()) return "";
        for (DataLinkEntry e : map.values()) {
            if (e.kind() != Kind.SEARCH) continue;
            if (e.shipId() != shipId) continue;
            if (!isLive(level, e)) continue;
            if (e.callsign() != null && !e.callsign().isEmpty()) return e.callsign();
        }
        return "";
    }

    public static List<String> getAllChannels(ServerLevel level) {
        Map<String, DataLinkEntry> map = REGISTRY.get(level.dimension());
        if (map == null) return Collections.emptyList();
        return new ArrayList<>(map.keySet());
    }

    public static String generateChannelName(ServerLevel level, BlockPos pos) {
        return "DL_" + level.dimension().location().toString().replace(':', '_')
                + "_" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ();
    }

    public static String defaultCallsign(Kind kind, BlockPos pos) {
        int h = pos.getX() * 734287 + pos.getY() * 9973 + pos.getZ() * 131;
        String hex = String.format("%03X", Math.abs(h) % 0x1000);
        return (kind == Kind.AIRBORNE ? "A" : "S") + hex;
    }

    public static String sanitizeCallsign(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9\\-]", "");
        if (s.length() > 8) s = s.substring(0, 8);
        if (s.length() < 2) return "";
        return s;
    }

    public static String displayName(ServerLevel level, String channel) {
        DataLinkEntry e = getEntry(level, channel);
        if (e != null && e.callsign() != null && !e.callsign().isEmpty()) return e.callsign();
        return getShortName(channel);
    }

    /** 旧版坐标尾号；新频道优先用呼号。 */
    public static String getShortName(String fullChannel) {
        if (fullChannel == null || fullChannel.isEmpty()) return "";
        int last = fullChannel.lastIndexOf('_');
        if (last == -1) return fullChannel;
        int second = fullChannel.lastIndexOf('_', last - 1);
        if (second == -1) return fullChannel;
        String xPart = fullChannel.substring(second + 1, last);
        String zPart = fullChannel.substring(last + 1);
        return suffix(xPart) + "-" + suffix(zPart);
    }

    private static String suffix(String s) {
        if (s.length() > 3) return s.substring(s.length() - 3);
        return s;
    }

    public static String findFullChannelByShortName(ServerLevel level, String shortName) {
        if (shortName == null || shortName.isBlank()) return null;
        String want = shortName.trim();
        Map<String, DataLinkEntry> map = REGISTRY.get(level.dimension());
        if (map == null) return null;
        for (Map.Entry<String, DataLinkEntry> e : map.entrySet()) {
            if (!isLive(level, e.getValue())) continue;
            if (want.equalsIgnoreCase(e.getValue().callsign())) return e.getKey();
            if (want.equalsIgnoreCase(getShortName(e.getKey()))) return e.getKey();
            if (want.equals(e.getKey())) return e.getKey();
        }
        return null;
    }
}
