package com.yourname.radaraddon.console;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/**
 * {@code ConsoleActPacket} 的服务端判定（TK-007 §3.9 / 不变量 4），与 Minecraft 对象解耦以便回归测试：
 * 调用方（{@code ConsoleActServer}）负责把玩家眼睛、格子中心、核心中心换算到<b>世界坐标</b>（船上先 {@code VsPhysics.pointToWorld}，TK-004），
 * 这里只做距离、类型匹配、序号/限速、租约、夹限写入。
 * 错误码沿用 TK-007 §3.9 表（给 D2b 的 {@code ConsoleFeedbackPacket} 用同一套数字）。
 */
public final class ConsoleActRules {

    /** 玩家眼睛到格子世界中心 */
    public static final double MAX_REACH = 6.0;
    /** 玩家眼睛到核心 */
    public static final double MAX_CORE_DIST = 96.0;
    public static final double MAX_REACH_SQ = MAX_REACH * MAX_REACH;
    public static final double MAX_CORE_DIST_SQ = MAX_CORE_DIST * MAX_CORE_DIST;

    public static final int OK = 0;
    public static final int ERR_TYPE_MISMATCH = 1;
    public static final int ERR_RANGE = 5;
    public static final int ERR_NO_CORE = 6;
    public static final int ERR_LIMIT = 7;
    public static final int ERR_BUSY = 9;
    /** 不下发给玩家的静默丢弃码（防刷：序号/限速/无部件/非法值） */
    public static final int DROP_SEQ = 100;
    public static final int DROP_NO_PART = 101;
    public static final int DROP_BAD_VALUE = 102;
    public static final int DROP_NO_CHANGE = 103;

    private ConsoleActRules() {}

    /** 已换算到世界坐标的输入。任一坐标为 null 表示换算失败（按超距拒绝，不猜）。 */
    public static int checkDistance(@Nullable double[] eyeWorld, @Nullable double[] cellWorld,
                                    boolean hasCore, @Nullable double[] coreWorld) {
        if (!hasCore) return ERR_NO_CORE;
        if (eyeWorld == null || cellWorld == null || coreWorld == null) return ERR_RANGE;
        if (!finite(eyeWorld) || !finite(cellWorld) || !finite(coreWorld)) return ERR_RANGE;
        if (distSq(eyeWorld, cellWorld) > MAX_REACH_SQ) return ERR_RANGE;
        if (distSq(eyeWorld, coreWorld) > MAX_CORE_DIST_SQ) return ERR_RANGE;
        return OK;
    }

    /**
     * 完整判定并写入。顺序：序号/限速 → 部件存在 → 动作/类型匹配 → 值有限 → 距离 → 租约 → 夹限写入。
     * 序号门先于一切，刷包的人连距离检查都不会消耗。
     *
     * @param nowMs 墙钟毫秒（租约）
     * @return {@link #OK} 且状态改变，或一个错误/丢弃码
     */
    public static int apply(ConsoleActGate gate, UUID player, int entityId, int seq, long tick, long nowMs,
                            @Nullable ConsolePart part, int action, float value,
                            @Nullable double[] eyeWorld, @Nullable double[] cellWorld,
                            boolean hasCore, @Nullable double[] coreWorld,
                            @Nullable ConsolePartLease lease) {
        if (gate == null || !gate.admit(player, seq, tick)) return DROP_SEQ;
        if (part == null) return DROP_NO_PART;
        if (!ConsoleAct.valid(action) || !part.type.accepts(action)) return ERR_TYPE_MISMATCH;
        if (!Float.isFinite(value)) return DROP_BAD_VALUE;
        int d = checkDistance(eyeWorld, cellWorld, hasCore, coreWorld);
        if (d != OK) return d;
        if (part.type.leased) {
            if (lease == null) return ERR_BUSY;
            if (!lease.acquire(part.cell, player, entityId, nowMs)) return ERR_BUSY;
        }
        CompoundTag s = part.state;
        return part.type.write(s, action, value, tick) ? OK : DROP_NO_CHANGE;
    }

    /** 下发给玩家 action bar 的码（其余静默）。 */
    public static boolean userVisible(int code) {
        return code == ERR_RANGE || code == ERR_NO_CORE || code == ERR_BUSY || code == ERR_LIMIT;
    }

    /** TK-007 §3.9 语言键 {@code console.err.<name>}。 */
    public static String langKey(int code) {
        switch (code) {
            case ERR_TYPE_MISMATCH: return "console.err.type_mismatch";
            case ERR_RANGE: return "console.err.range";
            case ERR_NO_CORE: return "console.err.no_core";
            case ERR_LIMIT: return "console.err.limit";
            case ERR_BUSY: return "console.err.busy";
            default: return "console.err.unknown";
        }
    }

    public static double distSq(double[] a, double[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return dx * dx + dy * dy + dz * dz;
    }

    private static boolean finite(double[] v) {
        return v.length == 3 && Double.isFinite(v[0]) && Double.isFinite(v[1]) && Double.isFinite(v[2]);
    }
}
