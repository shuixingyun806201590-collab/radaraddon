package com.yourname.radaraddon.console;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * {@code ConsoleActPacket} 的每玩家限速与序号门（TK-007 §3.9："每玩家每 tick 最多 1 包、seq 单调否则丢弃"）。
 * 纯逻辑、服务端主线程使用；玩家下线 {@link #forget}，停服 {@link #clear}。
 */
public final class ConsoleActGate {

    /** 每玩家每 tick 允许的包数 */
    public static final int PER_TICK = 1;

    private final Map<UUID, long[]> last = new HashMap<>(); // {lastSeq, lastTick, countThisTick}

    /**
     * @param seq  客户端自增序号（登录后从 1 起）
     * @param tick 服务端当前 gameTime
     * @return true 放行；false 丢弃（重复/倒退序号，或本 tick 已满）
     */
    public boolean admit(UUID player, int seq, long tick) {
        if (player == null) return false;
        long[] s = last.get(player);
        if (s == null) {
            s = new long[]{Long.MIN_VALUE, Long.MIN_VALUE, 0};
            last.put(player, s);
        }
        if (s[0] != Long.MIN_VALUE && seq <= s[0]) return false;
        if (s[1] == tick) {
            if (s[2] >= PER_TICK) return false;
            s[2]++;
        } else {
            s[1] = tick;
            s[2] = 1;
        }
        s[0] = seq;
        return true;
    }

    public void forget(UUID player) {
        if (player != null) last.remove(player);
    }

    public void clear() {
        last.clear();
    }

    public int tracked() {
        return last.size();
    }
}
