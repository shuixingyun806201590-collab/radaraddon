package com.yourname.radaraddon.ai;

/** 一架飞机这一拍已经有的数。没有的项由调用方填 0 或 1，不在这里扫描世界。 */
public final class TacticalSample {
	public final double damageRatio;
	public final int ammo;
	public final double fuel;
	public final double range;
	public final double closing;
	public final double recentDamage;
	public final int friends;

	public TacticalSample(double damageRatio, int ammo, double fuel, double range, double closing,
			double recentDamage, int friends) {
		this.damageRatio = damageRatio;
		this.ammo = ammo;
		this.fuel = fuel;
		this.range = range;
		this.closing = closing;
		this.recentDamage = recentDamage;
		this.friends = friends;
	}
}
