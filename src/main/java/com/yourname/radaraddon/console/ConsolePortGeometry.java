package com.yourname.radaraddon.console;

import net.minecraft.core.Direction;

/**
 * 端口在方块上的位置（双端共用纯数学）。部件端口沿部件占位的<b>水平中线</b>从左到右排槽（A3 r5：正面没有端子座，
 * 线从部件正后方穿进面板；多端口部件按槽位平分宽度），核心端口 = 端口座格子中心。返回方块局部坐标 + 面法线。
 */
public final class ConsolePortGeometry {

    /** 端口点离面板面的高度 */
    public static final double LIFT = 1.0 / 16.0;
    /** 旧：端口槽离部件下沿 0.12 格（A3 r5 起端口在部件中线上，正面没有端子座，线从部件背后穿出；保留常量供旧引用） */
    public static final double SLOT_T = 0.12;

    private ConsolePortGeometry() {}

    /** 部件上第 {@code slot}/{@code slots} 个端口的面坐标 (s,t)。 */
    public static double[] slotFace(ConsolePart part, int slot, int slots) {
        int n = Math.max(1, slots);
        double s = (part.cx() + (slot + 0.5) / n * part.w) / ConsoleFaceFrame.CELLS;
        double t = (part.cy() + part.h * 0.5) / ConsoleFaceFrame.CELLS; // A3 r5：部件中线（背面接线座离方块边 ≥ 1/16）
        return new double[]{s, t};
    }

    /** 部件端口的方块局部点。 */
    public static double[] partLocal(ConsoleFaceFrame frame, ConsolePart part, int slot, int slots) {
        double[] st = slotFace(part, slot, slots);
        return frame.faceToLocal(st[0], st[1], LIFT);
    }

    public static double[] normal(ConsoleFaceFrame frame) {
        return new double[]{frame.nx, frame.ny, frame.nz};
    }

    /** 核心端口座格子的方块局部点。 */
    public static double[] coreLocal(Direction coreFacing, int code) {
        ConsoleFaceFrame f = ConsoleCorePorts.frame(coreFacing, ConsoleCorePorts.faceOf(code));
        int cell = ConsoleCorePorts.cellOf(code);
        return f.faceToLocal((ConsoleHit.cx(cell) + 0.5) / ConsoleFaceFrame.CELLS,
                (ConsoleHit.cy(cell) + 0.5) / ConsoleFaceFrame.CELLS, LIFT);
    }

    public static double[] coreNormal(Direction coreFacing, int code) {
        return normal(ConsoleCorePorts.frame(coreFacing, ConsoleCorePorts.faceOf(code)));
    }

    /** 点击部件 → 端口槽序号（按命中点在部件内的横向位置）。 */
    public static int slotOf(ConsolePart part, ConsoleHit hit, int slots) {
        int n = Math.max(1, slots);
        double u = (hit.s * ConsoleFaceFrame.CELLS - part.cx()) / part.w;
        int slot = (int) Math.floor(u * n);
        return Math.max(0, Math.min(n - 1, slot));
    }
}
