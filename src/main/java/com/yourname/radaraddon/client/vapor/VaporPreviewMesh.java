package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * VAPOR-1 card §3.4: the minimal preview (one sheet layer over the upper wing surface, one white line per tip) and the debug
 * layer. Ship points go shipyard → world with the ship's render transform, resolved once per ship per frame
 * ({@link #frame}), then camera-relative. Plain translucent white (no additive blending); under a shader pack a quad with any
 * vertex below {@link #PACK_MIN_ALPHA} is left out (BSL lifts low alpha). One reused instance; render thread only.
 */
public final class VaporPreviewMesh {
	static final float LIFT = .1f, LEAD_ALPHA = .55f, PACK_MIN_ALPHA = .12f, TRAIL_ALPHA = .5f;
	static final int SHEET_STEPS = 4;
	private static final VaporPreviewMesh INSTANCE = new VaporPreviewMesh();

	private VertexConsumer out;
	private Matrix4f mat;
	private Vec3 cam;
	private boolean pack;
	private float light = 1f;
	/** Current ship frame: camera-relative origin (shipyard min corner of the scan) and the three ship axes in world. */
	private double ox, oy, oz;
	private final double[] ax = new double[9];
	private final float[] p = new float[3];
	private final double[] w = new double[3], w2 = new double[3];

	private VaporPreviewMesh() {}

	static VaporPreviewMesh begin(VertexConsumer out, Matrix4f mat, Vec3 cam, boolean pack) {
		VaporPreviewMesh m = INSTANCE;
		m.out = out;
		m.mat = mat;
		m.cam = cam;
		m.pack = pack;
		m.light = 1f;
		return m;
	}

	void light(float brightness) { light = brightness; }

	/** Resolves the ship's render transform at the scan's shipyard corner; false when VS cannot answer. */
	boolean frame(Object ship, WingScanEntry s) {
		Vec3 o = VsPhysics.pointToWorld(ship, new Vec3(s.minX, s.minY, s.minZ), true);
		Vec3 x = VsPhysics.pointToWorld(ship, new Vec3(s.minX + 1, s.minY, s.minZ), true);
		Vec3 y = VsPhysics.pointToWorld(ship, new Vec3(s.minX, s.minY + 1, s.minZ), true);
		Vec3 z = VsPhysics.pointToWorld(ship, new Vec3(s.minX, s.minY, s.minZ + 1), true);
		if (o == null || x == null || y == null || z == null) return false;
		ox = o.x - cam.x; oy = o.y - cam.y; oz = o.z - cam.z;
		ax[0] = x.x - o.x; ax[1] = x.y - o.y; ax[2] = x.z - o.z;
		ax[3] = y.x - o.x; ax[4] = y.y - o.y; ax[5] = y.z - o.z;
		ax[6] = z.x - o.x; ax[7] = z.y - o.y; ax[8] = z.z - o.z;
		return true;
	}

	/** Ship-relative (normal, chord, span) → camera-relative world, into {@code dst}. */
	private void toWorld(WingGeometry g, float n, float c, float s, double[] dst) {
		g.local(n, c, s, p);
		dst[0] = ox + ax[0] * p[0] + ax[3] * p[1] + ax[6] * p[2];
		dst[1] = oy + ax[1] * p[0] + ax[4] * p[1] + ax[7] * p[2];
		dst[2] = oz + ax[2] * p[0] + ax[5] * p[1] + ax[8] * p[2];
	}

	/** One quad per strip and chord step, from the leading edge to {@code 0.5 × chord × I} behind the trailing edge. */
	void sheet(WingGeometry g, int nose, float intensity) {
		float a0 = Math.min(1f, LEAD_ALPHA * intensity);
		int shade = (int) (255 * light);
		for (WingPanel panel : g.panels) {
			if (panel == null) continue;
			for (WingStrip st : panel.strips) {
				float lead = st.leading(nose), trail = st.trailing(nose), chord = st.chord();
				float dir = Math.signum(trail - lead), end = trail + dir * .5f * chord * intensity;
				float tLead = st.topLeading(nose) + LIFT, tTrail = st.topTrailing(nose) + LIFT;
				float s0 = st.span - .5f, s1 = st.span + .5f, total = Math.abs(end - lead);
				if (total <= 1e-3f) continue;
				for (int k = 0; k < SHEET_STEPS; k++) {
					float f0 = k / (float) SHEET_STEPS, f1 = (k + 1) / (float) SHEET_STEPS;
					float c0 = lead + (end - lead) * f0, c1 = lead + (end - lead) * f1;
					float al0 = a0 * (1 - f0), al1 = a0 * (1 - f1);
					if (pack && al1 < PACK_MIN_ALPHA) break;
					float h0 = height(c0, lead, trail, tLead, tTrail), h1 = height(c1, lead, trail, tLead, tTrail);
					vertex(g, h0, c0, s0, shade, al0);
					vertex(g, h0, c0, s1, shade, al0);
					vertex(g, h1, c1, s1, shade, al1);
					vertex(g, h1, c1, s0, shade, al1);
				}
			}
		}
	}

	private static float height(float c, float lead, float trail, float tLead, float tTrail) {
		float span = trail - lead;
		if (Math.abs(span) < 1e-4f) return tTrail;
		float f = Math.max(0f, Math.min(1f, (c - lead) / span));
		return tLead + (tTrail - tLead) * f;
	}

	private void vertex(WingGeometry g, float n, float c, float s, int shade, float alpha) {
		toWorld(g, n, c, s, w);
		out.vertex(mat, (float) w[0], (float) w[1], (float) w[2]).color(shade, shade, shade, (int) (255 * alpha)).endVertex();
	}

	/**
	 * A camera-facing ribbon through the trail's points, newest first; with {@code head} non-null the line starts at the tip's
	 * current render-transform point (call {@link #frame} for that ship first). Width 0.12 → 0.5, opacity to 0 with age.
	 */
	void trail(VaporTrail t, WingPanel head, WingGeometry g, int nose, double now, float gain) {
		int n = t.count + (head != null ? 1 : 0);
		if (n < 2) return;
		int shade = (int) (255 * light);
		float prevWidth = 0, prevAlpha = 0;
		double px = 0, py = 0, pz = 0;
		for (int k = 0; k < n; k++) {
			double x, y, z;
			float width, alpha;
			if (head != null && k == 0) {
				toWorld(g, head.tip.top, head.tip.chord(nose), head.tip.span, w2);
				x = w2[0]; y = w2[1]; z = w2[2];
				int i = t.at(0);
				width = .12f;
				alpha = TRAIL_ALPHA * t.alpha[i] * gain;
			} else {
				int i = t.at(k - (head != null ? 1 : 0));
				x = t.x[i] - cam.x; y = t.y[i] - cam.y; z = t.z[i] - cam.z;
				float age = (float) Math.max(0, (now - t.time[i]) / 20.0), f = Math.min(1f, age / t.life[i]);
				width = .12f + (.5f - .12f) * f;
				alpha = TRAIL_ALPHA * t.alpha[i] * gain * (1 - f);
			}
			if (k > 0) {
				double sx = x - px, sy = y - py, sz = z - pz;
				// side = segment × view ray (camera at the origin), normalised
				double cx = sy * pz - sz * py, cy = sz * px - sx * pz, cz = sx * py - sy * px;
				double len = Math.sqrt(cx * cx + cy * cy + cz * cz);
				if (len > 1e-6 && !(pack && (alpha < PACK_MIN_ALPHA || prevAlpha < PACK_MIN_ALPHA))) {
					cx /= len; cy /= len; cz /= len;
					float a0 = prevWidth * .5f, a1 = width * .5f;
					int al0 = (int) (255 * Math.min(1f, prevAlpha)), al1 = (int) (255 * Math.min(1f, alpha));
					out.vertex(mat, (float) (px - cx * a0), (float) (py - cy * a0), (float) (pz - cz * a0)).color(shade, shade, shade, al0).endVertex();
					out.vertex(mat, (float) (px + cx * a0), (float) (py + cy * a0), (float) (pz + cz * a0)).color(shade, shade, shade, al0).endVertex();
					out.vertex(mat, (float) (x + cx * a1), (float) (y + cy * a1), (float) (z + cz * a1)).color(shade, shade, shade, al1).endVertex();
					out.vertex(mat, (float) (x - cx * a1), (float) (y - cy * a1), (float) (z - cz * a1)).color(shade, shade, shade, al1).endVertex();
				}
			}
			px = x; py = y; pz = z;
			prevWidth = width;
			prevAlpha = alpha;
		}
	}

	/** Debug lines: wing-cell outlines on the upper surface (green), leading edge (yellow), tips (red crosses), normal (blue). */
	void debug(WingGeometry g, int nose) {
		for (WingPanel panel : g.panels) {
			if (panel == null) continue;
			for (int k = 0; k < panel.tops.length; k++) {
				float c = panel.cells[k * 2], s = panel.cells[k * 2 + 1], h = panel.tops[k] + .02f;
				line(g, h, c, s, h, c + 1, s, 0x40FF40);
				line(g, h, c + 1, s, h, c + 1, s + 1, 0x40FF40);
				line(g, h, c + 1, s + 1, h, c, s + 1, 0x40FF40);
				line(g, h, c, s + 1, h, c, s, 0x40FF40);
			}
			WingStrip prev = null;
			for (WingStrip st : panel.strips) {
				if (prev != null) line(g, prev.topLeading(nose) + .05f, prev.leading(nose), prev.span, st.topLeading(nose) + .05f,
						st.leading(nose), st.span, 0xFFFF20);
				prev = st;
			}
			float tc = panel.tip.chord(nose), ts = panel.tip.span, th = panel.tip.top + .05f;
			line(g, th, tc - .6f, ts, th, tc + .6f, ts, 0xFF2020);
			line(g, th, tc, ts - .6f, th, tc, ts + .6f, 0xFF2020);
			line(g, th - .6f, tc, ts, th + .6f, tc, ts, 0xFF2020);
		}
		float c = g.size[g.chordAxis] * .5f, s = g.size[g.spanAxis] * .5f, n = g.size[g.normalAxis];
		line(g, n, c, s, n + 4, c, s, 0x4060FF);
	}

	private void line(WingGeometry g, float n0, float c0, float s0, float n1, float c1, float s1, int rgb) {
		int r = rgb >> 16 & 255, gr = rgb >> 8 & 255, b = rgb & 255;
		toWorld(g, n0, c0, s0, w);
		out.vertex(mat, (float) w[0], (float) w[1], (float) w[2]).color(r, gr, b, 255).endVertex();
		toWorld(g, n1, c1, s1, w);
		out.vertex(mat, (float) w[0], (float) w[1], (float) w[2]).color(r, gr, b, 255).endVertex();
	}
}
