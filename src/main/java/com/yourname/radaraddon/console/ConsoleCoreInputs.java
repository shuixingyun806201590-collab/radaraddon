package com.yourname.radaraddon.console;

import java.util.Arrays;

/**
 * 一次全量求值后的核心 IN 端口值（TK-007 §3.5 第 2 步输出，§3.5 第 3 步 {@code RadarSetDriver.apply(changedPorts)} 的输入）。
 * 下标 = {@link ConsoleCorePorts#code}。未接线 = 默认值；{@code changed} = 与上一次求值不同（E 端口 = 本 tick 有脉冲）。
 */
public final class ConsoleCoreInputs {

    final double[] values = new double[ConsoleCorePorts.CODES];
    final boolean[] changed = new boolean[ConsoleCorePorts.CODES];
    /** 本 tick 由线缆喂到的端口（未接线为 false） */
    final boolean[] fed = new boolean[ConsoleCorePorts.CODES];

    ConsoleCoreInputs() {
        reset();
    }

    void reset() {
        Arrays.fill(changed, false);
        Arrays.fill(fed, false);
        for (ConsoleCorePorts.Spec s : ConsoleCorePorts.all()) values[s.code()] = s.output() ? 0 : s.dflt();
    }

    public double value(String id) {
        ConsoleCorePorts.Spec s = ConsoleCorePorts.byId(id);
        return s == null ? 0 : values[s.code()];
    }

    public boolean bool(String id) {
        return value(id) != 0;
    }

    /** E 端口：本 tick 脉冲。 */
    public boolean pulse(String id) {
        return bool(id);
    }

    public boolean changed(String id) {
        ConsoleCorePorts.Spec s = ConsoleCorePorts.byId(id);
        return s != null && changed[s.code()];
    }

    public boolean connected(String id) {
        ConsoleCorePorts.Spec s = ConsoleCorePorts.byId(id);
        return s != null && fed[s.code()];
    }

    public double valueAt(int code) {
        return ConsoleCorePorts.validCode(code) ? values[code] : 0;
    }

    public boolean changedAt(int code) {
        return ConsoleCorePorts.validCode(code) && changed[code];
    }

    public int changedCount() {
        int n = 0;
        for (boolean b : changed) if (b) n++;
        return n;
    }
}
