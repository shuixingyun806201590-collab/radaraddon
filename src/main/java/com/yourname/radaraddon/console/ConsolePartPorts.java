package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * 部件端口 → {@link ConsolePort}（纯函数，双端共用；不读世界）。端子按状态 {@code Type} 定信号类型；N 范围按部件。
 * 世界相关的解析（面板 / 核心 / 点击）在 {@link ConsolePortLookup}。
 */
public final class ConsolePartPorts {

    private ConsolePartPorts() {}

    /** 第 {@code slot} 个端口（按 {@code ConsolePartType.ports} 顺序）；越界 → null。 */
    @Nullable
    public static ConsolePort portOf(BlockPos corePos, BlockPos panelPos, ConsolePart part, int slot) {
        if (part == null || slot < 0 || slot >= part.type.ports.size()) return null;
        return portOf(corePos, panelPos, part, part.type.ports.get(slot));
    }

    @Nullable
    public static ConsolePort portOf(BlockPos corePos, BlockPos panelPos, ConsolePart part, String portId) {
        if (part == null) return null;
        ConsolePartPortSpec spec = part.type.port(portId);
        return spec == null ? null : portOf(corePos, panelPos, part, spec);
    }

    private static ConsolePort portOf(BlockPos corePos, BlockPos panelPos, ConsolePart part, ConsolePartPortSpec spec) {
        ConsoleSignal sig = ConsoleSignal.byCode(part.type.portSignal(part.state, spec));
        if (sig == null) return null;
        float[] r = range(part, spec.id());
        ConsoleCableEnd end = ConsoleCableEnd.part(corePos, panelPos, part.cell, spec.id());
        return new ConsolePort(end, part.type.isCrt() ? "crt" : part.type.id, spec.id(), spec.output(), sig, r[0], r[1], dflt(part, spec.id()));
    }

    /** 未接线 / 断线后的默认值：一律 0，只有 ANT 的 ctl（火控控制天线）默认 1——不接线保持原跟踪雷达行为。 */
    static float dflt(ConsolePart part, String portId) {
        return "ant_panel".equals(part.type.id) && "ctl".equals(portId) ? 1f : 0f;
    }

    /** N 端口范围：旋钮 0..1 或 0..档数-1、手轮 0..360 / rate ±60、三位拨杆 -1..1、表按 Min/Max，其余 0..1。 */
    public static float[] range(ConsolePart part, String portId) {
        switch (part.type.id) {
            case "knob": {
                int det = part.state.getByte("Detents");
                return new float[]{0f, det > 1 ? det - 1 : 1f};
            }
            case "wheel":
                return "rate".equals(portId)
                        ? new float[]{-ConsoleAct.WHEEL_DELTA_MAX_DEG, ConsoleAct.WHEEL_DELTA_MAX_DEG}
                        : new float[]{0f, 360f};
            case "toggle3":
                return new float[]{-1f, 1f};
            case "meter": {
                float mn = part.state.getFloat("Min"), mx = part.state.getFloat("Max");
                return mx > mn ? new float[]{mn, mx} : new float[]{0f, 1f};
            }
            case "digits": case "terminal":
                return new float[]{-1e9f, 1e9f};
            case "crt_ppi": case "crt_a": case "crt_b": case "crt_e":
                return "az_mark".equals(portId) ? new float[]{0f, 360f} : new float[]{0f, 1f};
            case "selector":
                return new float[]{0f, Math.max(1, part.state.getByte("Count") - 1)};
            case "joystick":
                return new float[]{-1f, 1f};
            case "iff_panel":
                return "code".equals(portId) ? new float[]{0f, 9999f} : new float[]{0f, 1f};
            default:
                return new float[]{0f, 1f};
        }
    }

    /** 部件端口的槽序号（几何 / 渲染用）；没有 → -1。 */
    public static int slotIndex(ConsolePart part, String portId) {
        for (int i = 0; i < part.type.ports.size(); i++) if (part.type.ports.get(i).id().equals(portId)) return i;
        return -1;
    }
}
