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
 */
final class ChunkScanCaller implements Function<Stream<StackWalker.StackFrame>, Integer> {
    static final int OTHER = 0, TICK_CHUNKS = 1, VS_TERRAIN = 2;
    private static final int DEPTH = 16;
    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final ChunkScanCaller INSTANCE = new ChunkScanCaller();

    private ChunkScanCaller() {}

    static int classify() {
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
