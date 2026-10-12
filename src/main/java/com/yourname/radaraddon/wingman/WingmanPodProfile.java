package com.yourname.radaraddon.wingman;

import net.minecraft.util.Mth;

/**
 * 站台光电三模式。顶层枚举，禁止做成内部类。
 */
public enum WingmanPodProfile {
	CRUISE(0.45, 1.35, 10.0, "静默巡航"),
	STRIKE(1.70, 0.55, 32.0, "空中打击"),
	LOYAL(1.00, 1.00, 12.0, "忠诚僚机");

	public final double rcsScale;
	public final double speedMul;
	public final double turnR;
	public final String labelZh;

	WingmanPodProfile(double rcsScale, double speedMul, double turnR, String labelZh) {
		this.rcsScale = rcsScale;
		this.speedMul = speedMul;
		this.turnR = turnR;
		this.labelZh = labelZh;
	}

	public static WingmanPodProfile byOrdinal(int ord) {
		WingmanPodProfile[] v = values();
		return v[Mth.clamp(ord, 0, v.length - 1)];
	}

	public WingmanPodProfile next() {
		WingmanPodProfile[] v = values();
		return v[(ordinal() + 1) % v.length];
	}

	public boolean weaponsAllowed() {
		return this != CRUISE;
	}
}
