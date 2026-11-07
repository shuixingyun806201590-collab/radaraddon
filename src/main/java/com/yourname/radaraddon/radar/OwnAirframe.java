package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.blueprint.BlueprintControlCraft;
import com.yourname.radaraddon.sensor.AirframeGraph;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 本机机体 = 主船 + ControlCraft 伺服/铰接/滑块、Clockwork 物理轴承带出的附属船。
 * 雷达本机排除以前只认雷达所在船的 id；襟翼、舵面是别的 id，低速时被 16 m 最小距离挡住，
 * 高速时位置滞后、铰接拉伸后越过最小距离，就被自己的雷达扫成目标并锁上。
 * <p>
 * 只读已加载区块里已有的方块实体，按维度每 {@link #REFRESH_TICKS} 重建一次连接图。仅服务端主线程。
 */
public final class OwnAirframe {
    public static final long REFRESH_TICKS = 40L;
    /** 船坞 AABB 超过这么多区块的异常船不扫，避免一次重建卡服。 */
    private static final int MAX_CHUNKS_PER_SHIP = 64;

    private static final Map<ResourceKey<Level>, AirframeGraph> GRAPHS = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Long> BUILT = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Boolean> CONNECTOR = new ConcurrentHashMap<>();

    private OwnAirframe() {}

    /** own 所在机体全部 id（含 own）；own≤0 返回空。 */
    public static long[] members(ServerLevel level, long ownShipId) {
        if (ownShipId <= 0L) return AirframeGraph.NONE;
        if (level == null || !VS2ReflectionHelper.isVS2Present()) return new long[]{ownShipId};
        try {
            return graph(level).members(ownShipId);
        } catch (Throwable t) {
            return new long[]{ownShipId};
        }
    }

    public static boolean isOwn(ServerLevel level, long ownShipId, long otherId) {
        if (otherId == 0L || ownShipId <= 0L) return false;
        if (otherId == ownShipId) return true;
        return AirframeGraph.contains(members(level, ownShipId), otherId);
    }

    /** Stable parent hull ID for the observed mechanical group, or this hull when unlinked. */
    public static long representative(ServerLevel level,long shipId) {
        if(shipId<=0||!VsPhysics.isLiveLevel(level)||!VS2ReflectionHelper.isVS2Present())return shipId;
        try {return graph(level).representative(shipId);}
        catch(RuntimeException | LinkageError unavailable){return shipId;}
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim == null) return;
        GRAPHS.remove(dim);
        BUILT.remove(dim);
    }

    private static AirframeGraph graph(ServerLevel level) {
        ResourceKey<Level> dim = level.dimension();
        long gt = level.getGameTime();
        Long at = BUILT.get(dim);
        AirframeGraph g = GRAPHS.get(dim);
        if (g != null && at != null && gt >= at && gt - at < REFRESH_TICKS) return g;
        g = build(level);
        GRAPHS.put(dim, g);
        BUILT.put(dim, gt);
        return g;
    }

    private static AirframeGraph build(ServerLevel level) {
        AirframeGraph g = new AirframeGraph();
        for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
            long sid = VS2ReflectionHelper.getShipId(ship);
            if (sid <= 0L) continue;
            AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
            if (yard == null) continue;
            ServerLevel yl = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
            if (yl == null) yl = level;
            int cx0 = Mth.floor(yard.minX) >> 4;
            int cx1 = Mth.floor(yard.maxX) >> 4;
            int cz0 = Mth.floor(yard.minZ) >> 4;
            int cz1 = Mth.floor(yard.maxZ) >> 4;
            if ((long) (cx1 - cx0 + 1) * (cz1 - cz0 + 1) > MAX_CHUNKS_PER_SHIP) continue;
            for (int cx = cx0; cx <= cx1; cx++) {
                for (int cz = cz0; cz <= cz1; cz++) {
                    LevelChunk ch = yl.getChunkSource().getChunkNow(cx, cz);
                    if (ch == null) continue;
                    for (BlockEntity be : ch.getBlockEntities().values()) {
                        long child = companionOf(be);
                        if (child > 0L && child != sid && VsPhysics.shipId(VsPhysics.shipAt(yl,be.getBlockPos()))==sid)
                            g.link(sid, child);
                    }
                }
            }
        }
        return g;
    }

    private static long companionOf(BlockEntity be) {
        if (be == null) return -1L;
        if (CONNECTOR.computeIfAbsent(be.getClass(), c -> BlueprintControlCraft.looksLikeShipConnector(be))) {
            return BlueprintControlCraft.readCompanionShipId(be);
        }
        if (BlueprintControlCraft.looksLikeShiptraptionController(be)) {
            return BlueprintControlCraft.readConnectedShipId(be);
        }
        return -1L;
    }
}
