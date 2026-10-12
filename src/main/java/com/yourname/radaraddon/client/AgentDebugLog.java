package com.yourname.radaraddon.client;

/**
 * 发行版必须空操作。Spark {@code eCKui3cLDZ}：每帧 {@code Files.write} 到 {@code D:\5\}
 * 占 Render 线程约 35%（{@code CreateFile0}）。不要再往渲染/tick 热路径加写盘。
 */
public final class AgentDebugLog {

    private AgentDebugLog() {}

    public static void emit(String hypothesisId, String location, String message, String dataJson, boolean force) {
    }
}
