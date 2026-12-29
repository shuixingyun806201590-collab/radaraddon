package com.yourname.radaraddon.ai.acm;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Launch envelope tables (Rmax = max kinematic range vs a non-maneuvering target, Rne = no-escape range vs a
 * target that turns away at once) per missile kind, as a function of own speed (b/t), altitude difference
 * (target minus own, blocks), target aspect (deg; 0 = target nose on me / hot, 180 = flying straight away)
 * and target speed (b/t). Generated offline by tools/ai/acm_wez_gen.py and shipped as
 * data/radaraddon/acm/wez.json; a conservative built-in table is used when the resource is missing or bad.
 * Pure (plain java.io only).
 */
public final class AcmWez {
	public static final String RESOURCE = "/data/radaraddon/acm/wez.json";
	private static volatile AcmWez shared;

	private final double[][] axes;
	private final double[][] rmax = new double[AcmKinds.COUNT][];
	private final double[][] rne = new double[AcmKinds.COUNT][];
	private final boolean fallback;

	private AcmWez(double[][] axes, boolean fallback) {
		this.axes = axes;
		this.fallback = fallback;
	}

	public boolean isFallback() {
		return fallback;
	}

	public boolean has(int k) {
		return k > 0 && k < AcmKinds.COUNT && rmax[k] != null && rne[k] != null;
	}

	public double rmax(int k, double ownSpeed, double altDiff, double aspectDeg, double tgtSpeed) {
		if (!has(k)) return 0.0;
		return interp(rmax[k], ownSpeed, altDiff, aspectDeg, tgtSpeed);
	}

	public double rne(int k, double ownSpeed, double altDiff, double aspectDeg, double tgtSpeed) {
		if (!has(k)) return 0.0;
		return interp(rne[k], ownSpeed, altDiff, aspectDeg, tgtSpeed);
	}

	private double interp(double[] table, double a0, double a1, double a2, double a3) {
		double[] q = {a0, a1, Math.abs(wrap(a2)), a3};
		int[] lo = new int[4];
		double[] t = new double[4];
		for (int d = 0; d < 4; d++) {
			double[] ax = axes[d];
			double v = Double.isFinite(q[d]) ? q[d] : ax[0];
			if (ax.length == 1 || v <= ax[0]) {
				lo[d] = 0;
				t[d] = 0.0;
			} else if (v >= ax[ax.length - 1]) {
				lo[d] = ax.length - 2;
				t[d] = 1.0;
			} else {
				int j = 0;
				while (j < ax.length - 2 && v > ax[j + 1]) j++;
				lo[d] = j;
				t[d] = (v - ax[j]) / (ax[j + 1] - ax[j]);
			}
		}
		double sum = 0.0;
		for (int c = 0; c < 16; c++) {
			double w = 1.0;
			int idx = 0;
			for (int d = 0; d < 4; d++) {
				int bit = (c >> d) & 1;
				int n = axes[d].length;
				int ii = n == 1 ? 0 : lo[d] + bit;
				if (n == 1 && bit == 1) {
					w = 0.0;
					break;
				}
				w *= n == 1 ? 1.0 : (bit == 1 ? t[d] : 1.0 - t[d]);
				idx = idx * n + ii;
			}
			if (w != 0.0) sum += w * table[idx];
		}
		return sum;
	}

	private static double wrap(double deg) {
		double a = deg % 360.0;
		if (a > 180.0) a -= 360.0;
		if (a < -180.0) a += 360.0;
		return a;
	}

	private static double[] doubles(Object o, String what) {
		if (!(o instanceof List<?> list) || list.isEmpty()) throw new IllegalArgumentException("bad " + what);
		double[] out = new double[list.size()];
		for (int i = 0; i < out.length; i++) {
			Object v = list.get(i);
			if (!(v instanceof Double dv) || !Double.isFinite(dv)) throw new IllegalArgumentException("bad " + what);
			out[i] = dv;
		}
		return out;
	}

	public static AcmWez fromJson(String text) {
		Object root = AcmJson.parse(text);
		if (!(root instanceof Map<?, ?> m)) throw new IllegalArgumentException("root");
		Object axesObj = m.get("axes");
		if (!(axesObj instanceof Map<?, ?> am)) throw new IllegalArgumentException("axes");
		double[][] axes = {
				doubles(am.get("ownSpeed"), "ownSpeed"),
				doubles(am.get("altDiff"), "altDiff"),
				doubles(am.get("aspect"), "aspect"),
				doubles(am.get("tgtSpeed"), "tgtSpeed")};
		for (double[] ax : axes) {
			for (int i = 1; i < ax.length; i++) {
				if (!(ax[i] > ax[i - 1])) throw new IllegalArgumentException("axis not increasing");
			}
		}
		int cells = axes[0].length * axes[1].length * axes[2].length * axes[3].length;
		Object kindsObj = m.get("kinds");
		if (!(kindsObj instanceof Map<?, ?> km)) throw new IllegalArgumentException("kinds");
		AcmWez w = new AcmWez(axes, false);
		int loaded = 0;
		for (Map.Entry<?, ?> e : km.entrySet()) {
			int kind = AcmKinds.parse(String.valueOf(e.getKey()));
			if (kind == AcmKinds.NONE || !(e.getValue() instanceof Map<?, ?> tm)) continue;
			double[] a = doubles(tm.get("rmax"), "rmax");
			double[] b = doubles(tm.get("rne"), "rne");
			if (a.length != cells || b.length != cells) throw new IllegalArgumentException("cell count");
			for (int i = 0; i < cells; i++) {
				if (a[i] < 0.0 || b[i] < 0.0 || b[i] > a[i]) throw new IllegalArgumentException("rne > rmax");
			}
			w.rmax[kind] = a;
			w.rne[kind] = b;
			loaded++;
		}
		if (loaded == 0) throw new IllegalArgumentException("no kinds");
		return w;
	}

	/** Conservative built-in table (head-on / tail only, one speed and altitude). */
	public static AcmWez fallback() {
		double[][] axes = {{2.5}, {0.0}, {0.0, 180.0}, {2.5}};
		AcmWez w = new AcmWez(axes, true);
		w.rmax[AcmKinds.IR] = new double[] {1200.0, 500.0};
		w.rne[AcmKinds.IR] = new double[] {600.0, 250.0};
		w.rmax[AcmKinds.SARH] = new double[] {4000.0, 1600.0};
		w.rne[AcmKinds.SARH] = new double[] {1800.0, 700.0};
		// Missing/damaged data pack: conservative lower bounds from the legacy radar table.
		w.rmax[AcmKinds.ARH_MED] = w.rmax[AcmKinds.ARH_MED_2] = w.rmax[AcmKinds.SARH];
		w.rne[AcmKinds.ARH_MED] = w.rne[AcmKinds.ARH_MED_2] = w.rne[AcmKinds.SARH];
		w.rmax[AcmKinds.ARH_FAR] = new double[] {6000.0, 2500.0};
		w.rne[AcmKinds.ARH_FAR] = new double[] {2600.0, 1000.0};
		return w;
	}

	public static AcmWez load(InputStream in) {
		if (in == null) return fallback();
		try (InputStream s = in) {
			ByteArrayOutputStream buf = new ByteArrayOutputStream();
			byte[] b = new byte[8192];
			int n;
			while ((n = s.read(b)) > 0) buf.write(b, 0, n);
			return fromJson(buf.toString(StandardCharsets.UTF_8));
		} catch (Throwable t) {
			return fallback();
		}
	}

	/** Shared table from the jar resource, loaded once. */
	public static AcmWez shared() {
		AcmWez w = shared;
		if (w == null) {
			w = load(AcmWez.class.getResourceAsStream(RESOURCE));
			shared = w;
		}
		return w;
	}
}
