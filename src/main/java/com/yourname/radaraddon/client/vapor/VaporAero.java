package com.yourname.radaraddon.client.vapor;

/**
 * VAPOR-3D aerodynamics and condensation (card §1). Pure algorithm, no Minecraft types; safe on a worker thread.
 * <ul>
 * <li>Vortex lattice: one horseshoe vortex per strip (bound leg on the quarter chord at the upper surface, trailing legs
 * {@link #TRAIL_CHORDS} chords aft), control point at three quarters chord; flow tangency solved for a unit angle of attack, then
 * scaled to the lift coefficient {@code CL = min(1.6, 0.35 n (60 / V)²)}: the same load needs the same lift whatever the speed
 * (review 3D-1), so the cooling over the wing follows the load, not the speed.</li>
 * <li>Velocity of the air past the aircraft: free stream (-V, 0, 0) plus Biot–Savart of every leg, regularised by a core
 * radius proportional to the chord.</li>
 * <li>Adiabatic cooling {@code ΔT = (|u|² - V²) / (2 c_p)}; condensation source {@code (ΔT - ΔT_dew) / ΔT_span}, 0..1.</li>
 * <li>Droplets are carried aft and evaporate: density = max over upstream points of the source times
 * {@code exp(-distance / (V τ))}.</li>
 * <li>Tip vortex: Lamb–Oseen core {@code r_c² = r_c0² + 4 ν t}, circulation decaying with {@link #TIP_DECAY}; the condensed tube
 * reaches the radius where the core's pressure deficit cools the air by {@code ΔT_dew}.</li>
 * </ul>
 * Units: blocks = metres, seconds, kelvin. The dew-point depression is calibrated so that a 60 m/s aircraft starts showing
 * vapour at about 2.2 g (user 11-23 decision). Costs are capped: at most {@link #MAX_STRIPS} strips (neighbours merged) and
 * {@link #MAX_POINTS} grid points (spacing grows).
 */
public final class VaporAero {
	static final double CP = 1005.0;
	/** Dew-point depression (K) and the cooling above it that counts as fully condensed. Calibrated: see the class comment. */
	static final double DEW = 1.15, DEW_SPAN = .7;
	static final double TRAIL_CHORDS = 30, CORE_CHORDS = .18;
	/** Evaporation time constant (s) of the droplets carried aft. */
	static final double EVAPORATE = .16;
	/** Tip vortex: initial core radius as a share of the half span, eddy viscosity (m²/s), circulation decay time (s). */
	static final double TIP_CORE = .028, TIP_NU = .02, TIP_DECAY = 4.0;

	private VaporAero() {}

	/** Calibration speed (m/s) of the lift-coefficient law, and the cost caps (review 3D-2). */
	static final double REF_SPEED = 60;
	static final int MAX_STRIPS = 64, MAX_POINTS = 60_000;

	/** Lift coefficient asked of the wing at load factor n and speed V: lift = n m g is fixed, so CL ∝ n / V². */
	public static double liftCoefficient(double n, double speed) {
		double ratio = REF_SPEED / Math.max(1, speed);
		return Math.max(0, Math.min(1.6, .35 * n * ratio * ratio));
	}

	/** Circulation per strip (m²/s) for speed V and load factor n. */
	public static double[] circulation(VaporWing w, double speed, double n) {
		w = merged(bridged(w));
		int m = w.count;
		double[] gamma = new double[m];
		if (m == 0 || speed <= 0) return gamma;
		double[][] a = new double[m][m + 1];
		double[] v = new double[3];
		for (int i = 0; i < m; i++) {
			double cx = w.xLe[i] - .75 * w.chord(i), cy = w.y[i], cz = w.z[i];
			for (int j = 0; j < m; j++) {
				horseshoe(w, j, cx, cy, cz, 1.0, v);
				a[i][j] = v[1];
			}
			a[i][m] = -1.0; // free stream normal component for a unit angle of attack and unit speed
		}
		double[] unit = solve(a, m);
		double lift = 0;
		for (int j = 0; j < m; j++) lift += unit[j] * 2 * w.halfWidth[j];
		double area = w.area(), clUnit = area > 0 ? 2 * lift / area : 0;
		double scale = clUnit > 1e-9 ? liftCoefficient(n, speed) / clUnit * speed : 0;
		for (int j = 0; j < m; j++) {
			// review 3D-3: near-coincident strips (overlapping parts) make the system near singular; a strip cannot carry more
			// than about CL 3 worth of circulation
			double g = unit[j] * scale, cap = 1.5 * speed * w.chord(j);
			gamma[j] = Double.isFinite(g) ? Math.max(-cap, Math.min(cap, g)) : 0;
		}
		return gamma;
	}

	/**
	 * Lift is carried across the fuselage (user 11-24: two heavy streams by the wing roots, the F-15 reference spreads flat). The
	 * strips stop at the fuselage, so without this the circulation drops to zero at both roots and two strong root vortices
	 * condense. The gap between the innermost left and right strips gets virtual strips one block wide, chord and height
	 * interpolated between them (lattice only; the field's chordwise loading treats them like the others).
	 */
	static VaporWing bridged(VaporWing w) {
		double leftIn = -Double.MAX_VALUE, rightIn = Double.MAX_VALUE;
		int li = -1, ri = -1;
		for (int i = 0; i < w.count; i++) {
			if (w.side[i] == 0 && w.z[i] + w.halfWidth[i] > leftIn) { leftIn = w.z[i] + w.halfWidth[i]; li = i; }
			if (w.side[i] == 1 && w.z[i] - w.halfWidth[i] < rightIn) { rightIn = w.z[i] - w.halfWidth[i]; ri = i; }
		}
		if (li < 0 || ri < 0 || rightIn - leftIn < .5) return w;
		double gap = rightIn - leftIn, span = 0;
		for (int i = 0; i < w.count; i++) span = Math.max(span, Math.abs(w.z[i] - (leftIn + rightIn) / 2) + w.halfWidth[i]);
		if (gap > span) return w; // two separate aircraft-like halves: leave alone
		int n = (int) Math.ceil(gap);
		double width = gap / n;
		VaporWing out = new VaporWing(w.count + n);
		for (int i = 0; i < w.count; i++) out.set(i, w.z[i], w.halfWidth[i], w.xLe[i], w.xTe[i], w.y[i], w.side[i]);
		for (int k = 0; k < n; k++) {
			double t = (k + .5) / n, z = leftIn + (k + .5) * width;
			out.set(w.count + k, z, width / 2, w.xLe[li] + (w.xLe[ri] - w.xLe[li]) * t, w.xTe[li] + (w.xTe[ri] - w.xTe[li]) * t,
					w.y[li] + (w.y[ri] - w.y[li]) * t, t < .5 ? 0 : 1);
		}
		return out;
	}

	/** At most {@link #MAX_STRIPS} strips: neighbouring strips on the same side merged pairwise until it fits. */
	static VaporWing merged(VaporWing w) {
		while (w.count > MAX_STRIPS) {
			Integer[] order = new Integer[w.count];
			for (int i = 0; i < w.count; i++) order[i] = i;
			final VaporWing src = w;
			java.util.Arrays.sort(order, (a, b) -> src.side[a] != src.side[b] ? src.side[a] - src.side[b] : Double.compare(src.z[a], src.z[b]));
			java.util.List<int[]> pairs = new java.util.ArrayList<>();
			for (int i = 0; i < order.length; i++) {
				if (i + 1 < order.length && w.side[order[i]] == w.side[order[i + 1]]) { pairs.add(new int[]{order[i], order[i + 1]}); i++; }
				else pairs.add(new int[]{order[i]});
			}
			VaporWing out = new VaporWing(pairs.size());
			for (int k = 0; k < pairs.size(); k++) {
				int[] p = pairs.get(k);
				if (p.length == 1) { out.set(k, w.z[p[0]], w.halfWidth[p[0]], w.xLe[p[0]], w.xTe[p[0]], w.y[p[0]], w.side[p[0]]); continue; }
				int a = p[0], b = p[1];
				double z0 = Math.min(w.z[a] - w.halfWidth[a], w.z[b] - w.halfWidth[b]), z1 = Math.max(w.z[a] + w.halfWidth[a], w.z[b] + w.halfWidth[b]);
				out.set(k, (z0 + z1) / 2, (z1 - z0) / 2, (w.xLe[a] + w.xLe[b]) / 2, (w.xTe[a] + w.xTe[b]) / 2, Math.max(w.y[a], w.y[b]), w.side[a]);
			}
			if (out.count == w.count) break;
			w = out;
		}
		return w;
	}

	/** Velocity (m/s) the strip's horseshoe of circulation {@code gamma} induces at (px, py, pz), into {@code out}. */
	static void horseshoe(VaporWing w, int j, double px, double py, double pz, double gamma, double[] out) {
		out[0] = out[1] = out[2] = 0;
		double c = w.chord(j), xq = w.xLe[j] - .25 * c, y = w.y[j], z0 = w.z[j] - w.halfWidth[j], z1 = w.z[j] + w.halfWidth[j];
		double far = xq - TRAIL_CHORDS * c, core = CORE_CHORDS * c;
		segment(far, y, z0, xq, y, z0, px, py, pz, gamma, core, out);
		segment(xq, y, z0, xq, y, z1, px, py, pz, gamma, core, out);
		segment(xq, y, z1, far, y, z1, px, py, pz, gamma, core, out);
	}

	/** Biot–Savart of a straight vortex segment A→B with a regularised core, added into {@code out}. */
	static void segment(double ax, double ay, double az, double bx, double by, double bz, double px, double py, double pz,
			double gamma, double core, double[] out) {
		double r1x = px - ax, r1y = py - ay, r1z = pz - az, r2x = px - bx, r2y = py - by, r2z = pz - bz;
		double cx = r1y * r2z - r1z * r2y, cy = r1z * r2x - r1x * r2z, cz = r1x * r2y - r1y * r2x;
		double r0x = bx - ax, r0y = by - ay, r0z = bz - az;
		double l0sq = r0x * r0x + r0y * r0y + r0z * r0z;
		double cross = cx * cx + cy * cy + cz * cz + core * core * l0sq;
		double l1 = Math.sqrt(r1x * r1x + r1y * r1y + r1z * r1z), l2 = Math.sqrt(r2x * r2x + r2y * r2y + r2z * r2z);
		if (cross < 1e-12 || l1 < 1e-9 || l2 < 1e-9) return;
		double dot = r0x * (r1x / l1 - r2x / l2) + r0y * (r1y / l1 - r2y / l2) + r0z * (r1z / l1 - r2z / l2);
		double k = gamma / (4 * Math.PI) * dot / cross;
		out[0] += k * cx;
		out[1] += k * cy;
		out[2] += k * cz;
	}

	/**
	 * Thin-airfoil chordwise loading for the field (not the lattice solve): a strip's circulation spread over three bound
	 * vortices at 6 %, 34 % and 70 % chord with the weights of γ(x) ∝ √((1 - x) / x) integrated over [0, .25], [.25, .6],
	 * [.6, 1]; lifted a little off the surface, with a small core. The suction then hugs the upper surface and peaks at the
	 * leading edge, as on a real wing, instead of a cylinder round one quarter-chord line.
	 */
	static final double[] CHORD_AT = {.0625, .3375, .7}, CHORD_WEIGHT = {.609, .267, .124};
	static final double SURFACE_CORE = .07, SURFACE_LIFT = .03;

	/** The field's version of {@link #horseshoe}: the strip's circulation over the three chordwise bound vortices. */
	static void loaded(VaporWing w, int j, double px, double py, double pz, double gamma, double[] out, double[] tmp) {
		out[0] = out[1] = out[2] = 0;
		double c = w.chord(j), y = w.y[j] + SURFACE_LIFT * c, z0 = w.z[j] - w.halfWidth[j], z1 = w.z[j] + w.halfWidth[j];
		double core = SURFACE_CORE * c;
		for (int k = 0; k < CHORD_AT.length; k++) {
			double x = w.xLe[j] - CHORD_AT[k] * c, far = x - TRAIL_CHORDS * c, g = gamma * CHORD_WEIGHT[k];
			tmp[0] = tmp[1] = tmp[2] = 0;
			segment(far, y, z0, x, y, z0, px, py, pz, g, core, tmp);
			segment(x, y, z0, x, y, z1, px, py, pz, g, core, tmp);
			segment(x, y, z1, far, y, z1, px, py, pz, g, core, tmp);
			out[0] += tmp[0]; out[1] += tmp[1]; out[2] += tmp[2];
		}
	}

	/** Adiabatic cooling (K) at a point: positive where the air runs faster than the free stream. */
	static double cooling(VaporWing w, double[] gamma, double speed, double px, double py, double pz, double[] tmp) {
		double ux = -speed, uy = 0, uz = 0;
		double[] part = new double[3];
		for (int j = 0; j < w.count; j++) {
			if (gamma[j] == 0) continue;
			loaded(w, j, px, py, pz, gamma[j], tmp, part);
			ux += tmp[0];
			uy += tmp[1];
			uz += tmp[2];
		}
		return (ux * ux + uy * uy + uz * uz - speed * speed) / (2 * CP);
	}

	/** Condensation source 0..1 for a cooling. */
	static double source(double cooling) {
		return Math.max(0, Math.min(1, (cooling - DEW) / DEW_SPAN));
	}

	/**
	 * The condensation density grid around the wing for speed V and load n, spacing {@code h} (≤ 0 = automatic, about 48 points
	 * along the longest side). Advection is along -x (the grid's x axis is the chord).
	 */
	public static VaporField field(VaporWing w, double speed, double n, double h) {
		w = merged(bridged(w));
		double[] gamma = circulation(w, speed, n);
		double x0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y0 = Double.MAX_VALUE, y1 = -Double.MAX_VALUE, z0 = Double.MAX_VALUE,
				z1 = -Double.MAX_VALUE, chord = 0;
		for (int i = 0; i < w.count; i++) {
			x0 = Math.min(x0, w.xTe[i]);
			x1 = Math.max(x1, w.xLe[i]);
			y0 = Math.min(y0, w.y[i]);
			y1 = Math.max(y1, w.y[i]);
			z0 = Math.min(z0, w.z[i] - w.halfWidth[i]);
			z1 = Math.max(z1, w.z[i] + w.halfWidth[i]);
			chord = Math.max(chord, w.chord(i));
		}
		if (w.count == 0) return new VaporField(1, 1, 1, 0, 0, 0, 1, new float[1], 0, 0, speed, 0);
		double tail = Math.min(12, Math.max(1.5, 3 * speed * EVAPORATE));
		x0 -= tail;
		x1 += .5;
		y0 -= .5;
		y1 += Math.max(1.5, .6 * chord);
		z0 -= 1;
		z1 += 1;
		double longest = Math.max(x1 - x0, Math.max(y1 - y0, z1 - z0));
		if (h <= 0) h = Math.max(.15, Math.min(.6, longest / 64));
		// review 3D-2: at most MAX_POINTS grid points; the spacing grows instead
		double volume = (x1 - x0) * (y1 - y0) * (z1 - z0);
		while (true) {
			long pts = (long) (Math.ceil((x1 - x0) / h) + 1) * (long) (Math.ceil((y1 - y0) / h) + 1) * (long) (Math.ceil((z1 - z0) / h) + 1);
			if (pts <= MAX_POINTS) break;
			h = Math.max(h * 1.1, Math.cbrt(volume / MAX_POINTS));
		}
		int nx = (int) Math.ceil((x1 - x0) / h) + 1, ny = (int) Math.ceil((y1 - y0) / h) + 1, nz = (int) Math.ceil((z1 - z0) / h) + 1;
		float[] d = new float[nx * ny * nz];
		double[] tmp = new double[3];
		double decay = Math.exp(-h / Math.max(1e-3, speed * EVAPORATE)), max = 0;
		for (int k = 0; k < nz; k++) for (int j = 0; j < ny; j++) {
			double carried = 0;
			// sweep from the nose (largest x) aft: what condensed upstream is carried here, evaporating
			for (int i = nx - 1; i >= 0; i--) {
				double cool = cooling(w, gamma, speed, x0 + i * h, y0 + j * h, z0 + k * h, tmp);
				max = Math.max(max, cool);
				carried = Math.max(source(cool), carried * decay);
				d[(k * ny + j) * nx + i] = (float) carried;
			}
		}
		double left = 0, right = 0;
		for (int i = 0; i < w.count; i++) {
			if (w.side[i] == 0) left = Math.max(left, gamma[i]);
			else right = Math.max(right, gamma[i]);
		}
		return new VaporField(nx, ny, nz, x0, y0, z0, h, d, left, right, speed, max);
	}

	/** Initial tip-vortex core radius for a half span (blocks). */
	public static double tipCore(double halfSpan) {
		return Math.max(.08, TIP_CORE * halfSpan);
	}

	/**
	 * Condensed radius (blocks) of a tip vortex {@code age} seconds old, of initial circulation {@code gamma0} and initial core
	 * {@code core0}; 0 when its core no longer cools the air past the dew point.
	 */
	public static double tubeRadius(double gamma0, double core0, double age) {
		double gamma = gamma0 * Math.exp(-age / TIP_DECAY), rc = Math.sqrt(core0 * core0 + 4 * TIP_NU * age);
		if (gamma <= 0 || rc <= 0) return 0;
		// Lamb–Oseen: cooling(r) = (Γ / 2π rc)² / c_p · F(r / rc), F(x) = ∫_x^∞ (1 - e^{-s²})² / s³ ds
		double scale = Math.pow(gamma / (2 * Math.PI * rc), 2) / CP;
		double need = DEW / scale;
		if (oseen(0) <= need) return 0;
		double lo = 0, hi = 8;
		for (int it = 0; it < 40; it++) {
			double mid = (lo + hi) * .5;
			if (oseen(mid) > need) lo = mid;
			else hi = mid;
		}
		return lo * rc;
	}

	/** Cooling (K) at the centre of a tip vortex of that age, for the tube's opacity. */
	public static double tubeCoreCooling(double gamma0, double core0, double age) {
		double gamma = gamma0 * Math.exp(-age / TIP_DECAY), rc = Math.sqrt(core0 * core0 + 4 * TIP_NU * age);
		return Math.pow(gamma / (2 * Math.PI * rc), 2) / CP * oseen(0);
	}

	private static final double[] OSEEN = new double[161];

	static {
		// F(x) tabulated on x in [0, 8] by 0.05, integrated from far out inwards
		double step = .05, sum = 0;
		OSEEN[160] = 1 / (2 * 64.0); // tail beyond 8: ∫ 1/s³ = 1/(2 x²)
		sum = OSEEN[160];
		for (int i = 159; i >= 0; i--) {
			double a = i * step, b = a + step;
			sum += (integrand(a) + 4 * integrand((a + b) / 2) + integrand(b)) * step / 6;
			OSEEN[i] = sum;
		}
	}

	private static double integrand(double s) {
		if (s < 1e-6) return 0; // (1 - e^{-s²})² / s³ → s as s → 0
		double e = 1 - Math.exp(-s * s);
		return e * e / (s * s * s);
	}

	static double oseen(double x) {
		if (x >= 8) return 1 / (2 * x * x);
		double f = x / .05;
		int i = (int) f;
		return OSEEN[i] + (OSEEN[Math.min(160, i + 1)] - OSEEN[i]) * (f - i);
	}

	/** Gaussian elimination with partial pivoting on an m × (m + 1) augmented matrix. */
	static double[] solve(double[][] a, int m) {
		for (int c = 0; c < m; c++) {
			int p = c;
			for (int r = c + 1; r < m; r++) if (Math.abs(a[r][c]) > Math.abs(a[p][c])) p = r;
			double[] t = a[c]; a[c] = a[p]; a[p] = t;
			double piv = a[c][c];
			if (Math.abs(piv) < 1e-12) continue;
			for (int r = c + 1; r < m; r++) {
				double f = a[r][c] / piv;
				if (f == 0) continue;
				for (int k = c; k <= m; k++) a[r][k] -= f * a[c][k];
			}
		}
		double[] x = new double[m];
		for (int r = m - 1; r >= 0; r--) {
			double s = a[r][m];
			for (int k = r + 1; k < m; k++) s -= a[r][k] * x[k];
			x[r] = Math.abs(a[r][r]) < 1e-12 ? 0 : s / a[r][r];
		}
		return x;
	}
}
