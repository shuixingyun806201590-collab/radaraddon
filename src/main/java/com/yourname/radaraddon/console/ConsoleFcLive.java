package com.yourname.radaraddon.console;

/**
 * 火控席 OUT 端口要读的火控雷达实况（PL-008 FC-1，TK-007 §20）：{@link ConsoleFireControl} 每 tick 末采一次，
 * 下一 tick 图求值时 {@link ConsoleFireControlPorts#out} 读它。纯数据。
 *
 * @param bound     绑到了火控雷达
 * @param on        火控开机完成（不含预热 / 冷却）
 * @param locked    已锁定目标
 * @param settled   锁定已过稳定期（稳定跟踪）
 * @param quality   跟踪质量 0..1
 * @param rangeM    火控到锁定目标的斜距（m；无锁 0）
 * @param hold      锁定目标是友军（IFF）→ 禁止发射
 * @param ready     所选武器就绪弹数（不可发射 0）
 * @param firedTick 最近一次成功发射的 gameTime（{@code ext.fc_away} 之后亮 3 s）
 */
public record ConsoleFcLive(boolean bound, boolean on, boolean locked, boolean settled, float quality,
                            float rangeM, boolean hold, int ready, long firedTick) {

    public static final ConsoleFcLive NONE = new ConsoleFcLive(false, false, false, false, 0f, 0f, false, 0, Long.MIN_VALUE);
}
