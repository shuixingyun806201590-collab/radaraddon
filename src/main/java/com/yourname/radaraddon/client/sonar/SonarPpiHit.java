package com.yourname.radaraddon.client.sonar;

/** 声纳船体点击多边形。必须独立顶层类，禁止 {@code SonarPpiHulls$Hit}。 */
public final class SonarPpiHit {
	final float cx, cy, minX, minY, maxX, maxY;
	final float[] xs, ys;
	final int n;

	SonarPpiHit(float cx, float cy, float minX, float minY, float maxX, float maxY,
			int[] ixs, int[] iys, int n) {
		this.cx = cx;
		this.cy = cy;
		this.minX = minX;
		this.minY = minY;
		this.maxX = maxX;
		this.maxY = maxY;
		this.n = n;
		this.xs = new float[n];
		this.ys = new float[n];
		for (int i = 0; i < n; i++) {
			this.xs[i] = ixs[i];
			this.ys[i] = iys[i];
		}
	}

	SonarPpiHit(float cx, float cy, float minX, float minY, float maxX, float maxY,
			float[] xs, float[] ys, int n) {
		this.cx = cx;
		this.cy = cy;
		this.minX = minX;
		this.minY = minY;
		this.maxX = maxX;
		this.maxY = maxY;
		this.xs = xs;
		this.ys = ys;
		this.n = n;
	}

	boolean contains(double x, double y, double pad) {
		if (x < minX - pad || x > maxX + pad || y < minY - pad || y > maxY + pad) return false;
		if (n < 3) return Math.hypot(x - cx, y - cy) <= pad + 4;
		boolean in = false;
		for (int i = 0, j = n - 1; i < n; j = i++) {
			float yi = ys[i], yj = ys[j];
			if ((yi > y) == (yj > y)) continue;
			float xi = xs[i], xj = xs[j];
			double xint = xi + (xj - xi) * (y - yi) / (yj - yi);
			if (x < xint) in = !in;
		}
		if (in) return true;
		return Math.hypot(x - cx, y - cy) <= pad + 3;
	}
}
