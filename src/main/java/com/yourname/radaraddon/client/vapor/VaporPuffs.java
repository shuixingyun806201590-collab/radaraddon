package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Random;

/**
 * VAPOR-P (user 11-24, reference: the F-15E photo): condensation as thousands of soft puffs released into the air. Puffs live in
 * world coordinates (the air is still; the aircraft flies out of them, so the curtain behind the wing forms by itself), drift
 * with a little induced flow and turbulence, grow and evaporate. Puffs come from the aero model's condensation cells (the tip
 * vortices are drawn as VAPOR-2 ribbons, user 11-24). A puff shows only
 * once the drawn (interpolated) aircraft has passed its birth time, so vapour never sits ahead of the wing.
 * Drawing: without a shader pack a textured soft quad per puff; under a pack (whose entity-solid program keeps vertex alpha but
 * not texture alpha) a small fan opaque in the middle and clear at the rim. Structure-of-arrays, no allocation per puff.
 * Render / client thread only.
 */
final class VaporPuffs {
	static final int CAP = 32000;
	static final int SHEET = 0;
	private static final ResourceLocation PUFF = new ResourceLocation("radaraddon", "textures/misc/vapor_puff.png");
	private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("vaporPuffs", 262144);
	private static final double[] x = new double[CAP], y = new double[CAP], z = new double[CAP];
	private static final float[] vx = new float[CAP], vy = new float[CAP], vz = new float[CAP];
	/** Half-length vector a puff is stretched along (the flow), world; zero = round. */
	private static final float[] ex = new float[CAP], ey = new float[CAP], ez = new float[CAP];
	private static final double[] birth = new double[CAP];
	private static final float[] life = new float[CAP], size0 = new float[CAP], size1 = new float[CAP], alpha = new float[CAP], light = new float[CAP];
	/** Stable for a puff's whole life, including swap-remove; does not consume the emission random stream. */
	private static final float[] rotation = new float[CAP];
	private static int rotationSequence;
	private static final byte[] kind = new byte[CAP];
	/**
	 * Owner slot of a puff riding with an aircraft, -1 = in the air. User 11-24: vapour fixed in the world slid back over the wing
	 * as the aircraft flew on ("跟不上 VS 实体") — the condensation over a wing is a standing zone of the pressure field, so those
	 * puffs keep position, velocity and stretch in the aircraft's local frame and are drawn through the same VS render transform
	 * as the ship. Only the curtain behind the trailing edge is left in the air.
	 */
	private static final byte[] owner = new byte[CAP];
	/**
	 * Height of a puff in its cloud, 0 (bottom) .. 1 (top). User 11-24 on the first BSL fix: "感觉bsl光影下云变成了雾" — flat grey
	 * haze. A cumulus-like cloud is lit on top and darker underneath; drawn strongly under a pack, faintly without.
	 */
	private static final float[] shade = new float[CAP];
	private static int last = -1;
	static final int SLOTS = 64;
	/**
	 * Under a shader pack (user 11-24 BSL recording: the cloud tuned without a pack became a glowing, opaque white ball): BSL
	 * lights and blooms the vapour. The later cloud-shape correction restored all puffs; these scales tune their colour,
	 * opacity and size, without skipping alternating array slots.
	 */
	static final float PACK_BRIGHT = .8f, PACK_ALPHA = .85f, PACK_SIZE = .9f;
	/** Under a pack, red / green relative to blue: BSL lights the vapour with its warm sun, which turned it yellow; vapour stays white. */
	static final float PACK_R = .84f, PACK_G = .91f;
	/** Under a pack: radius fraction of a puff's solid core. */
	static final double CORE = .55;
	private static final double[][] FRAMES = new double[SLOTS][12];
	private static final boolean[] FRAME_OK = new boolean[SLOTS];
	private static int count;
	private static final Random RNG = new Random(20261124);

	private VaporPuffs() {}

	static int count() { return count; }

	/** Debug (`/radar_vapor here`): puffs drawn last frame, and of those riding with an aircraft. */
	static int drawn, drawnRiding;

	static void clear() { count = 0; last = -1; rotationSequence = 0; drawn = drawnRiding = 0; }

	static Random rng() { return RNG; }

	/**
	 * Adds a puff; when full, overwrites a random older one (keeps the newest vapour). {@code sx, sy, sz}: half-length vector to
	 * stretch it along the flow (user 11-24: round puffs read as bubbles; vapour streams in streaks along the flow).
	 */
	static void add(double px, double py, double pz, float dvx, float dvy, float dvz, float sx, float sy, float sz, double birthTick,
			float lifeSeconds, float s0, float s1, float a, float lit, int k) {
		add(px, py, pz, dvx, dvy, dvz, sx, sy, sz, birthTick, lifeSeconds, s0, s1, a, lit, k, -1);
	}

	/** As {@link #add}, riding with owner slot {@code slot} (position, velocity, stretch in its local frame) when ≥ 0. */
	static void add(double px, double py, double pz, float dvx, float dvy, float dvz, float sx, float sy, float sz, double birthTick,
			float lifeSeconds, float s0, float s1, float a, float lit, int k, int slot) {
		int i = count < CAP ? count++ : RNG.nextInt(CAP);
		rotation[i] = (float) (((rotationSequence++ & 0xffff) * 2.399) % 6.283);
		owner[i] = (byte) slot;
		shade[i] = .6f;
		last = i;
		x[i] = px; y[i] = py; z[i] = pz; vx[i] = dvx; vy[i] = dvy; vz[i] = dvz; ex[i] = sx; ey[i] = sy; ez[i] = sz;
		birth[i] = birthTick; life[i] = lifeSeconds; size0[i] = s0; size1[i] = s1; alpha[i] = a; light[i] = lit; kind[i] = (byte) k;
	}

	/** Drops evaporated puffs (swap-remove). */
	static void prune(double tick) {
		for (int i = 0; i < count; i++) {
			if ((tick - birth[i]) / 20.0 < life[i]) continue;
			int last = --count;
			x[i] = x[last]; y[i] = y[last]; z[i] = z[last]; vx[i] = vx[last]; vy[i] = vy[last]; vz[i] = vz[last];
			ex[i] = ex[last]; ey[i] = ey[last]; ez[i] = ez[last];
			birth[i] = birth[last]; life[i] = life[last]; size0[i] = size0[last]; size1[i] = size1[last];
			rotation[i] = rotation[last];
			alpha[i] = alpha[last]; light[i] = light[last]; kind[i] = kind[last]; owner[i] = owner[last]; shade[i] = shade[last];
			i--;
		}
	}

	/** Render frame (origin + local axes in world) of owner {@code slot} this frame; null = not drawable. */
	static void frame(int slot, double[] f) {
		if (slot < 0 || slot >= SLOTS) return;
		FRAME_OK[slot] = f != null;
		if (f != null) System.arraycopy(f, 0, FRAMES[slot], 0, 12);
	}

	static void clearFrames() { java.util.Arrays.fill(FRAME_OK, false); }

	/** Sets the cloud height (0 bottom .. 1 top) of the puff added last. */
	static void shadeLast(float h) {
		if (last >= 0) shade[last] = Math.max(0, Math.min(1, h));
	}

	/** The aircraft in {@code slot} is gone: its riding puffs go too (the slot may be reused). */
	static void drop(int slot) {
		if (slot < 0) return;
		for (int i = 0; i < count; i++) if (owner[i] == slot) life[i] = 0;
	}

	/**
	 * Draws every puff born by {@code shownTick} (the time the interpolated aircraft is drawn at). {@code right} / {@code up}:
	 * camera axes for the billboards.
	 */
	static void draw(Matrix4f mat, Vec3 cam, Vec3 right, Vec3 up, double shownTick, boolean pack, float gain) {
		if (count == 0 || !MESH.tryEnter()) return;
		int oldTexture = RenderSystem.getShaderTexture(0);
		try {
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(false);
			RenderSystem.disableCull();
			RenderSystem.setShaderColor(1, 1, 1, 1);
			BufferBuilder out;
			if (pack) {
				RenderSystem.setShader(GameRenderer::getPositionColorShader);
				out = MESH.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
			} else {
				RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
				RenderSystem.setShaderTexture(0, PUFF);
				out = MESH.beginWorldTexture(VertexFormat.Mode.QUADS);
			}
			double rx = right.x, ry = right.y, rz = right.z, ux = up.x, uy = up.y, uz = up.z;
			// view axis (sign irrelevant): the stretch is projected onto the screen plane
			double fx = ry * uz - rz * uy, fy = rz * ux - rx * uz, fz = rx * uy - ry * ux;
			drawn = drawnRiding = 0;
			for (int i = 0; i < count; i++) {
				double age = (shownTick - birth[i]) / 20.0;
				if (age < 0 || age >= life[i]) continue;
				double f = age / life[i];
				// fade in over the first 8 %, out with the rest (evaporation), grow from size0 to size1
				double a = alpha[i] * gain * Math.min(1, f / .08) * (1 - f) * (1 - f) * (pack ? PACK_ALPHA : 1);
				if (a < .004) continue;
				double s = (size0[i] + (size1[i] - size0[i]) * Math.sqrt(f)) * (pack ? PACK_SIZE : 1);
				double px = x[i] + vx[i] * age, py = y[i] + vy[i] * age, pz = z[i] + vz[i] * age;
				float sxi = ex[i], syi = ey[i], szi = ez[i];
				int o = owner[i];
				if (o >= 0) {
					if (!FRAME_OK[o]) continue;
					double[] F = FRAMES[o];
					double lx = px, ly = py, lz = pz;
					px = F[0] + F[3] * lx + F[6] * ly + F[9] * lz;
					py = F[1] + F[4] * lx + F[7] * ly + F[10] * lz;
					pz = F[2] + F[5] * lx + F[8] * ly + F[11] * lz;
					sxi = (float) (F[3] * ex[i] + F[6] * ey[i] + F[9] * ez[i]);
					syi = (float) (F[4] * ex[i] + F[7] * ey[i] + F[10] * ez[i]);
					szi = (float) (F[5] * ex[i] + F[8] * ey[i] + F[11] * ez[i]);
				}
				px -= cam.x; py -= cam.y; pz -= cam.z;
				drawn++;
				if (o >= 0) drawnRiding++;
				// older vapour a touch greyer: thinner, less light scattered back
				float sh = shade[i];
				float l = light[i] * (float) (1 - .12 * f) * (pack ? PACK_BRIGHT * (.66f + .44f * sh) : .92f + .08f * sh);
				int r = (int) (246 * l * (pack ? PACK_R : 1f)), g = (int) (249 * l * (pack ? PACK_G : 1f)), b = Math.min(255, (int) (255 * l));
				int al = (int) (255 * Math.min(1, a));
				double ax, ay, az, bx, by, bz;
				double d = sxi * fx + syi * fy + szi * fz;
				double qx = sxi - d * fx, qy = syi - d * fy, qz = szi - d * fz, ql = Math.sqrt(qx * qx + qy * qy + qz * qz);
				if (ql > .02) {
					// an ellipse along the flow as seen on screen: half-length stretch + size, half-width size
					double k = (ql + s) / ql;
					ax = qx * k; ay = qy * k; az = qz * k;
					double cx = fy * qz - fz * qy, cy = fz * qx - fx * qz, cz = fx * qy - fy * qx, cl = Math.sqrt(cx * cx + cy * cy + cz * cz);
					bx = cx / cl * s; by = cy / cl * s; bz = cz / cl * s;
				} else {
					// A puff keeps its turn when another puff dies and this one moves to its array slot.
					double ang = rotation[i], c = Math.cos(ang) * s, sn = Math.sin(ang) * s;
					ax = rx * c + ux * sn; ay = ry * c + uy * sn; az = rz * c + uz * sn;
					bx = ux * c - rx * sn; by = uy * c - ry * sn; bz = uz * c - rz * sn;
				}
				if (pack) {
					// two rings: a solid core (to 55 % of the radius, nearly the centre's opacity) and a quick fade to a clear rim, so the
					// cloud keeps an outline instead of a haze; the puff's upper side a little brighter than its lower side
					int ai = (int) (al * .78f);
					double sl = Math.max(1e-6, s);
					for (int k = 0; k < 6; k++) {
						double t0 = k * Math.PI / 3, t1 = (k + 1) * Math.PI / 3;
						double c0 = Math.cos(t0), s0 = Math.sin(t0), c1 = Math.cos(t1), s1 = Math.sin(t1);
						double ix0 = (ax * c0 + bx * s0) * CORE, iy0 = (ay * c0 + by * s0) * CORE, iz0 = (az * c0 + bz * s0) * CORE;
						double ix1 = (ax * c1 + bx * s1) * CORE, iy1 = (ay * c1 + by * s1) * CORE, iz1 = (az * c1 + bz * s1) * CORE;
						float k0 = (float) (1 + .14 * Math.max(-1, Math.min(1, iy0 / (sl * CORE)))), k1 = (float) (1 + .14 * Math.max(-1, Math.min(1, iy1 / (sl * CORE))));
						int r0 = Math.min(255, (int) (r * k0)), g0 = Math.min(255, (int) (g * k0)), b0 = Math.min(255, (int) (b * k0));
						int r1 = Math.min(255, (int) (r * k1)), g1 = Math.min(255, (int) (g * k1)), b1 = Math.min(255, (int) (b * k1));
						out.vertex(mat, (float) px, (float) py, (float) pz).color(r, g, b, al).endVertex();
						out.vertex(mat, (float) (px + ix0), (float) (py + iy0), (float) (pz + iz0)).color(r0, g0, b0, ai).endVertex();
						out.vertex(mat, (float) (px + ix1), (float) (py + iy1), (float) (pz + iz1)).color(r1, g1, b1, ai).endVertex();
						// core edge -> clear rim
						double ox0 = px + ax * c0 + bx * s0, oy0 = py + ay * c0 + by * s0, oz0 = pz + az * c0 + bz * s0;
						double ox1 = px + ax * c1 + bx * s1, oy1 = py + ay * c1 + by * s1, oz1 = pz + az * c1 + bz * s1;
						out.vertex(mat, (float) (px + ix0), (float) (py + iy0), (float) (pz + iz0)).color(r0, g0, b0, ai).endVertex();
						out.vertex(mat, (float) ox0, (float) oy0, (float) oz0).color(r0, g0, b0, 0).endVertex();
						out.vertex(mat, (float) ox1, (float) oy1, (float) oz1).color(r1, g1, b1, 0).endVertex();
						out.vertex(mat, (float) (px + ix0), (float) (py + iy0), (float) (pz + iz0)).color(r0, g0, b0, ai).endVertex();
						out.vertex(mat, (float) ox1, (float) oy1, (float) oz1).color(r1, g1, b1, 0).endVertex();
						out.vertex(mat, (float) (px + ix1), (float) (py + iy1), (float) (pz + iz1)).color(r1, g1, b1, ai).endVertex();
					}
				} else {
					out.vertex(mat, (float) (px - ax - bx), (float) (py - ay - by), (float) (pz - az - bz)).uv(0, 1).color(r, g, b, al).endVertex();
					out.vertex(mat, (float) (px + ax - bx), (float) (py + ay - by), (float) (pz + az - bz)).uv(1, 1).color(r, g, b, al).endVertex();
					out.vertex(mat, (float) (px + ax + bx), (float) (py + ay + by), (float) (pz + az + bz)).uv(1, 0).color(r, g, b, al).endVertex();
					out.vertex(mat, (float) (px - ax + bx), (float) (py - ay + by), (float) (pz - az + bz)).uv(0, 0).color(r, g, b, al).endVertex();
				}
			}
			MESH.drawIfBuilding();
		} finally {
			RenderSystem.setShaderTexture(0, oldTexture);
			RenderSystem.depthMask(true);
			RenderSystem.enableCull();
			RenderSystem.disableBlend();
			MESH.exit();
		}
	}
}
