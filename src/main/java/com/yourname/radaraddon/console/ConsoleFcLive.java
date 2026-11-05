package com.yourname.radaraddon.console;

/**
 * 火控席 OUT 端口要读的火控雷达实况（PL-008 FC-1/FC-2，TK-007 §20/§21）：{@link ConsoleFireControl} 每 tick 末采一次，
 * 下一 tick 图求值时 {@link ConsoleFireControlPorts#out} 读它，包 7 也从它取火控席段。纯数据。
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
 * @param manual    FC-2 手动跟踪中（接着线且为开、未锁定）
 * @param az        火控天线 / 手动指向方位（PPI 数学角：0 东、90 南，与碟同制）
 * @param el        仰角（度）
 * @param gateM     距离门中心（m；手动时 = 门旋钮 × 锁定距离）
 * @param inGate    手动时有目标落在波门里（可按 LOCK 捕获）
 * @param ttg       最近一发在飞弹药剩余时间（s；无 0）
 * @param hitTick   最近一次命中结算的 gameTime
 * @param missTick  最近一次未命中结算的 gameTime
 * @param iffTick   FC-3 最近一次询问的 gameTime
 * @param iffFriend 那次询问有友方应答
 */
public record ConsoleFcLive(boolean bound, boolean on, boolean locked, boolean settled, float quality,
                            float rangeM, boolean hold, int ready, long firedTick,
                            boolean manual, float az, float el, float gateM, boolean inGate,
                            float ttg, long hitTick, long missTick, long iffTick, boolean iffFriend) {

    public static final ConsoleFcLive NONE = new ConsoleFcLive(false, false, false, false, 0f, 0f, false, 0, Long.MIN_VALUE,
            false, 0f, 0f, 0f, false, 0f, Long.MIN_VALUE, Long.MIN_VALUE, Long.MIN_VALUE, false);

    /** FC-2 字段的构造（FC-3 敌我识别取空）。 */
    public ConsoleFcLive(boolean bound, boolean on, boolean locked, boolean settled, float quality,
                         float rangeM, boolean hold, int ready, long firedTick,
                         boolean manual, float az, float el, float gateM, boolean inGate,
                         float ttg, long hitTick, long missTick) {
        this(bound, on, locked, settled, quality, rangeM, hold, ready, firedTick, manual, az, el, gateM, inGate, ttg, hitTick, missTick,
                Long.MIN_VALUE, false);
    }

    /** FC-1 字段的构造（FC-2 字段取空）。 */
    public ConsoleFcLive(boolean bound, boolean on, boolean locked, boolean settled, float quality,
                         float rangeM, boolean hold, int ready, long firedTick) {
        this(bound, on, locked, settled, quality, rangeM, hold, ready, firedTick, false, 0f, 0f, 0f, false, 0f, Long.MIN_VALUE, Long.MIN_VALUE,
                Long.MIN_VALUE, false);
    }
}
