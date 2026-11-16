package com.yourname.radaraddon.airc;

/**
 * AIRC: the dry room of a ship's chambers that lies under the sea: what pushes the ship up. Of every pool, the part under the
 * sea's plane less the part under its own water (when that stands lower than the sea); a pool whose water stands as high as
 * the sea outside, or higher, has no dry room under the sea. Volume, first moments (grid coordinates), the area the sea's
 * plane cuts out of that dry room (how fast the volume grows as the ship sinks), and all the dry room there is (the most
 * the volume can come to). A holder to be kept and filled again; one instance belongs to one thread.
 */
public final class AircLift {
	public double vol, mx, my, mz, area, room;
	private final double[] s = new double[AircClip.SLOTS], sea = new double[AircClip.SLOTS], own = new double[AircClip.SLOTS];

	/** The pose's heights are heights above the sea (the sea at 0). water[q]: m3 in pool q (null: none anywhere). */
	public void of(AircTopology t, double[] water, AircPose p) {
		vol = mx = my = mz = area = room = 0;
		double plane = -p.h0;
		for (int q = 0; q < t.poolUnits.length; q++) {
			double full = t.poolVolume[q], w = water == null || q >= water.length || !(water[q] > 0) ? 0 : Math.min(water[q], full);
			room += full - w;
			if (w >= full * (1 - 1.0e-12)) continue;
			below(t, q, p, plane, sea);
			if (!(sea[AircClip.VOL] > 0)) continue;
			if (w > 0) {
				double level = AircHydro.poolLevel(t, q, p, w, Double.NaN, s);
				if (level >= plane) continue;
				below(t, q, p, level, own);
			} else own[AircClip.VOL] = own[AircClip.MX] = own[AircClip.MY] = own[AircClip.MZ] = 0;
			double v = sea[AircClip.VOL] - own[AircClip.VOL];
			if (!(v > 0)) continue;
			vol += v;
			mx += sea[AircClip.MX] - own[AircClip.MX];
			my += sea[AircClip.MY] - own[AircClip.MY];
			mz += sea[AircClip.MZ] - own[AircClip.MZ];
			area += sea[AircClip.AREA];
		}
	}

	/** The part of a pool under the plane u.x = eta: out[VOL], out[MX..MZ] (grid coordinates), out[AREA] (the plane inside the pool). */
	private void below(AircTopology t, int pool, AircPose p, double eta, double[] out) {
		double ux = p.ux, uy = p.uy, uz = p.uz, v = 0, x = 0, y = 0, z = 0, a = 0;
		for (int i : t.poolUnits[pool]) {
			AircBox b = t.units[i];
			double lo = ux * (ux >= 0 ? b.x0 : b.x1) + uy * (uy >= 0 ? b.y0 : b.y1) + uz * (uz >= 0 ? b.z0 : b.z1);
			if (eta <= lo) continue;
			double sx = b.x1 - b.x0, sy = b.y1 - b.y0, sz = b.z1 - b.z0;
			if (eta - lo >= Math.abs(ux) * sx + Math.abs(uy) * sy + Math.abs(uz) * sz) {
				double bv = sx * sy * sz;
				v += bv;
				x += bv * 0.5 * (b.x0 + b.x1);
				y += bv * 0.5 * (b.y0 + b.y1);
				z += bv * 0.5 * (b.z0 + b.z1);
				continue;
			}
			AircClip.signed(sx, sy, sz, ux, uy, uz, eta - lo, s);
			double bv = s[AircClip.VOL];
			v += bv;
			a += s[AircClip.AREA];
			x += bv * b.x0 + s[AircClip.MX];
			y += bv * b.y0 + s[AircClip.MY];
			z += bv * b.z0 + s[AircClip.MZ];
		}
		out[AircClip.VOL] = v;
		out[AircClip.MX] = x;
		out[AircClip.MY] = y;
		out[AircClip.MZ] = z;
		out[AircClip.AREA] = a;
	}
}
