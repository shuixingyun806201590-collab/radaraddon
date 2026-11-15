package com.yourname.radaraddon.airc;

/**
 * AIRC: the hydrostatic sums of one evaluation, in volumes (m3) and first moments (m4, grid coordinates): what the envelope displaces
 * and the water inside the units. The caller turns them into newtons (times scale * density * g) about its centre of mass. Mutable
 * holder, one per thread; top-level.
 */
public final class AircForce {
	public double dispVol, dispMx, dispMy, dispMz;
	/** The area of the sea surface inside the envelope, m2: the displaced volume grows by this per metre the hull sinks. */
	public double waterplane;
	public double waterVol, waterMx, waterMy, waterMz;
	/** Envelope boxes cut by the sea surface and pools whose water level was solved, in the last evaluation (for the benchmarks). */
	public int cutBoxes, solvedUnits;
	final double[] scratch = new double[AircClip.SLOTS];
	final double[] sum = new double[AircClip.SLOTS];
	final int[] stack = new int[96];

	/** Net lifting volume: displaced minus flooded, m3. */
	public double netVol() {
		return dispVol - waterVol;
	}

	/**
	 * The torque arm sums about the point c, in ship axes, per unit of (scale * density * g): {@code sum (r - c) x u * volume}, buoyancy
	 * positive and water weight negative. out[0..2].
	 */
	public void armCross(AircPose p, double cx, double cy, double cz, double[] out) {
		double rx = (dispMx - dispVol * cx) - (waterMx - waterVol * cx);
		double ry = (dispMy - dispVol * cy) - (waterMy - waterVol * cy);
		double rz = (dispMz - dispVol * cz) - (waterMz - waterVol * cz);
		out[0] = ry * p.uz - rz * p.uy;
		out[1] = rz * p.ux - rx * p.uz;
		out[2] = rx * p.uy - ry * p.ux;
	}
}
