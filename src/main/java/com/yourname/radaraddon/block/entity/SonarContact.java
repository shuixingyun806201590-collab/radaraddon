package com.yourname.radaraddon.block.entity;

/**
 * 声纳接触。必须独立顶层类：挂在 {@link SonarBlockEntity} 上的内部 record
 * 会在 Forge {@code ModuleClassLoader} 下变成 {@code ClassNotFoundException}
 *（声纳 GUI / 墙屏 / PPI 每帧都会走到）。
 */
public final class SonarContact {
	public final long shipId;
	public final double x;
	public final double y;
	public final double z;
	public final double dist;
	public final float bearingDeg;
	public final float exposure;
	public final float snr;
	public final boolean inHydroBeam;

	public SonarContact(long shipId, double x, double y, double z, double dist,
	                    float bearingDeg, float exposure, float snr, boolean inHydroBeam) {
		this.shipId = shipId;
		this.x = x;
		this.y = y;
		this.z = z;
		this.dist = dist;
		this.bearingDeg = bearingDeg;
		this.exposure = exposure;
		this.snr = snr;
		this.inHydroBeam = inHydroBeam;
	}

	public long shipId() {
		return shipId;
	}

	public double x() {
		return x;
	}

	public double y() {
		return y;
	}

	public double z() {
		return z;
	}

	public double dist() {
		return dist;
	}

	public float bearingDeg() {
		return bearingDeg;
	}

	public float exposure() {
		return exposure;
	}

	public float snr() {
		return snr;
	}

	public boolean inHydroBeam() {
		return inHydroBeam;
	}
}
