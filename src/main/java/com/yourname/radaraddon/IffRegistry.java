package com.yourname.radaraddon;

import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.debug.AgentDebugLog;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 敌我识别码：各舰输入同一 4 位数字即视为友军。
 * 由搜索/火控雷达「IFF 绑定」写入；按舰船 ID 广播，扫描时服务端比对。
 * 内存表是 {@link IffSavedData} 的缓存。玩家清码写 code 0 墓碑，不删条目。
 */
public final class IffRegistry {

    public static final int CODE_MIN = 0;
    public static final int CODE_MAX = 9999;

    private static final Map<ResourceKey<Level>, Map<Long, IffEntry>> CACHE = new ConcurrentHashMap<>();
    private static final Set<ResourceKey<Level>> LOADED = ConcurrentHashMap.newKeySet();
    private static final Map<ResourceKey<Level>, Map<Long, Integer>> TRANSIENT = new ConcurrentHashMap<>();
    private static final Set<String> CONFLICTS = ConcurrentHashMap.newKeySet();

    private IffRegistry() {}

    public static int clamp(int code) {
        if (code < CODE_MIN) return CODE_MIN;
        return Math.min(CODE_MAX, code);
    }

    /** 玩家改码。code==0 写墓碑，不删条目。 */
    public static void setByPlayer(ServerLevel level, long ship, int code, String source, @Nullable ServerPlayer player) {
        if (level == null || ship == 0L) return;
        if (com.yourname.radaraddon.eventplatform.air.EventAir.lockedCode(level, ship) != 0) return;
        code = clamp(code);
        String src = source == null ? "" : source;
        ensure(level);
        IffEntry entry = new IffEntry(code, src, level.getGameTime());
        cache(level).put(ship, entry);
        IffSavedData.get(level).put(ship, entry);
        String by = player == null ? "-" : player.getScoreboardName();
        AgentDebugLog.info("iff", "set",
                "iff set ship=" + ship + " code=" + code + " src=" + src + " by=" + by, "{}");
        IffShipDevices.notifyIfDiffer(level, ship, code, player);
    }

    /**
     * 读档 / 周期路径。已有条目（含墓碑）不写；无条目且方块码非 0 才写入。
     * 返回船码（墓碑为 0）。
     */
    public static int adopt(ServerLevel level, long ship, int blockCode, String source) {
        if (level == null || ship == 0L) return 0;
        int eventCode = com.yourname.radaraddon.eventplatform.air.EventAir.lockedCode(level, ship);
        if (eventCode != 0) return eventCode;
        blockCode = clamp(blockCode);
        ensure(level);
        IffEntry existing = cache(level).get(ship);
        if (existing != null) {
            if (blockCode != 0 && blockCode != existing.code && CONFLICTS.add(conflictKey(level, ship))) {
                AgentDebugLog.info("iff", "conflict",
                        "iff conflict ship=" + ship + " block=" + blockCode + " saved=" + existing.code
                                + " src=" + (source == null ? "" : source),
                        "{}");
            }
            return existing.code;
        }
        if (blockCode == 0) return 0;
        String src = source == null ? "" : source;
        IffEntry entry = new IffEntry(blockCode, src, level.getGameTime());
        cache(level).put(ship, entry);
        IffSavedData.get(level).put(ship, entry);
        return blockCode;
    }

    /** 僚机等非 VS 船键。只进内存，不写存档。 */
    public static void setTransient(ServerLevel level, long contactId, int code) {
        if (level == null || contactId == 0L) return;
        code = clamp(code);
        ResourceKey<Level> dim = level.dimension();
        if (dim == null) return;
        Map<Long, Integer> map = TRANSIENT.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
        if (code == 0) map.remove(contactId);
        else map.put(contactId, code);
    }

    public static int get(ServerLevel level, long shipId) {
        if (level == null || shipId == 0L) return 0;
        int eventCode = com.yourname.radaraddon.eventplatform.air.EventAir.lockedCode(level, shipId);
        if (eventCode != 0) return eventCode;
        ensure(level);
        IffEntry saved = cache(level).get(shipId);
        if (saved != null) return saved.code;
        Map<Long, Integer> trans = TRANSIENT.get(level.dimension());
        if (trans == null) return 0;
        return trans.getOrDefault(shipId, 0);
    }

    /** 双方均设非零码且相同，或 TAOV 本队雇佣/友军 AI → 友军 */
    public static boolean isFriend(ServerLevel level, long ownShipId, long otherShipId) {
        if (ownShipId == 0L || otherShipId == 0L || ownShipId == otherShipId) return false;
        int a = get(level, ownShipId);
        int b = get(level, otherShipId);
        if (a != 0 && a == b) return true;
        return TaovAllyIff.isAlly(level, ownShipId, otherShipId);
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim == null) return;
        CACHE.remove(dim);
        LOADED.remove(dim);
        TRANSIENT.remove(dim);
        String prefix = dim + "#";
        CONFLICTS.removeIf(k -> k.startsWith(prefix));
    }

    private static void ensure(ServerLevel level) {
        ResourceKey<Level> dim = level.dimension();
        if (dim == null || LOADED.contains(dim)) return;
        synchronized (IffRegistry.class) {
            if (LOADED.contains(dim)) return;
            Map<Long, IffEntry> map = new ConcurrentHashMap<>();
            IffSavedData.get(level).copyInto(map);
            CACHE.put(dim, map);
            LOADED.add(dim);
        }
    }

    private static Map<Long, IffEntry> cache(ServerLevel level) {
        return CACHE.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
    }

    private static String conflictKey(ServerLevel level, long ship) {
        return level.dimension() + "#" + ship;
    }
}
