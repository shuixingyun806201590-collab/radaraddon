package com.yourname.radaraddon.rotor;

/**
 * 姿态总线已弃用：直升机姿态由 {@link com.yourname.radaraddon.ship.AirshipForceBus} 扶正力矩处理。
 * 保留空壳避免旧引用崩溃；勿再 publish。
 */
@Deprecated
public final class HeliAttitudeBus {
    private HeliAttitudeBus() {}

    public static void publish(long shipId, Object worldUp, float spin, boolean hover) {
        // no-op — AttitudeBus 消费者已移除，避免半死链路
    }
}
