package com.yourname.radaraddon.ai;

/**
 * 一次雷达门限结果。顶层类，勿写成内部 record。
 */
public final class BvrRadarShot {

	public static final BvrRadarShot NONE = new BvrRadarShot(400.0, 45 * 20, false, true, 0.0f);

	public final double rMax;
	public final int coolTicks;
	public final boolean hasRing;
	public final boolean weak;
	/** 0–1，朝向回波 / 峰值。 */
	public final float quality;

	public BvrRadarShot(double rMax, int coolTicks, boolean hasRing, boolean weak) {
		this(rMax, coolTicks, hasRing, weak, hasRing ? (weak ? 0.3f : 0.85f) : 0.0f);
	}

	public BvrRadarShot(double rMax, int coolTicks, boolean hasRing, boolean weak, float quality) {
		this.rMax = rMax;
		this.coolTicks = coolTicks;
		this.hasRing = hasRing;
		this.weak = weak;
		this.quality = Float.isFinite(quality) ? Math.max(0.0f, Math.min(1.0f, quality)) : 0.0f;
	}
}
