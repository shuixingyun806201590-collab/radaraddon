package com.yourname.radaraddon.client.console;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端：核心坐标 → {@link ConsoleCoreDisplay}。由核心同步包（D2b 的 {@code ConsoleCoreSyncPacket} 加 {@code RadarSet} 后）
 * 调 {@link #put}；现在没人写 → 一律"核心状态未知"，CRT 用中性显示（见 {@link ConsoleCrtParams}）。断线清空。
 */
public final class ConsoleCoreDisplayCache {

    private static final Map<BlockPos, ConsoleCoreDisplay> BY_CORE = new ConcurrentHashMap<>();

    private ConsoleCoreDisplayCache() {}

    public static void put(BlockPos core, @Nullable CompoundTag radarSet) {
        if (core == null) return;
        if (radarSet == null) BY_CORE.remove(core.immutable());
        else BY_CORE.put(core.immutable(), ConsoleCoreDisplay.of(radarSet));
    }

    @Nullable
    public static ConsoleCoreDisplay get(@Nullable BlockPos core) {
        return core == null ? null : BY_CORE.get(core);
    }

    public static void clear() {
        BY_CORE.clear();
    }
}
