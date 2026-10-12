package com.yourname.radaraddon.firecontrol;

/** 膛内装药/弹种片段。必须独立顶层类，禁止 {@code MunitionProbe$ChargePiece}。 */
public record MunitionChargePiece(boolean shell, String name, float power,
		double gravity, double drag, boolean quadratic) {
}
