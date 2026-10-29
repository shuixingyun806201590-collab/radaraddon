package com.yourname.radaraddon.console;

/**
 * 已解析的端口（TK-007 §3.1 {@code {ownerRef, id, dir, type, range, label}}）。
 *
 * @param end    端点引用（部件 (面板偏移, cell) / 核心 (face, cell)）
 * @param owner  所属者 ID：部件类型 ID（三种 CRT 合写 {@code crt}）或 {@code core}；悬停提示键 {@code console.port.<owner>.<id>}
 * @param id     端口 ID
 * @param output true = OUT
 * @param type   信号类型（端子按其 {@code Type} 状态）
 * @param min,max N 类型范围（其余 0..1），供夹限与提示
 * @param dflt   未接线时的默认值（核心 IN：默认关/0，不变量 2；核心 OUT：D2b 的常量值）
 */
public record ConsolePort(ConsoleCableEnd end, String owner, String id, boolean output, ConsoleSignal type,
                          float min, float max, float dflt) {

    public String labelKey() {
        return "console.port." + owner + "." + id;
    }

    /** 夹限到范围（N）；B/E 取 0/1；句柄原样。 */
    public double clamp(double v) {
        if (!Double.isFinite(v)) return dflt;
        switch (type) {
            case B: case E:
                return v != 0 ? 1 : 0;
            case N:
                return v < min ? min : (v > max ? max : v);
            default:
                return v;
        }
    }

    @Override
    public String toString() {
        return owner + "." + id + (output ? " OUT:" : " IN:") + type.code + "@" + end;
    }
}
