package com.yourname.radaraddon.console;

import org.jetbrains.annotations.Nullable;

/**
 * {@link ConsoleGraph} 读写世界的唯一通道（核心 BE 实现；回归测试用纯 Java 假宿主）。
 * 核心端口座不经这里解析（表在 {@link ConsoleCorePorts}），只有部件端需要查面板。
 */
public interface ConsoleGraphHost {

    /** 部件端所在面板的区块没加载 → 本 tick 跳过这条线，不删。 */
    boolean unloaded(ConsoleCableEnd end);

    /** 解析部件端口；面板不属于本台 / 部件不在 / 端口不存在 → null。 */
    @Nullable
    ConsolePort partPort(ConsoleCableEnd end);

    /** 部件 OUT 端口当前值（B/N/E 电平；V = kind；T = 句柄 shipId）。 */
    double readPart(ConsoleCableEnd end, ConsolePort port);

    /** 把 IN 端口值写进输出部件状态（灯/表/数码/端子/CRT）。 */
    void writePart(ConsoleCableEnd end, ConsolePort port, double value);

    /** 核心 OUT 端口值（D2b：常量默认；D3b：雷达机状态）。 */
    double coreOut(ConsoleCorePorts.Spec spec);

    /** 求值时发现坏线（端口没了 / 类型不再匹配 / 成环）已被删除。 */
    void dropped(ConsoleCable cable, String why);
}
