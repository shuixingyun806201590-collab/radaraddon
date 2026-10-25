package com.yourname.radaraddon.compat.taov;

/**
 * A hull's TAOV flight state just before our first takeover, put back on release (S0 fix #3). From the decompiled 0.7.21
 * AIFlightBlockEntity getters: idealSpeed / speed (m/s), isManual; and whether its ai_air ticked (TaovAIBase.shouldAITick: false
 * until TAOV spawns the hull as an AI, so a release must not switch on an AI that never ran). NaN / null = the getter was missing:
 * leave that field as it is. Top-level data class.
 */
public final class TaovFlightSnapshot {
	public final double idealSpeed;
	public final double speed;
	/** null when unknown. */
	public final Boolean manual;
	/** null when unknown (old behaviour: switch ai_air ticking back on). */
	public final Boolean airTicking;

	public TaovFlightSnapshot(double idealSpeed, double speed, Boolean manual, Boolean airTicking) {
		this.idealSpeed = idealSpeed;
		this.speed = speed;
		this.manual = manual;
		this.airTicking = airTicking;
	}

	public String describe() {
		return "理想 " + num(idealSpeed) + " m/s，速度 " + num(speed) + " m/s，manual " + (manual == null ? "?" : manual)
				+ "，原AI " + (airTicking == null ? "?" : airTicking ? "在跑" : "未跑");
	}

	private static String num(double v) {
		return Double.isFinite(v) ? Long.toString(Math.round(v)) : "?";
	}
}
