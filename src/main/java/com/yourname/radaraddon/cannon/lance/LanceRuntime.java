package com.yourname.radaraddon.cannon.lance;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** 一门已组装光矛的服务端运行态（按炮体 contraption 弱引用挂；重启/卸载即丢，冷却与热度归零）。顶层类。 */
public final class LanceRuntime {
    /** 机匣在不在炮尾：false 表示普通 CBC 炮，缓存以免每 tick 再扫。 */
    public final boolean isLance;
    public final LanceLayout layout;
    public final List<LanceModuleKind> chain;
    /** 与 chain 一一对应的 contraption 本地坐标（机匣起往炮口）。 */
    public final List<BlockPos> positions;
    public final Direction orientation;
    public final LanceCore core = new LanceCore();
    /** 11-06: the burn spot follows the beam across a moving target (LanceBurn). */
    public final LanceBurn burn = new LanceBurn();
    /** The mount's owed cooling was looked up once for this assembly (LanceCoolMemo). */
    public boolean coolRestored;

    boolean held;
    long pulseUntil;
    long lastSend = Long.MIN_VALUE / 4;
    long lastInvalidNote = Long.MIN_VALUE / 4;
    int appliedHeat = -1;
    boolean hitLast;
    /** TK-015 规则 2：本炮租着的区块列（ChunkPos long）、租约保留到的 tick、本次开火是否已记日志。 */
    final java.util.Set<Long> leased = new java.util.HashSet<>();
    long leaseUntil;
    boolean leaseLogged;
    double weather = 1.0;

    LanceRuntime(boolean isLance, LanceLayout layout, List<LanceModuleKind> chain, List<BlockPos> positions, Direction orientation) {
        this.isLance = isLance;
        this.layout = layout;
        this.chain = chain;
        this.positions = positions;
        this.orientation = orientation;
    }

    static LanceRuntime notLance() {
        return new LanceRuntime(false, LanceLayout.invalid("not_lance"), new ArrayList<>(), new ArrayList<>(), Direction.NORTH);
    }

    boolean trigger(long now) {
        return held || now < pulseUntil;
    }

    /** 散热片显示档：<0.25 冷，<0.6 温，其余红热。 */
    public static int heatLevel(double heat) {
        return heat < 0.25 ? 0 : heat < 0.6 ? 1 : 2;
    }
}
