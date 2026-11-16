package com.yourname.radaraddon.airc;

/**
 * AIRC-2a: an opening as the flow sees it in one pose: how its area is spread over height. A rectangle whose two edges rise by
 * G1 <= G2 has a trapezoid for that spread (rising over G1, level, falling over G1); an opening lying nearly flat is given
 * {@code band} of height, so a level passing it does not switch the whole area inside one step. The integrals of the square
 * root law over a stretch of height are closed forms of the trapezoid's straight pieces. A mutable holder the solver reuses;
 * top-level, no Minecraft types.
 */
public final class AircPortalFlow {
	/** A rise of the short edge under this (m) is not worth a sloping piece: the closed form would cancel there. */
	private static final double FLAT_EDGE = 1.0e-3;

	private final double[] from = new double[3], to = new double[3], w0 = new double[3], w1 = new double[3];
	private int pieces;
	/** The heights (above the sea) the area lies between, and the area (m2). */
	public double lo, hi, area;
	/** How much of the opening's normal is vertical (1 = a hatch lying flat, 0 = a door), and whether side b is the upper one. */
	public double normalUp;
	public boolean bAbove;

	public void set(AircPortal p, AircPose pose, double band) {
		int ua = p.uAxis(), va = p.vAxis();
		double un = axis(pose, p.axis), uu = axis(pose, ua), uv = axis(pose, va);
		double lenU = p.u1 - p.u0, lenV = p.v1 - p.v0;
		double h = pose.h0 + un * p.plane + uu * p.u0 + uv * p.v0 + Math.min(0, uu * lenU) + Math.min(0, uv * lenV);
		double gu = Math.abs(uu) * lenU, gv = Math.abs(uv) * lenV;
		double g1 = Math.min(gu, gv), g2 = Math.max(gu, gv);
		area = lenU * lenV;
		normalUp = Math.abs(un);
		bAbove = un > 0;
		if (g1 + g2 < band) g2 = band - g1;
		if (g1 < FLAT_EDGE) {
			// the same area about the same middle height, without the two slivers of slope
			h += 0.5 * g1;
			g1 = 0;
		}
		double top = area / g2;
		pieces = 0;
		if (g1 > 0) piece(h, h + g1, 0, top);
		if (g2 > g1) piece(h + g1, h + g2, top, top);
		if (g1 > 0) piece(h + g2, h + g2 + g1, top, 0);
		lo = h;
		hi = h + g1 + g2;
	}

	private void piece(double a, double b, double wa, double wb) {
		from[pieces] = a;
		to[pieces] = b;
		w0[pieces] = wa;
		w1[pieces++] = wb;
	}

	private static double axis(AircPose p, int axis) {
		return axis == 0 ? p.ux : axis == 1 ? p.uy : p.uz;
	}

	/** The lowest height of an opening in a pose, without building the pieces. */
	public static double lowest(AircPortal p, AircPose pose) {
		double un = axis(pose, p.axis), uu = axis(pose, p.uAxis()), uv = axis(pose, p.vAxis());
		return pose.h0 + un * p.plane + uu * p.u0 + uv * p.v0 + Math.min(0, uu * (p.u1 - p.u0)) + Math.min(0, uv * (p.v1 - p.v0));
	}

	/** The area between two heights. */
	public double areaBetween(double low, double high) {
		double sum = 0;
		for (int i = 0; i < pieces; i++) {
			double a = from[i], l = Math.max(a, low), h = Math.min(to[i], high);
			if (h <= l) continue;
			double k = (w1[i] - w0[i]) / (to[i] - a);
			sum += (h - l) * (2 * w0[i] + k * (l - a) + k * (h - a)) * 0.5;
		}
		return sum;
	}

	/**
	 * The square root law summed over the heights [low, high]: {@code jet} the integral of sqrt(neutral - h) (water over gas,
	 * high <= neutral), otherwise of sqrt(h - neutral) (gas over water, low >= neutral), each times the area per metre.
	 */
	public double rootSum(double low, double high, double neutral, boolean jet) {
		double sum = 0;
		for (int i = 0; i < pieces; i++) {
			double a = from[i], l = Math.max(a, low), h = Math.min(to[i], high);
			if (h <= l) continue;
			double k = (w1[i] - w0[i]) / (to[i] - a);
			// the area per metre carried on to the neutral height
			double alpha = w0[i] + k * (neutral - a);
			if (jet) {
				double x1 = Math.max(neutral - l, 0), x0 = Math.max(neutral - h, 0);
				sum += (2.0 / 3.0) * alpha * (pow15(x1) - pow15(x0)) - (2.0 / 5.0) * k * (pow25(x1) - pow25(x0));
			} else {
				double x0 = Math.max(l - neutral, 0), x1 = Math.max(h - neutral, 0);
				sum += (2.0 / 3.0) * alpha * (pow15(x1) - pow15(x0)) + (2.0 / 5.0) * k * (pow25(x1) - pow25(x0));
			}
		}
		return Math.max(sum, 0);
	}

	private static double pow15(double x) {
		return x * Math.sqrt(x);
	}

	private static double pow25(double x) {
		return x * x * Math.sqrt(x);
	}
}
