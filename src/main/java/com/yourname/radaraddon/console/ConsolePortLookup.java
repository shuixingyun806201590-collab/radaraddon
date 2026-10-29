package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 端点 ↔ 端口 ↔ 点击 的世界侧解析（双端共用；只读已加载的 BE，不生成区块）。纯函数部分在 {@link ConsolePartPorts}。
 * 服务端：{@code ConsoleCables} 接线 / 剪线、核心 BE 求值宿主；客户端：悬停提示、线缆渲染。
 */
public final class ConsolePortLookup {

    /** 点击命中的端口：所属核心 + 端口（端点偏移已相对该核心）。{@code core == null} = 面板未通电。 */
    public record Hit(@Nullable BlockPos core, ConsolePort port, BlockPos block) {}

    private ConsolePortLookup() {}

    /** 端点 → 端口（面板必须属于 corePos 这台且已加载）。找不到 → null。 */
    @Nullable
    public static ConsolePort resolve(Level level, BlockPos corePos, ConsoleCableEnd end) {
        if (level == null || corePos == null || end == null) return null;
        if (end.core()) {
            ConsoleCorePorts.Spec s = ConsoleCorePorts.of(end);
            return s == null ? null : s.port();
        }
        BlockPos pp = end.pos(corePos);
        ConsolePanelBlockEntity panel = ConsoleWorld.panel(level, pp);
        if (panel == null || !corePos.equals(panel.corePos())) return null;
        ConsolePart part = panel.parts().anchored(end.code());
        return part == null ? null : ConsolePartPorts.portOf(corePos, pp, part, end.port());
    }

    /** 端点所在面板的区块没加载（服务端：不判拆除；客户端：暂不画）。 */
    public static boolean unloaded(Level level, BlockPos corePos, ConsoleCableEnd end) {
        if (end.core()) return false;
        return ConsoleWorld.probe(level).apply(end.pos(corePos)) == ConsoleNodeKind.UNLOADED;
    }

    /**
     * 点击面板 / 核心 → 端口（TK-007 §3.4"端口命中 = 面板格子命中或核心端口座命中"）。
     *
     * @param lx,ly,lz 命中点的方块局部坐标
     * @return 没端口 → null；面板未通电 → {@code Hit.core == null}
     */
    @Nullable
    public static Hit hit(Level level, BlockPos pos, @Nullable Direction side, double lx, double ly, double lz) {
        if (level == null || pos == null) return null;
        ConsoleCoreBlockEntity core = ConsoleWorld.core(level, pos);
        if (core != null) {
            BlockState st = core.getBlockState();
            Direction facing = st.getValue(ConsoleCoreBlock.FACING);
            ConsoleCorePorts.Spec spec = ConsoleCorePorts.hit(facing, side, lx, ly, lz);
            return spec == null ? null : new Hit(pos, spec.port(), pos);
        }
        ConsolePanelBlockEntity panel = ConsoleWorld.panel(level, pos);
        if (panel == null) return null;
        ConsoleHit h = ConsoleHit.of(panel.frame(), side, lx, ly, lz);
        if (h == null) return null;
        ConsolePart part = panel.parts().at(h.cx, h.cy);
        if (part == null || part.type.ports.isEmpty()) return null;
        int slot = ConsolePortGeometry.slotOf(part, h, part.type.ports.size());
        BlockPos cp = panel.corePos();
        ConsolePort port = ConsolePartPorts.portOf(cp == null ? pos : cp, pos, part, slot);
        return port == null ? null : new Hit(cp, port, pos);
    }
}
