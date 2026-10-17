package com.yourname.radaraddon.ai.acm;

/** Result of {@link AcmDefense#choose}. Immutable top-level class. */
public final class AcmDefenseChoice {
	public final int mode;
	public final double dx;
	public final double dy;
	public final double dz;
	public final double speed;
	public final int decoy;

	public AcmDefenseChoice(int mode, double dx, double dy, double dz, double speed, int decoy) {
		this.mode = mode;
		this.dx = dx;
		this.dy = dy;
		this.dz = dz;
		this.speed = speed;
		this.decoy = decoy;
	}

	public String label() {
		return AcmDefense.name(mode);
	}
}
