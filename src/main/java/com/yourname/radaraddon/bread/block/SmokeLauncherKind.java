package com.yourname.radaraddon.bread.block;

import net.minecraft.util.StringRepresentable;

public enum SmokeLauncherKind implements StringRepresentable {
	SANXING("smokelaunchersanxing", 4, 1.6, false),
	MIXED("multiplesmokelauncherfuhe", 12, 0.6, false),
	MIXED_SHASE("multiplesmokelauncherfuheshase", 12, 0.6, true);

	private final String id;
	private final int maxAmmo;
	private final double along;
	private final boolean shase;

	SmokeLauncherKind(String id, int maxAmmo, double along, boolean shase) {
		this.id = id;
		this.maxAmmo = maxAmmo;
		this.along = along;
		this.shase = shase;
	}

	public String id() {
		return id;
	}

	public int maxAmmo() {
		return maxAmmo;
	}

	public double along() {
		return along;
	}

	public boolean shase() {
		return shase;
	}

	@Override
	public String getSerializedName() {
		return id;
	}
}
