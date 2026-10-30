package com.yourname.radaraddon.client.console;

import org.jetbrains.annotations.Nullable;

/**
 * V 信号的画面种类（TK-007 §4.2 核心后面 0/1/2：{@code out.video_ppi/a/b}）。
 * CRT 画什么由<b>接上的视频端口</b>决定，不由 CRT 部件种类决定（PPI 屏接 A 显视频就画 A 显）。
 */
public enum ConsoleVideoKind {
    PPI("out.video_ppi"),
    A("out.video_a"),
    B("out.video_b"),
    /** A4：E 显（仰角–距离） */
    E("out.video_e"),
    /** FC-2：绑定火控雷达的方位–仰角画面（波门十字 + 锁定目标） */
    FC("out.video_fc");

    /** 核心端口 ID（存档接口，不改名） */
    public final String corePort;

    ConsoleVideoKind(String corePort) {
        this.corePort = corePort;
    }

    @Nullable
    public static ConsoleVideoKind ofCorePort(@Nullable String port) {
        if (port == null) return null;
        for (ConsoleVideoKind k : values()) if (k.corePort.equals(port)) return k;
        return null;
    }

    /** CRT 部件的"本色"（V 端口桩用：crt_ppi → PPI，crt_a → A，crt_b → B）；非 CRT → null。 */
    @Nullable
    public static ConsoleVideoKind nativeOf(@Nullable String partTypeId) {
        if (partTypeId == null) return null;
        switch (partTypeId) {
            case "crt_ppi": return PPI;
            case "crt_a": return A;
            case "crt_b": return B;
            case "crt_e": return E;
            default: return null;
        }
    }
}
