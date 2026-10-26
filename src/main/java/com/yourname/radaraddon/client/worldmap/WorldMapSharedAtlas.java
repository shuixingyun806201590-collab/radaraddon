package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.gps.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.Connection;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Client bridge for the server's shared explored map. It never uploads client terrain or player discoveries. */
public final class WorldMapSharedAtlas {
    private static final int MAX_READY = 8192, MAX_CACHE = 256;
    private static final long FRESH_NANOS = 5_000_000_000L, TIMEOUT_NANOS = 15_000_000_000L;
    private static final ArrayDeque<GpsAtlasSample> READY = new ArrayDeque<>();
    private static final Map<GpsMapTileKey, WorldMapAtlasPending> PENDING = new HashMap<>();
    private static final LinkedHashMap<GpsMapTileKey, WorldMapAtlasCache> CACHE = new LinkedHashMap<>(32, .75f, true);
    private static ClientLevel owner;
    private static Connection connection;
    private static String dimension = "";
    private static long token = System.nanoTime(), cooldownUntil;
    private static boolean unavailable;
    private static String status = "公共地图：等待服务器";

    private WorldMapSharedAtlas() {}

    public static void onLogout() {
        owner = null;
        connection = null;
        dimension = "";
        token++;
        cooldownUntil = 0;
        unavailable = false;
        READY.clear();
        PENDING.clear();
        CACHE.clear();
        status = "公共地图：等待服务器";
    }

    public static String status() { return status; }
    public static boolean unavailable() { return unavailable; }

    public static void tick(Minecraft mc, ClientLevel level) {
        Connection current = mc.getConnection() == null ? null : mc.getConnection().getConnection();
        if (level == null || mc.level != level || current == null) {
            if (owner != null || connection != null) onLogout();
            return;
        }
        String currentDimension = level.dimension().location().toString();
        if (owner != level || connection != current || !dimension.equals(currentDimension)) {
            onLogout();
            owner = level;
            connection = current;
            dimension = currentDimension;
        }
        long now = System.nanoTime();
        if (!GpsMapNetwork.present(current)) {
            unavailable = true;
            status = "公共地图：服务器未提供共享地图";
            return;
        }
        if (unavailable && now >= cooldownUntil) unavailable = false;
        if (PENDING.entrySet().removeIf(entry -> now - entry.getValue().sentAt() > TIMEOUT_NANOS)) {
            cooldownUntil = now + 2_000_000_000L;
            status = "公共地图：响应超时，稍后重试";
        }
    }

    /** True means queued or still fresh. Expired cache entries always recheck the server's revision. */
    public static boolean request(Minecraft mc, ClientLevel level, int wx, int wz, int step) {
        tick(mc, level);
        if (owner == null || owner != level || !GpsMapRules.step(step)) return false;
        if (!GpsMapNetwork.present(connection)) {
            unavailable = true;
            status = "公共地图：服务器未提供共享地图";
            return false;
        }
        int x = GpsAtlasRules.origin(wx, step), z = GpsAtlasRules.origin(wz, step);
        if (!GpsAtlasRules.tile(x, z, step)) return false;
        GpsMapTileKey key = new GpsMapTileKey(x, z, step);
        if (PENDING.containsKey(key)) return true;
        long now = System.nanoTime();
        WorldMapAtlasCache cached = CACHE.get(key);
        if (cached != null && now - cached.checkedAt < FRESH_NANOS) return replay(key, cached, now);
        if (now < cooldownUntil || PENDING.size() >= GpsMapRules.MAX_CLIENT_PENDING
                || READY.size() > MAX_READY - GpsAtlasRules.SAMPLES) return false;
        long requestToken = ++token, revision = cached == null ? 0 : cached.revision;
        PENDING.put(key, new WorldMapAtlasPending(requestToken, now, revision));
        try {
            GpsMapNetwork.send(new GpsAtlasRequestPacket(requestToken, x, z, step, revision));
        } catch (RuntimeException disconnected) {
            PENDING.remove(key);
            cooldownUntil = now + 2_000_000_000L;
            status = "公共地图：连接不可用，稍后重试";
            return false;
        }
        unavailable = false;
        status = "公共地图：同步已探索区域";
        return true;
    }

    public static GpsAtlasSample poll() {
        if (!currentOwner()) { onLogout(); return null; }
        return READY.pollFirst();
    }

    private static boolean currentOwner() {
        Minecraft mc = Minecraft.getInstance();
        return owner != null && mc.level == owner && mc.getConnection() != null
                && mc.getConnection().getConnection() == connection
                && dimension.equals(owner.dimension().location().toString());
    }

    /** SafeClientDispatch invokes this on the client thread; the response is never accepted without its exact request. */
    public static void accept(GpsAtlasResponsePacket reply) {
        if (!currentOwner() || !dimension.equals(reply.dimension())) return;
        GpsMapTileKey key = new GpsMapTileKey(reply.x(), reply.z(), reply.step());
        WorldMapAtlasPending pending = PENDING.get(key);
        if (pending == null || pending.token() != reply.session()) return;
        PENDING.remove(key);
        long now = System.nanoTime();
        if (now - pending.sentAt() > TIMEOUT_NANOS) {
            cooldownUntil = now + 2_000_000_000L;
            status = "公共地图：响应已过期，稍后重试";
            return;
        }
        if (reply.status() == GpsAtlasRules.UNCHANGED) {
            WorldMapAtlasCache cached = CACHE.get(key);
            if (cached == null || cached.revision != reply.revision()
                    || pending.knownRevision() == 0 || pending.knownRevision() != reply.revision()) {
                CACHE.remove(key);
                status = "公共地图：重新获取此区域";
                return;
            }
            cached.checkedAt = now;
            unavailable = false;
            replay(key, cached, now);
            return;
        }
        if (reply.status() != GpsMapRules.OK) {
            unavailable = reply.status() == GpsMapRules.UNSUPPORTED || reply.status() == GpsMapRules.FAILED;
            status = switch (reply.status()) {
                case GpsMapRules.UNSUPPORTED -> "公共地图：此服务器未提供共享地图";
                case GpsMapRules.BUSY -> "公共地图：服务器忙，稍后重试";
                case GpsMapRules.OUTSIDE -> "公共地图：此区域暂不可用";
                default -> "公共地图：暂时无法读取，稍后重试";
            };
            cooldownUntil = now + (reply.status() == GpsMapRules.BUSY ? 2_000_000_000L : 15_000_000_000L);
            return;
        }
        WorldMapAtlasCache fresh = new WorldMapAtlasCache(reply.revision(), now, reply.colors(), reply.heights(), reply.quality());
        CACHE.put(key, fresh);
        while (CACHE.size() > MAX_CACHE) CACHE.remove(CACHE.keySet().iterator().next());
        unavailable = false;
        replay(key, fresh, now);
    }

    private static boolean replay(GpsMapTileKey key, WorldMapAtlasCache cached, long now) {
        if (cached.queuedAt != 0 && now - cached.queuedAt < 1_000_000_000L) return true;
        int count = 0;
        for (byte quality : cached.quality) if (quality == GpsTileData.OBSERVED) count++;
        if (READY.size() + count > MAX_READY) {
            status = "公共地图：正在更新显示";
            return false;
        }
        for (int i = 0; i < GpsAtlasRules.SAMPLES; i++) {
            if (cached.quality[i] != GpsTileData.OBSERVED) continue;
            READY.addLast(new GpsAtlasSample(key.x() + (i % GpsAtlasRules.GRID) * key.step(),
                    key.z() + (i / GpsAtlasRules.GRID) * key.step(), key.step(),
                    cached.colors[i], cached.heights[i], GpsTileData.OBSERVED));
        }
        cached.queuedAt = now;
        status = count == 0 ? "公共地图：此区域尚未探索" : "公共地图：已同步服务器实测地图";
        return true;
    }
}
