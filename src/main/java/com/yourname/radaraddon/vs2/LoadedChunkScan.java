package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.world.ChunkHolderIndex;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.function.Consumer;

/**
 * 遍历本维度已加载的完整区块（只读，不加载/不生成区块，不调用 {@code getBlockEntity}）。
 * <p>
 * {@code ChunkMap.visibleChunkMap} 是 private：生产环境字段名为 SRG，按 Mojmap 名
 * {@code getDeclaredField("visibleChunkMap")} 在生产必失败、开发环境也因未 setAccessible 失败。
 * 这里先按 SRG 名经 {@link ObfuscationReflectionHelper} 取，再校验「非 static、volatile、Long2ObjectMap」；
 * 名字对不上时按同样特征在 ChunkMap 字段里结构匹配（visibleChunkMap 是唯一的 volatile Long2ObjectMap）。
 * 只用 map 的 key（ChunkPos long）+ {@code getChunkNow}，不依赖 ChunkHolder 的成员名。
 * PERF-1：{@link ChunkHolderIndex} 自检通过后改走它的已加载块坐标，不再逐个问票外圈的未加载 holder。
 */
public final class LoadedChunkScan {

    /** ChunkMap#visibleChunkMap（1.20.1 SRG）；失败会走结构匹配兜底。 */
    private static final String SRG_VISIBLE_CHUNK_MAP = "f_140130_";

    private static volatile Field visibleField;
    private static volatile boolean resolved;
    private static volatile boolean failureLogged;

    private LoadedChunkScan() {}

    /** 仅服务端线程调用。返回是否成功遍历（失败已记一次日志）。 */
    public static boolean forEachLoadedChunk(ServerLevel level, Consumer<LevelChunk> consumer) {
        if (level == null || consumer == null) return false;
        ChunkMap chunkMap = level.getChunkSource().chunkMap;
        // PERF-1：只走已加载块的索引（拷贝）。全表大半是票外圈的未加载 holder，逐个 getChunkNow 都是 null。
        long[] keys = ChunkHolderIndex.loadedPositions(chunkMap);
        if (keys == null) {
            Field f = resolve();
            if (f == null) return false;
            Long2ObjectMap<?> map;
            try {
                map = (Long2ObjectMap<?>) f.get(chunkMap);
            } catch (Throwable t) {
                logOnce("read visibleChunkMap failed", t);
                return false;
            }
            if (map == null) return true;
            // visibleChunkMap 在主线程按「整表替换」发布，迭代快照即可；先拷 key 防止 consumer 触发重入修改
            try {
                keys = map.keySet().toLongArray();
            } catch (Throwable t) {
                logOnce("copy visibleChunkMap keys failed", t);
                return false;
            }
        }
        for (long key : keys) {
            ChunkAccess now = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
            if (now instanceof LevelChunk lc) {
                consumer.accept(lc);
            }
        }
        return true;
    }

    /** ChunkMap.visibleChunkMap, or null (failure logged once). Read only: it is swapped whole on promotion, never edited in place. */
    @Nullable
    public static Long2ObjectMap<?> visibleMap(ChunkMap chunkMap) {
        Field f = resolve();
        if (f == null || chunkMap == null) return null;
        try {
            return (Long2ObjectMap<?>) f.get(chunkMap);
        } catch (Throwable t) {
            logOnce("read visibleChunkMap failed", t);
            return null;
        }
    }

    private static Field resolve() {
        if (resolved) return visibleField;
        synchronized (LoadedChunkScan.class) {
            if (resolved) return visibleField;
            Field found = null;
            Throwable srgError = null;
            try {
                Field f = ObfuscationReflectionHelper.findField(ChunkMap.class, SRG_VISIBLE_CHUNK_MAP);
                if (looksLikeVisibleMap(f)) {
                    found = f;
                }
            } catch (Throwable t) {
                srgError = t;
            }
            if (found == null) {
                for (Field f : ChunkMap.class.getDeclaredFields()) {
                    if (looksLikeVisibleMap(f)) {
                        if (found != null) {
                            // 不唯一就不猜
                            found = null;
                            break;
                        }
                        found = f;
                    }
                }
                if (found != null) {
                    try {
                        found.setAccessible(true);
                    } catch (Throwable t) {
                        logOnce("setAccessible(visibleChunkMap) failed", t);
                        found = null;
                    }
                }
            }
            if (found == null) {
                logOnce("ChunkMap.visibleChunkMap not found (srg=" + SRG_VISIBLE_CHUNK_MAP + ")",
                        srgError != null ? srgError : new NoSuchFieldException(SRG_VISIBLE_CHUNK_MAP));
            }
            visibleField = found;
            resolved = true;
            return found;
        }
    }

    private static boolean looksLikeVisibleMap(Field f) {
        if (f == null) return false;
        int mod = f.getModifiers();
        return !Modifier.isStatic(mod)
                && Modifier.isVolatile(mod)
                && Long2ObjectMap.class.isAssignableFrom(f.getType());
    }

    private static void logOnce(String what, Throwable t) {
        if (failureLogged) return;
        failureLogged = true;
        RadarAddonMod.LOGGER.warn("[LoadedChunkScan] {}", what, t);
    }
}
