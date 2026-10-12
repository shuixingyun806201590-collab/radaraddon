package com.yourname.radaraddon.munitions.big_cannon;

/**
 * 巨口径穿甲着靶结果。独立顶层枚举，禁止塞进 EventBus/tick 类。
 */
public enum NavalArmorHitKind {
	RICOCHET,
	SHATTER,
	STOP,
	PLUG
}
