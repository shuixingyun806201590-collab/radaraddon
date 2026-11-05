package com.yourname.radaraddon.world;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;

import java.util.Iterator;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Who asked ChunkMap.getChunks (PERF-1): vanilla ServerChunkCache.tickChunks, VS 2.3's ServerLevel postTick (through its
 * ChunkMapAccessor.callGetChunks invoker, both seen in spark w3zWH1LOrx), or anyone else, who keeps vanilla's answer.
 * Frames of ChunkMap itself (our handler, getChunks, the invoker) and of the index are skipped; the first other frame
 * decides. Method names match dev and SRG names and wrapped copies (prefix / suffix). A few microseconds, twice a tick
 * per dimension. Top-level, no lambda (chunk tick path).
 * <p>
 * PERF-2b (spark 11-03: the walk was 1.03 % of the busy server thread): tickChunks' own call is marked instead
 * ({@link #mark} just before it, {@link #unmark} just after, by mixin.perf.MixinServerChunkCacheScanMark), per thread and per
 * ChunkMap, and taken by the first getChunks of that map on that thread. Only unmarked calls are walked.
 */
final class ChunkScanCaller implements Function<Stream<StackWalker.StackFrame>, Integer> {
    static final int OTHER = 0, TICK_CHUNKS = 1, VS_TERRAIN = 2;
    private static final int DEPTH = 16;
    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final ChunkScanCaller INSTANCE = new ChunkScanCaller();
    /** The ChunkMap whose getChunks tickChunks is calling on this thread right now; null outside that call. */
    private static final ThreadLocal<ChunkMap> MARK = new ThreadLocal<>();
    private static volatile long walks;

    private ChunkScanCaller() {}

    static void mark(ChunkMap map) {
        MARK.set(map);
    }

    static void unmark() {
        if (MARK.get() != null) MARK.remove();
    }

    /** True (and the mark gone) when tickChunks marked this map's getChunks on this thread. */
    static boolean take(ChunkMap map) {
        ChunkMap marked = MARK.get();
        if (marked == null) return false;
        MARK.remove();
        return marked == map;
    }

    static long walks() {
        return walks;
    }

    static int classify() {
        walks++;
        try {
            Integer kind = WALKER.walk(INSTANCE);
            return kind == null ? OTHER : kind;
        } catch (Throwable t) {
            return OTHER;
        }
    }

    @Override
    public Integer apply(Stream<StackWalker.StackFrame> frames) {
        Iterator<StackWalker.StackFrame> it = frames.limit(DEPTH).iterator();
        boolean invoker = false;
        while (it.hasNext()) {
            StackWalker.StackFrame frame = it.next();
            Class<?> owner = frame.getDeclaringClass();
            if (owner == ChunkScanCaller.class || owner == ChunkHolderIndex.class) continue;
            String name = frame.getMethodName();
            if (owner == ChunkMap.class) {
                if (name.startsWith("callGetChunks")) invoker = true;
                continue;
            }
            if (owner == ServerChunkCache.class) {
                return name.startsWith("m_8490_") || name.startsWith("tickChunks") ? TICK_CHUNKS : OTHER;
            }
            if (owner == ServerLevel.class) {
                return invoker && name.endsWith("$postTick") ? VS_TERRAIN : OTHER;
            }
            return OTHER;
        }
        return OTHER;
    }
}
