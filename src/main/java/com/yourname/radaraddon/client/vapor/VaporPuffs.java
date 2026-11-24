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
 * with a little induced flow and turbulence, grow and evaporate. Sheet puffs come from the aero model's condensation cells;
 * tip puffs are laid continuously along each tip's path between ticks and sized by the Lamb–Oseen core. A puff shows only
 * once the drawn (interpolated) aircraft has passed its birth time, so vapour never sits ahead of the wing.
 * Drawing: without a shader pack a textured soft quad per puff; under a pack (whose entity-solid program keeps vertex alpha but
 * not texture alpha) a small fan opaque in the middle and clear at the rim. Structure-of-arrays, no allocation per puff.
 * Render / client thread only.
 */
final class VaporPuffs {
	static final int CAP = 22000;
	static final int SHEET = 0, TIP = 1;
	private static final ResourceLocation PUFF = new ResourceLocation("radaraddon", "textures/misc/vapor_puff.png");
	private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("vaporPuffs", 262144);
	private static final double[] x = new double[CAP], y = new double[CAP], z = new double[CAP];
	private static final float[] vx = new float[CAP], vy = new float[CAP], vz = new float[CAP];
	private static final double[] birth = new double[CAP];
	private static final float[] life = new float[CAP], size0 = new float[CAP], size1 = new float[CAP], alpha = new float[CAP], light = new float[CAP];
	private static final byte[] kind = new byte[CAP];
	private static int count;
	private static final Random RNG = new Random(20261124);

	private VaporPuffs() {}

	static int count() { return count; }

	static void clear() { count = 0; }

	static Random rng() { return RNG; }

	/** Adds a puff; when full, overwrites a random older one (keeps the newest vapour). */
	static void add(double px, double py, double pz, float dvx, float dvy, float dvz, double birthTick, float lifeSeconds,
			float s0, float s1, float a, float lit, int k) {
		int i = count < CAP ? count++ : RNG.nextInt(CAP);
		x[i] = px; y[i] = py; z[i] = pz; vx[i] = dvx; vy[i] = dvy; vz[i] = dvz;
		birth[i] = birthTick; life[i] = lifeSeconds; size0[i] = s0; size1[i] = s1; alpha[i] = a; light[i] = lit; kind[i] = (byte) k;
	}

	/** Drops evaporated puffs (swap-remove). */
	static void prune(double tick) {
		for (int i = 0; i < count; i++) {
			if ((tick - birth[i]) / 20.0 < life[i]) continue;
			int last = --count;
			x[i] = x[last]; y[i] = y[last]; z[i] = z[last]; vx[i] = vx[last]; vy[i] = vy[last]; vz[i] = vz[last];
			birth[i] = birth[last]; life[i] = life[last]; size0[i] = size0[last]; size1[i] = size1[last];
			alpha[i] = alpha[last]; light[i] = light[last]; kind[i] = kind[last];
			i--;
		}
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
			for (int i = 0; i < count; i++) {
				double age = (shownTick - birth[i]) / 20.0;
				if (age < 0 || age >= life[i]) continue;
				double f = age / life[i];
				// fade in over the first 8 %, out with the rest (evaporation), grow from size0 to size1
				double a = alpha[i] * gain * Math.min(1, f / .08) * (1 - f) * (1 - f);
				if (a < .004) continue;
				double s = size0[i] + (size1[i] - size0[i]) * Math.sqrt(f);
				double px = x[i] + vx[i] * age - cam.x, py = y[i] + vy[i] * age - cam.y, pz = z[i] + vz[i] * age - cam.z;
				// older vapour a touch greyer: thinner, less light scattered back
				float l = light[i] * (float) (1 - .12 * f);
				int r = (int) (246 * l), g = (int) (249 * l), b = Math.min(255, (int) (255 * l));
				int al = (int) (255 * Math.min(1, a));
				// a small turn per puff so the texture does not line up
				double ang = (i * 2.399) % 6.283, c = Math.cos(ang) * s, sn = Math.sin(ang) * s;
				double ax = rx * c + ux * sn, ay = ry * c + uy * sn, az = rz * c + uz * sn;
				double bx = ux * c - rx * sn, by = uy * c - ry * sn, bz = uz * c - rz * sn;
				if (pack) {
					// fan: centre opaque, six rim points clear
					for (int k = 0; k < 6; k++) {
						double t0 = k * Math.PI / 3, t1 = (k + 1) * Math.PI / 3;
						double c0 = Math.cos(t0), s0 = Math.sin(t0), c1 = Math.cos(t1), s1 = Math.sin(t1);
						out.vertex(mat, (float) px, (float) py, (float) pz).color(r, g, b, al).endVertex();
						out.vertex(mat, (float) (px + ax * c0 + bx * s0), (float) (py + ay * c0 + by * s0), (float) (pz + az * c0 + bz * s0)).color(r, g, b, 0).endVertex();
						out.vertex(mat, (float) (px + ax * c1 + bx * s1), (float) (py + ay * c1 + by * s1), (float) (pz + az * c1 + bz * s1)).color(r, g, b, 0).endVertex();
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
