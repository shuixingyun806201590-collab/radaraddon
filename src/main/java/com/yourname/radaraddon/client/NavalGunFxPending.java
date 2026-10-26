package com.yourname.radaraddon.client;

/**
 * 客户端延迟表现（声音按 340 m/s 到达、抖屏随声波、炮口焰持续 2–3 tick）。顶层 record，禁止内部类型。
 * what：0 声音 1 抖屏 2 炮口焰续帧；layer 声音层；f 抖屏系数或焰强度。
 */
public record NavalGunFxPending(long due, int what, byte kind, int layer, double x, double y, double z,
		float dx, float dy, float dz, float f) {
}
