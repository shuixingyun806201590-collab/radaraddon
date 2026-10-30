package com.yourname.radaraddon.client.console;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import com.yourname.radaraddon.console.ConsolePartLease;
import net.minecraft.core.BlockPos;

/**
 * 客户端本地租约记忆（TK-007 §3.9 "客户端本地也判断租约，不发包风暴"）：
 * 服务端在 {@code ConsoleValuePacket} 里带租约持有者实体 id，这里记 {@link ConsolePartLease#TTL_MS}；
 * 别人持有时本地直接提示 BUSY，不发包。断线清空。
 */
public final class ConsoleClientLease {

    private static final Map<Long, int[]> HOLDER = new HashMap<>(); // key → {entityId}
    private static final Map<Long, Long> UNTIL = new HashMap<>();

    private ConsoleClientLease() {}

    static long key(BlockPos panel, int cell) {
        return panel.asLong() * 31 + cell;
    }

    public static void note(BlockPos panel, int cell, int holderEntity, long nowMs) {
        long k = key(panel, cell);
        if (holderEntity <= 0) {
            HOLDER.remove(k);
            UNTIL.remove(k);
            return;
        }
        HOLDER.put(k, new int[]{holderEntity});
        UNTIL.put(k, nowMs + ConsolePartLease.TTL_MS);
    }

    /** 别人（非 myEntity）持有且未过期。 */
    public static boolean blocked(BlockPos panel, int cell, int myEntity, long nowMs) {
        long k = key(panel, cell);
        Long until = UNTIL.get(k);
        if (until == null || until < nowMs) return false;
        int[] h = HOLDER.get(k);
        return h != null && h[0] != myEntity;
    }

    public static void clearPanel(BlockPos panel) {
        long base = panel.asLong() * 31;
        for (Iterator<Long> it = UNTIL.keySet().iterator(); it.hasNext(); ) {
            long k = it.next();
            if (k >= base && k < base + 16) {
                it.remove();
                HOLDER.remove(k);
            }
        }
    }

    public static void clear() {
        HOLDER.clear();
        UNTIL.clear();
    }
}
