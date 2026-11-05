package com.yourname.radaraddon.console;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * 部件租约表（TK-007 §3.9，照 {@code TacOsGrabLock}）：拖动类部件由首个操作者持有 {@link #TTL_MS}，操作中续期；
 * 别人操作 → BUSY。一张表属于一块面板 BE（服务端瞬态，不存档），键 = 格子。
 * 顶层类：禁止做成 BE / EventBus 内部类。
 */
public final class ConsolePartLease {

    public static final long TTL_MS = 900L;

    /** 持有者：UUID（服务端判定）+ 实体 id（下发给客户端做本地判定） */
    private static final class Holder {
        final UUID uuid;
        final int entityId;
        long untilMs;

        Holder(UUID uuid, int entityId, long untilMs) {
            this.uuid = uuid;
            this.entityId = entityId;
            this.untilMs = untilMs;
        }
    }

    private final Map<Integer, Holder> byCell = new HashMap<>();

    /**
     * 取得或续期。
     *
     * @return true = 现在由该玩家持有；false = 被别人占着（未过期）
     */
    public boolean acquire(int cell, UUID player, int entityId, long nowMs) {
        if (player == null) return false;
        Holder h = byCell.get(cell);
        if (h != null && h.untilMs >= nowMs && !h.uuid.equals(player)) return false;
        if (h == null || !h.uuid.equals(player)) {
            byCell.put(cell, new Holder(player, entityId, nowMs + TTL_MS));
        } else {
            h.untilMs = nowMs + TTL_MS;
        }
        return true;
    }

    /** 被别人（非 player）持有且未过期。player 为 null 表示"任何人持有即算占用"。 */
    public boolean blockedFor(int cell, @Nullable UUID player, long nowMs) {
        Holder h = byCell.get(cell);
        if (h == null || h.untilMs < nowMs) return false;
        return player == null || !h.uuid.equals(player);
    }

    /** 当前有效持有者的实体 id；无 → 0。 */
    public int holderEntity(int cell, long nowMs) {
        Holder h = byCell.get(cell);
        return h == null || h.untilMs < nowMs ? 0 : h.entityId;
    }

    @Nullable
    public UUID holder(int cell, long nowMs) {
        Holder h = byCell.get(cell);
        return h == null || h.untilMs < nowMs ? null : h.uuid;
    }

    /** 玩家下线 / 主动放手：释放其全部租约。返回释放的格子数。 */
    public int release(UUID player) {
        if (player == null) return 0;
        int n = 0;
        for (Iterator<Holder> it = byCell.values().iterator(); it.hasNext(); ) {
            if (it.next().uuid.equals(player)) {
                it.remove();
                n++;
            }
        }
        return n;
    }

    public void releaseCell(int cell) {
        byCell.remove(cell);
    }

    /** 清掉过期项（flush 时顺手做；表很小）。 */
    public void expire(long nowMs) {
        byCell.values().removeIf(h -> h.untilMs < nowMs);
    }

    public void clear() {
        byCell.clear();
    }

    public int size() {
        return byCell.size();
    }
}
