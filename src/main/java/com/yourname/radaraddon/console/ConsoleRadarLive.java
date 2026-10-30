package com.yourname.radaraddon.console;

/**
 * 核心 OUT 端口要读的"世界实况"快照（PL-008 D3b，TK-007 §4.2 右面）：雷达机每 tick 末由 {@link ConsoleRadar} 采一次，
 * 下一 tick 图求值时 {@link ConsoleRadarPorts#out} 读它（§3.5："核心 OUT ← 上一 tick 末的雷达机状态"）。纯数据。
 *
 * @param dish     绑定了带馈源的天线（能辐射）
 * @param antOk    绑定了可用天线（{@code AntennaIndex.findForConsole != null}）
 * @param antAz    天线当前方位（PPI 数学角 0 = 东、90 = 南，0..360）
 * @param jammed   被压制（{@code RadarJamRules.suppressed}）
 * @param contacts 当前回波数
 * @param dlinkOk  数据链已登记且在有效期内
 * @param friends  当前回波里的友军数（IFF 询问应答用）
 */
public record ConsoleRadarLive(boolean dish, boolean antOk, float antAz, boolean jammed, int contacts,
                               boolean dlinkOk, int friends) {

    public static final ConsoleRadarLive NONE = new ConsoleRadarLive(false, false, 0f, false, 0, false, 0);
}
