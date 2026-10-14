package com.yourname.radaraddon.vs2;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * 一次射线调用期内记住最近一列已加载区块。缺列也记住，避免同列逐格再问。
 * 调用结束即丢掉区块引用，不交给后台，也不跨 tick 持有。
 */
public final class ShipRayQuery implements AutoCloseable {

    private static final ThreadLocal<ShipRayQuery> ACTIVE = new ThreadLocal<>();

    private Level level;
    private int cx;
    private int cz;
    private LevelChunk chunk;
    private boolean cached;
    private int depth;

    private ShipRayQuery() {}

    public static ShipRayQuery open() {
        ShipRayQuery query = ACTIVE.get();
        if (query == null) {
            query = new ShipRayQuery();
            ACTIVE.set(query);
        }
        query.depth++;
        return query;
    }

    public static LevelChunk chunk(Level level, int cx, int cz) {
        ShipRayQuery query = ACTIVE.get();
        if (query == null || query.depth <= 0) return null;
        return query.lookup(level, cx, cz);
    }

    public static boolean active() {
        ShipRayQuery query = ACTIVE.get();
        return query != null && query.depth > 0;
    }

    @Override
    public void close() {
        depth--;
        if (depth > 0) return;
        depth = 0;
        level = null;
        chunk = null;
        cached = false;
        ACTIVE.remove();
    }

    private LevelChunk lookup(Level world, int columnX, int columnZ) {
        if (cached && level == world && cx == columnX && cz == columnZ) return chunk;
        level = world;
        cx = columnX;
        cz = columnZ;
        cached = true;
        chunk = fetch(world, columnX, columnZ);
        return chunk;
    }

    static LevelChunk fetch(Level world, int columnX, int columnZ) {
        if (world instanceof ServerLevel server) {
            return server.getChunkSource().getChunkNow(columnX, columnZ);
        }
        if (!world.getChunkSource().hasChunk(columnX, columnZ)) return null;
        return world.getChunk(columnX, columnZ);
    }
}
