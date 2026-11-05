package com.yourname.radaraddon.radionet;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 战术电台服务端规则（PL-014 R1-2/R1-3）：谁能回哪条呼叫、兵牌合法性、呼叫驱逐与限流。
 * 顶层纯逻辑类；只读服务端数据（索引快照/存档），不信客户端字段。
 */
public final class RadioNetRules {

    /** 每人同一网里未回复（非"已收到"）的呼叫上限（PL-014 D6，用户 11-05）。 */
    public static final int MAX_OPEN_CALLS_PER_PLAYER = 8;

    /** 每人两次呼叫之间至少间隔（tick）。 */
    public static final long CALL_COOLDOWN_TICKS = 20L;

    private static final Map<UUID, Long> LAST_CALL = new ConcurrentHashMap<>();

    private RadioNetRules() {}

    /**
     * 本站能否回复/回读/写 MTO：同网、玩家呼叫（AI 联合任务不由玩家回）、
     * 且本站就是收件站，或与收件站在同一艘船上（座舱火控回复同船电台来报）。
     *
     * @param addressee 收件站的服务端索引快照（未加载时为 null，此时只认收件站本身）
     */
    public static boolean canAnswer(@Nullable RadioCallSnap call, @Nullable RadioStationSnap self,
                                    @Nullable RadioStationSnap addressee) {
        if (call == null || self == null || self.iff <= 0 || call.iff != self.iff) return false;
        if (call.joint != null) return false;
        BlockPos to = call.toRadio;
        if (to == null || BlockPos.ZERO.equals(to)) return false;
        if (to.equals(self.pos)) return true;
        return addressee != null && addressee.pos != null && addressee.pos.equals(to)
                && self.shipId != 0L && addressee.shipId == self.shipId;
    }

    /** 兵牌归属：只认 0–3，其余按"不明"。 */
    public static byte affiliation(byte aff) {
        return aff >= RadioMarkSnap.AFF_HOSTILE && aff <= RadioMarkSnap.AFF_NEUTRAL ? aff : RadioMarkSnap.AFF_UNKNOWN;
    }

    /** 兵牌功能：只认北约目录里有的，其余按"不明"。 */
    public static byte function(byte fn) {
        if (fn == RadioMarkSnap.FN_UNKNOWN || fn == RadioMarkSnap.FN_LASER) return fn;
        return RadioNatoCatalog.byFn(fn) != null ? fn : RadioMarkSnap.FN_UNKNOWN;
    }

    /** 来源：只有 0 / 1。 */
    public static byte source(byte src) {
        return src == RadioMarkSnap.SRC_LASER ? RadioMarkSnap.SRC_LASER : RadioMarkSnap.SRC_WALKIE;
    }

    /** 改兵牌不许改来源（激光来源只能经激光指示器 + IFF 校验产生）。 */
    public static byte patchedSource(byte current, byte requested) {
        return current;
    }

    /**
     * 呼叫表满时选择要删的一条；返回 -1 表示不能删（拒绝新呼叫）。
     * 顺序：最旧的已收到玩家呼叫 → 最旧的玩家呼叫 → 最旧的已结束 AI 联合任务。进行中的联合任务永不删。
     */
    public static int evictIndex(List<RadioCallSnap> calls) {
        if (calls == null) return -1;
        for (int i = 0; i < calls.size(); i++) {
            RadioCallSnap c = calls.get(i);
            if (c != null && c.joint == null && (c.status == RadioCallSnap.ACKED || c.closed())) return i;
        }
        for (int i = 0; i < calls.size(); i++) {
            RadioCallSnap c = calls.get(i);
            if (c == null || c.joint == null) return i;
        }
        for (int i = 0; i < calls.size(); i++) {
            RadioCallSnap c = calls.get(i);
            if (c.joint.terminal()) return i;
        }
        return -1;
    }

    /** 一次呼叫最多带几个标记（D7 选点）。 */
    public static final int MAX_CALL_MARKS = 3;

    /** 这个玩家在这个网里还没被"收到"的玩家呼叫数（AI 联合任务、已完成/已撤销不算）。 */
    public static int openCalls(List<RadioCallSnap> calls, UUID player, int iff) {
        if (calls == null || player == null) return 0;
        int n = 0;
        for (RadioCallSnap c : calls) {
            if (c != null && c.joint == null && c.iff == iff && player.equals(c.from) && c.status != RadioCallSnap.ACKED && !c.closed()) n++;
        }
        return n;
    }

    /** 限流：同一玩家 {@link #CALL_COOLDOWN_TICKS} 内只放行一次呼叫。时钟倒退（换档）视为放行。 */
    public static boolean tryCallSlot(UUID player, long now) {
        if (player == null) return false;
        Long last = LAST_CALL.get(player);
        if (last != null && now >= last && now - last < CALL_COOLDOWN_TICKS) return false;
        LAST_CALL.put(player, now);
        return true;
    }

    public static void forget(UUID player) {
        if (player != null) LAST_CALL.remove(player);
    }
}
