package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * VAPOR-1 card §3.4: the minimal preview (one sheet layer over the upper wing surface, one white line per tip) and the debug
 * layer. Ship points go shipyard → world with the ship's render transform, resolved once per ship per frame
 * ({@link #setFrame}), then camera-relative. Plain translucent white (no additive blending); under a shader pack a quad with any
 * vertex below {@link #PACK_MIN_ALPHA} is left out (BSL lifts low alpha). One reused instance; render thread only.
 */
public final class VaporPreviewMesh {
	static final float LIFT = .06f, LEAD_ALPHA = .85f, PACK_MIN_ALPHA = .12f, TRAIL_ALPHA = .75f, PUFF_ALPHA = .65f, SHEET_TAIL = 1f;
	/** Blocks of width per block of distance that keep a tip line about a pixel wide (70° fov at 720 lines). */
	static final double MIN_PIXEL = .0022;
	static final int SHEET_STEPS = 6;
	static final float[] LAYER_ALPHA = {1f, .7f, .5f}, LAYER_LIFT = {0f, .5f, 1f};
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
		m.noUv = false;
		return m;
	}

	/**
	 * Untextured trail ribbons (position + colour) with transparent edges: the shader-pack path of puffs mode (user 11-24 BSL
	 * recording: the textured ribbon under a pack had opaque edges and read as a hard white plank; the untextured vertex-alpha
	 * path is the one that stays soft under BSL, as the puffs' fans do).
	 */
	static VaporPreviewMesh beginColour(VertexConsumer out, Matrix4f mat, Vec3 cam) {
		VaporPreviewMesh m = begin(out, mat, cam, false);
		m.noUv = true;
		return m;
	}

	private boolean noUv;

	private VertexConsumer at(float x, float y, float z, float u, float v) {
		VertexConsumer c = out.vertex(mat, x, y, z);
		return noUv ? c : c.uv(u, v);
	}

	void light(float brightness) { light = brightness; }

	/** Uses a part frame (origin, local x / y / z axes in world; see {@link VaporPart#frame}) for the next shapes. */
	void setFrame(double[] f) {
		ox = f[0] - cam.x; oy = f[1] - cam.y; oz = f[2] - cam.z;
		System.arraycopy(f, 3, ax, 0, 9);
	}

	/** Ship-relative (normal, chord, span) → camera-relative world, into {@code dst}. */
	private void toWorld(WingGeometry g, float n, float c, float s, double[] dst) {
		g.local(n, c, s, p);
		dst[0] = ox + ax[0] * p[0] + ax[3] * p[1] + ax[6] * p[2];
		dst[1] = oy + ax[1] * p[0] + ax[4] * p[1] + ax[7] * p[2];
		dst[2] = oz + ax[2] * p[0] + ax[5] * p[1] + ax[8] * p[2];
	}

	/**
	 * VAPOR-2 sheet, textured with the noise texture (call between a textured begin and draw). Per strip and chord step up to
	 * {@code layers} shells: the first on the surface, the others lifted by the local thickness (0.15 blocks at the leading edge
	 * to 0.8 at the tail). Opacity: densest at the leading edge, falling off towards the tail, the root and the tip, fainter per
	 * layer. The noise flows backwards along the chord ({@code time} in seconds), each layer at its own speed.
	 */
	void sheet(WingGeometry g, int nose, float intensity, double time, int layers) {
		float a0 = Math.min(1f, LEAD_ALPHA * intensity);
		for (WingPanel panel : g.panels) {
			if (panel == null) continue;
			int count = panel.strips.length;
			for (int si = 0; si < count; si++) {
				WingStrip st = panel.strips[si];
				float lead = st.leading(nose), trail = st.trailing(nose), chord = st.chord();
				float dir = Math.signum(trail - lead), end = trail + dir * SHEET_TAIL * chord * intensity;
				float tLead = st.topLeading(nose), tTrail = st.topTrailing(nose);
				float s0 = st.span - .5f, s1 = st.span + .5f, total = Math.abs(end - lead);
				if (total <= 1e-3f) continue;
				// root / tip fade: the outermost and innermost strips are thinner
				float t = count <= 1 ? .5f : si / (float) (count - 1);
				float spanFade = .6f + .4f * (float) Math.sin(Math.PI * (.12f + .76f * t));
				for (int layer = 0; layer < layers; layer++) {
					// One integer UV shift for the whole layer preserves repeat sampling and small frame-to-frame motion.
					double flowPhase = time * (.9 + .45 * layer);
					float layerAlpha = LAYER_ALPHA[layer], flow = (float) (flowPhase - Math.floor(flowPhase)), vOff = layer * .37f;
					for (int k = 0; k < SHEET_STEPS; k++) {
						float f0 = k / (float) SHEET_STEPS, f1 = (k + 1) / (float) SHEET_STEPS;
						float c0 = lead + (end - lead) * f0, c1 = lead + (end - lead) * f1;
						float al0 = a0 * spanFade * layerAlpha * profile(f0), al1 = a0 * spanFade * layerAlpha * profile(f1);
						if (pack && (al0 < PACK_MIN_ALPHA || al1 < PACK_MIN_ALPHA)) break;
						float h0 = height(c0, lead, trail, tLead, tTrail) + LIFT + thickness(f0, chord) * LAYER_LIFT[layer];
						float h1 = height(c1, lead, trail, tLead, tTrail) + LIFT + thickness(f1, chord) * LAYER_LIFT[layer];
						float v0 = Math.abs(c0 - lead) / 6f - flow + vOff, v1 = Math.abs(c1 - lead) / 6f - flow + vOff;
						float u0 = s0 / 2f + layer * .21f, u1 = s1 / 2f + layer * .21f;
						tex(g, h0, c0, s0, u0, v0, al0);
						tex(g, h0, c0, s1, u1, v0, al0);
						tex(g, h1, c1, s1, u1, v1, al1);
						tex(g, h1, c1, s0, u0, v1, al1);
					}
				}
			}
		}
	}

	/** Opacity along the sheet, 1 at the leading edge, 0 at the tail end. */
	static float profile(float f) {
		return (float) Math.pow(1 - f, .9);
	}

	/** Sheet thickness at fraction {@code f} along it, blocks: thin at the leading edge, up to 0.45 chord (capped) at the tail. */
	static float thickness(float f, float chord) {
		return .15f + Math.min(2.5f, .45f * chord) * f;
	}

	/**
	 * VAPOR-2 volume puffs (puff texture): camera-facing soft puffs spread through the sheet's volume so it reads as fog, not a
	 * coat, from any side. Per strip four puffs ride back from the leading edge past the tail on a cycle of about 1.2 s (seeded
	 * per strip so they do not pulse together), rising through the local thickness and growing as they go; opacity follows the
	 * sheet's front-dense profile.
	 */
	void puffs(WingGeometry g, int nose, float intensity, double time, Vec3 right, Vec3 up) {
		float a0 = Math.min(1f, PUFF_ALPHA * intensity);
		for (WingPanel panel : g.panels) {
			if (panel == null) continue;
			int count = panel.strips.length;
			for (int si = 0; si < count; si++) {
				WingStrip st = panel.strips[si];
				float lead = st.leading(nose), trail = st.trailing(nose), chord = st.chord();
				float dir = Math.signum(trail - lead), end = trail + dir * SHEET_TAIL * chord * intensity;
				float tLead = st.topLeading(nose), tTrail = st.topTrailing(nose);
				float t = count <= 1 ? .5f : si / (float) (count - 1);
				float spanFade = .6f + .4f * (float) Math.sin(Math.PI * (.12f + .76f * t));
				for (int j = 0; j < 4; j++) {
					double seed = si * .618 + panel.side * .27 + j / 4.0;
					double phase = time / 1.2 + seed;
					float f = (float) (phase - Math.floor(phase));
					float c = lead + (end - lead) * f;
					float th = thickness(f, chord);
					float h = height(c, lead, trail, tLead, tTrail) + LIFT + th * (.35f + .3f * (float) Math.sin(seed * 7.1));
					float alpha = a0 * spanFade * profile(f * .85f) * Math.min(1f, f * 8f);
					if (pack && alpha < PACK_MIN_ALPHA) continue;
					float r = (.4f + .9f * th) * (.75f + .45f * (float) Math.sin(seed * 3.3));
					toWorld(g, h, c, st.span + (float) Math.sin(seed * 5.7) * .35f, w);
					double rx = right.x * r, ry = right.y * r, rz = right.z * r, ux = up.x * r, uy = up.y * r, uz = up.z * r;
					int q = (int) (seed * 4) & 3;
					quadTex(w[0] - rx - ux, w[1] - ry - uy, w[2] - rz - uz, q, 0, alpha);
					quadTex(w[0] + rx - ux, w[1] + ry - uy, w[2] + rz - uz, q, 1, alpha);
					quadTex(w[0] + rx + ux, w[1] + ry + uy, w[2] + rz + uz, q, 2, alpha);
					quadTex(w[0] - rx + ux, w[1] - ry + uy, w[2] - rz + uz, q, 3, alpha);
				}
			}
		}
	}

	private static final float[] CU = {0, 1, 1, 0}, CV = {1, 1, 0, 0};

	/** A billboard corner with its texture corner turned by {@code turn} quarter turns. */
	private void quadTex(double x, double y, double z, int turn, int corner, float alpha) {
		int k = (corner + turn) & 3;
		color(out.vertex(mat, (float) x, (float) y, (float) z).uv(CU[k], CV[k]), alpha).endVertex();
	}

	private static float height(float c, float lead, float trail, float tLead, float tTrail) {
		float span = trail - lead;
		if (Math.abs(span) < 1e-4f) return tTrail;
		float f = Math.max(0f, Math.min(1f, (c - lead) / span));
		return tLead + (tTrail - tLead) * f;
	}

	private void tex(WingGeometry g, float n, float c, float s, float u, float v, float alpha) {
		toWorld(g, n, c, s, w);
		color(out.vertex(mat, (float) w[0], (float) w[1], (float) w[2]).uv(u, v), alpha).endVertex();
	}

	/** Cool white, dimmed by the light of the place. */
	private VertexConsumer color(VertexConsumer v, float alpha) {
		float kr = noUv ? VaporPuffs.PACK_R : 1f, kg = noUv ? VaporPuffs.PACK_G : 1f;
		int r = (int) (243 * light * kr), gr = (int) (247 * light * kg), b = (int) (255 * light);
		return v.color(r, gr, b, (int) (255 * Math.max(0f, Math.min(1f, alpha))));
	}

	/**
	 * VAPOR-2 tip vortex (noise texture): a camera-facing ribbon through the trail's points, newest first, soft at both edges
	 * (opaque middle line) except under a shader pack. With {@code head} non-null it starts at the tip's current render-frame
	 * point (call {@link #setFrame} for that part first). Width 0.15 → 0.9 blocks with age, never under about a pixel; a slight
	 * sideways wobble grows with age; the texture is pinned to the air (v from each point's birth time).
	 */
	void trail(VaporTrail t, WingPanel head, WingGeometry g, int nose, double now, float gain) {
		if (head != null && (g == null || !g.ownsTip(head))) head = null;
		int n = t.count + (head != null ? 1 : 0);
		if (n < 2) return;
		// Share an integer origin across the whole ribbon; fract-ing each point separately would create UV seams.
		double vOrigin = Math.floor(now * .05);
		float prevWidth = 0, prevAlpha = 0, prevV = 0;
		double px = 0, py = 0, pz = 0;
		for (int k = 0; k < n; k++) {
			double x, y, z;
			float width, alpha, v;
			if (head != null && k == 0) {
				toWorld(g, head.tip.top, head.tip.chord(nose), head.tip.span, w2);
				x = w2[0]; y = w2[1]; z = w2[2];
				int i = t.at(0);
				width = .2f;
				alpha = TRAIL_ALPHA * t.alpha[i] * gain * .6f;
				v = (float) (now * .05 - vOrigin);
			} else {
				int i = t.at(k - (head != null ? 1 : 0));
				float age = (float) Math.max(0, (now - t.time[i]) / 20.0), f = Math.min(1f, age / t.life[i]);
				width = .25f + 1.15f * (float) Math.sqrt(f);
				alpha = TRAIL_ALPHA * t.alpha[i] * gain * (float) Math.pow(1 - f, 1.2);
				v = (float) (t.time[i] * .05 - vOrigin);
				// Continuous age, not the point's changing list index: appending a new tip must not move old points.
				double wob = Math.sin(t.time[i] * .9 + (Math.max(0, now - t.time[i]) + 1) * .4) * .12 * f;
				x = t.x[i] - cam.x + wob; y = t.y[i] - cam.y + wob * .6; z = t.z[i] - cam.z - wob * .4;
			}
			double dist = Math.sqrt(x * x + y * y + z * z);
			width = Math.max(width, (float) (dist * MIN_PIXEL));
			if (k > 0) {
				double sx = x - px, sy = y - py, sz = z - pz;
				double cx = sy * pz - sz * py, cy = sz * px - sx * pz, cz = sx * py - sy * px;
				double len = Math.sqrt(cx * cx + cy * cy + cz * cz);
				if (len > 1e-6 && !(pack && (alpha < PACK_MIN_ALPHA || prevAlpha < PACK_MIN_ALPHA))) {
					cx /= len; cy /= len; cz /= len;
					float a0 = prevWidth * .5f, a1 = width * .5f, edge0 = pack ? prevAlpha : 0f, edge1 = pack ? alpha : 0f;
					// two quads: edge - middle - edge, the middle opaque, the edges transparent (soft)
					for (int sd = -1; sd <= 1; sd += 2) {
						color(at((float) (px + sd * cx * a0), (float) (py + sd * cy * a0), (float) (pz + sd * cz * a0), sd < 0 ? 0f : 1f, prevV), edge0).endVertex();
						color(at((float) px, (float) py, (float) pz, .5f, prevV), prevAlpha).endVertex();
						color(at((float) x, (float) y, (float) z, .5f, v), alpha).endVertex();
						color(at((float) (x + sd * cx * a1), (float) (y + sd * cy * a1), (float) (z + sd * cz * a1), sd < 0 ? 0f : 1f, v), edge1).endVertex();
					}
				}
			}
			px = x; py = y; pz = z;
			prevWidth = width;
			prevAlpha = alpha;
			prevV = v;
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
