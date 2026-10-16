package com.yourname.radaraddon.firecontrol;

/** 炮组上一解（热启动用）。必须独立顶层类，禁止 {@code FireControlWarmStart$Entry}。 */
public record FireControlWarmEntry(
		double mx, double my, double mz,
		double tx, double ty, double tz,
		double charge, double gravity, double drag, boolean quadratic,
		int maxTicks, boolean high, double pitch
) {
}
