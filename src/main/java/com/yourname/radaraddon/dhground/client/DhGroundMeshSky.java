package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/**
 * FAR-MESH (PL-025 §8 ⑨, Fable 11-23): the sky high up. Two thin domes about the camera drawn over the vanilla sky (which is
 * left as it is) right after it, blended, no depth: the zenith going darker blue the higher the camera (from 2000 over the
 * sea), and a pale blue band of air along the horizon (from 1000), the horizon as low as the made-up planet's curve puts it.
 * Vanilla's position-colour shader; the projection's far plane pushed out for the call and put back. Render thread.
 */
final class DhGroundMeshSky {
	private static final int AROUND = 48;
	// Render-thread storage for adjacent tint rings.
	private static final float[] TINT_LOWER = new float[4], TINT_UPPER = new float[4];
	private static final double[] AZ_COS=new double[AROUND+1], AZ_SIN=new double[AROUND+1];
	static {
		for(int i=0;i<=AROUND;i++) { double t=2*Math.PI*i/AROUND; AZ_COS[i]=Math.cos(t); AZ_SIN[i]=Math.sin(t); }
	}

	private DhGroundMeshSky() {
	}

	// Shared uniforms for the direct sky and opaque mesh terminal colour.
	// BSL owns its own clouds; the caller leaves reach zero in that path.
	static void outerClouds(net.minecraft.client.renderer.ShaderInstance sh, float x, float z, float above, float reach, net.minecraft.world.phys.Vec3 light) {
		sh.safeGetUniform("CloudMacroOffset").set(DhGroundMesh.CLOUD_MACRO_X,DhGroundMesh.CLOUD_MACRO_Z);
		sh.safeGetUniform("OuterCloud").set(x,z,above,reach);
		sh.safeGetUniform("OuterCloudLight").set((float)light.x,(float)light.y,(float)light.z);
	}

	static boolean validProjection(Matrix4f pose, Matrix4f projection) {
		float det = new Matrix4f(projection).mul(pose).determinant();
		return Float.isFinite(det) && Math.abs(det) >= 1e-12f;
	}

	/** `height` over the sea; `dip` how far the horizon lies under level (radians; the curve's). */
	static void draw(Matrix4f pose, Matrix4f projection, double height, double dip, float[] bandColour, float[] fog, float highSky, double sunAngle, float dry, double curve, double curveFrom) {
		float br = bandColour == null ? 0.66f : bandColour[0], bg = bandColour == null ? 0.79f : bandColour[1], bb2 = bandColour == null ? 0.96f : bandColour[2];
		float zenith = (float) smooth(2000, 20000, height), band = (float) smooth(1000, 8000, height);
		if (zenith <= 0 && band <= 0 && dip <= 0) return;
		if (highSky >= 1f && drawAnalytic(pose, projection, height, dip, fog, highSky, sunAngle, dry, curve, curveFrom)) return;
		boolean analytic = highSky > 0f && DhGroundMeshShader.highSky() != null && Double.isFinite(dip)
			&& Double.isFinite(height) && validProjection(pose, projection);
		// On shader failure use the legacy sky rather than punch a solar hole
		// through a low-resolution CPU dome. No replacement solar sprite then.
		if (!analytic) highSky = 0f;
		float far = 4_000_000f, near = 1f;
		Matrix4f proj = new Matrix4f(projection);
		proj.m22((far + near) / (near - far));
		proj.m32(2 * far * near / (near - far));
		RenderSystem.backupProjectionMatrix();
		RenderSystem.setProjectionMatrix(proj, VertexSorting.DISTANCE_TO_ORIGIN);
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BufferBuilder bb = Tesselator.getInstance().getBuilder();
		bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
		float r = 1000f;
		// the zenith: 10 degrees up to straight up, darker toward the top
		if (zenith > 0 && highSky < 1f) ring(bb, pose, r, 10, 90, 9, 0.10f, 0.17f, 0.40f, 0f, 0.8f * zenith * (1f - highSky));
		// the band: from a little under the horizon to 8 degrees over it, palest at it. With the curve, the horizon lies under
		// level and between it and level the vanilla sky's dark lower half showed through the half-clear band (bench 11-24, ⑨:
		// a wide black band over the curved horizon high up): there it is the band's colour, all of it
		if ((band > 0 || dip > 0) && highSky < 1f) {
			double h = -Math.toDegrees(dip);
			float at = (dip > 0 ? 1f : 0.55f * band) * (1f - highSky);
			ring(bb, pose, r, h - 2, h, 1, br, bg, bb2, 0.0f, at);
			if (h < 0) ring(bb, pose, r, h, 0, Math.max(1, (int) Math.ceil(-h)), br, bg, bb2, at, at);
			ring(bb, pose, r, Math.max(h, 0), Math.max(h, 0) + 8, 4, br, bg, bb2, at, 0f);
		}
		BufferUploader.drawWithShader(bb.end());
		RenderSystem.disableBlend();
		RenderSystem.restoreProjectionMatrix();
		if (analytic) drawAnalytic(pose, projection, height, dip, fog, highSky, sunAngle, dry, curve, curveFrom);
	}

	private static boolean drawAnalytic(Matrix4f pose, Matrix4f projection, double height, double dip, float[] fog, float weight, double sun, float dry, double curve, double curveFrom) {
		var shader = DhGroundMeshShader.highSky();
		if (shader == null || !Double.isFinite(dip) || !Double.isFinite(height)) return false;
		Matrix4f inv = new Matrix4f(projection).mul(pose);
		float determinant = inv.determinant();
		if (!Float.isFinite(determinant) || Math.abs(determinant)<1e-12f) return false;
		inv.invert();
		shader.safeGetUniform("InvAir").set(inv);
		shader.safeGetUniform("AirParams").set((float)Math.min(height, 1000000), (float)dip, weight, Math.max(0f,Math.min(1f,dry)));
		shader.safeGetUniform("AirPlanet").set((float)curve,(float)curveFrom);
		shader.safeGetUniform("AirFog").set(fog[0],fog[1],fog[2]);
		shader.safeGetUniform("AirSun").set((float)-Math.sin(sun),(float)Math.cos(sun),0f);
		RenderSystem.setShader(() -> shader);
		RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
		try {
			BufferBuilder b = Tesselator.getInstance().getBuilder();
			b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
			b.vertex(-1,-1,0).color(255,255,255,255).endVertex();
			b.vertex(1,-1,0).color(255,255,255,255).endVertex();
			b.vertex(1,1,0).color(255,255,255,255).endVertex();
			b.vertex(-1,1,0).color(255,255,255,255).endVertex();
			BufferUploader.drawWithShader(b.end());
		} finally { RenderSystem.disableBlend(); }
		return true;
	}

	/**
	 * meshArt (Fable 11-24 b): after the mesh, a band from 3 degrees under the horizon (`dip` under level) to 9 over it (round 3 / 6: brighter than the sky, Fable), the
	 * haze colour at its foot going clear at its top: no hard line between the ground's end and the sky. Blended, no depth.
	 */
	static void hazeBand(Matrix4f pose, Matrix4f projection, double dip, float[] haze, float[] away, float sunX, double radius, float strength) {
		if (strength <= 0f) return;
		if(DhGroundSkyGpu.haze(pose,projection,dip,haze,away,sunX,radius,strength)) return;
		// (r14t, bench: drawn without depth it lay over a near hill taller than the camera, a white stripe across it; now at
		// `radius` (half the reach: nearer ground in front of it, the far ground about the horizon behind it) with the mesh's own projection, tested against its depth: what of ours is nearer
		// stays in front. Not written to depth)
		boolean depth = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.backupProjectionMatrix();
		RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BufferBuilder bb = Tesselator.getInstance().getBuilder();
		bb.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
		double h = -Math.toDegrees(dip);
		float r = (float) radius;
		// (sky5r 11-24, AIRC: the sunset's restore (V8) on the sun's side only, as vanilla's glow; away from it the band as it is
		// without (`away`): 2.5 times vanilla's fog facing east at dusk otherwise)
		for (int az = 0; az <= AROUND; az++) {
			float weight = (float) smooth(-0.5, 0.35, AZ_COS[az] * Math.signum(sunX));
			for (int channel = 0; channel < 3; channel++) {
				HAZE_RGB[az * 3 + channel] = away[channel] + (haze[channel] - away[channel]) * weight;
			}
		}
		hazeRing(bb, pose, r, h - 3, h, 4, 0.0f, strength);
		// (round 6, Fable B: up to 9 degrees, fading on a smooth curve)
		for (int s = 0; s < 12; s++) {
			double e0 = h + 9.0 * s / 12, e1 = h + 9.0 * (s + 1) / 12;
			hazeRing(bb, pose, r, e0, e1, 1, strength * (1f - (float) smooth(0, 1, s / 12.0)), strength * (1f - (float) smooth(0, 1, (s + 1) / 12.0)));
		}
		BufferUploader.drawWithShader(bb.end());
		RenderSystem.disableBlend();
		RenderSystem.depthMask(true);
		RenderSystem.restoreProjectionMatrix();
		if (!depth) RenderSystem.disableDepthTest();
	}

	/**
	 * meshArt sky (Fable 11-24 r6 C): right after the vanilla sky, a light grade over all of it toward a natural, greener sky blue,
	 * paler low down, a little deeper overhead; `fog` the sky's colour at the horizon (vanilla's fog): weaker the darker the
	 * sky (night) and the redder (sunrise / sunset: the glow kept). Blended, no depth, the vanilla sky untouched under it.
	 */
	static void tint(Matrix4f pose, Matrix4f projection, double dip, float[] fog, float dry) {
		float lum = 0.2126f * fog[0] + 0.7152f * fog[1] + 0.0722f * fog[2];
		// (user 11-24: none in rain or thunder, the sky the vanilla one)
		float s = (float) (smooth(0.25, 0.6, lum) * (1 - smooth(-0.15, 0.05, fog[0] - fog[2]))) * dry;
		if (s <= 0.01f) return;
		if(DhGroundSkyGpu.tint(pose,projection,dip,lum,s,DhGroundMesh.SUNSET_GLOW)) return;
		float far = 4_000_000f, near = 1f;
		Matrix4f proj = new Matrix4f(projection);
		proj.m22((far + near) / (near - far));
		proj.m32(2 * far * near / (near - far));
		RenderSystem.backupProjectionMatrix();
		RenderSystem.setProjectionMatrix(proj, VertexSorting.DISTANCE_TO_ORIGIN);
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BufferBuilder bb = Tesselator.getInstance().getBuilder();
		bb.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
		double h = -Math.toDegrees(dip) - 3;
		int steps = 24;
		float[] lower = TINT_LOWER, upper = TINT_UPPER;
		double angle = Math.toRadians(h);
		float cosLower = (float) Math.cos(angle);
		double sinLower = Math.sin(angle);
		float glow = DhGroundMesh.SUNSET_GLOW;
		tintColour(h, lum, glow, s, lower);
		for (int k = 0; k < steps; k++) {
			double elevation = h + (90 - h) * (k + 1) / steps;
			angle = Math.toRadians(elevation);
			float cosUpper = (float) Math.cos(angle);
			double sinUpper = Math.sin(angle);
			tintColour(elevation, lum, glow, s, upper);
			// The duplicate first vertex sets strip parity. At each ring boundary two
			// duplicates join the strips without changing the quad diagonal or winding.
			tintVertex(bb, pose, cosUpper, sinUpper, 0, upper);
			for (int a = 0; a <= AROUND; a++) {
				tintVertex(bb, pose, cosUpper, sinUpper, a, upper);
				tintVertex(bb, pose, cosLower, sinLower, a, lower);
			}
			if (k + 1 < steps) tintVertex(bb, pose, cosLower, sinLower, AROUND, lower);
			float[] previous = lower;
			lower = upper;
			upper = previous;
			cosLower = cosUpper;
			sinLower = sinUpper;
		}
		BufferUploader.drawWithShader(bb.end());
		RenderSystem.disableBlend();
		RenderSystem.restoreProjectionMatrix();
	}

	private static void tintVertex(BufferBuilder bb, Matrix4f pose, float cosine, double sine, int az, float[] colour) {
		vertex(bb, pose, 1000f, cosine, sine, az, colour[0], colour[1], colour[2], colour[3]);
	}

	private static void tintColour(double elevation, float lum, float glow, float strength, float[] out) {
		skyGrade(elevation, out);
		float scale = capScale(out, lum);
		for (int i = 0; i < 3; i++) {
			float grade = out[i];
			float capped = grade * scale;
			out[i] = capped + (grade - capped) * glow;
		}
		out[3] *= strength;
	}

	static float[] mixed(float[] a, float[] b, float t) {
		return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t, a[3] + (b[3] - a[3]) * t};
	}

	/** The most a colour of ours over the sky may be, against the vanilla horizon's (fog's) luminance (user 11-24: white at night). */
	static final float CAP = 1.0f;

	/** Colour c (rgb, then strength) scaled down where its luminance is over CAP times `lum` (the vanilla horizon's). */
	static float[] capped(float[] c, float lum) {
		float k = capScale(c, lum);
		return new float[] {c[0] * k, c[1] * k, c[2] * k, c[3]};
	}

	private static float capScale(float[] c, float lum) {
		float l = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2];
		return l <= 0 ? 1 : Math.min(1, CAP * lum / l);
	}

	/** The grade's colour and strength at an elevation (degrees): near white low, natural sky blue, a deeper blue overhead. */
	static float[] skyGrade(double e) {
		float[] grade = new float[4];
		skyGrade(e, grade);
		return grade;
	}

	private static void skyGrade(double e, float[] out) {
		float low = (float) (1 - smooth(0, 25, e)), high = (float) smooth(40, 90, e);
		float r = 0.84f * low + 0.44f * (1 - low), g = 0.92f * low + 0.74f * (1 - low), b = 0.97f * low + 0.92f * (1 - low);
		r += (0.32f - r) * high;
		g += (0.58f - g) * high;
		b += (0.88f - b) * high;
		// (r9: r6's 0.30 moved the hue 3 degrees, Fable asked 8-10)
		out[0] = r; out[1] = g; out[2] = b; out[3] = 0.55f + 0.10f * low;
	}

	/** A ring of quads from elevation `lo` to `hi` (degrees) in `steps`, its alpha going from `aLo` to `aHi`. */
	private static void ring(BufferBuilder bb, Matrix4f pose, float r, double lo, double hi, int steps, float red, float green, float blue, float aLo, float aHi) {
		for (int s = 0; s < steps; s++) {
			double e0 = Math.toRadians(lo + (hi - lo) * s / steps), e1 = Math.toRadians(lo + (hi - lo) * (s + 1) / steps);
			float a0 = aLo + (aHi - aLo) * s / steps, a1 = aLo + (aHi - aLo) * (s + 1) / steps;
			float cos0=(float)Math.cos(e0),cos1=(float)Math.cos(e1);
			double sin0=Math.sin(e0),sin1=Math.sin(e1);
			for (int k = 0; k < AROUND; k++) {
				vertex(bb,pose,r,cos0,sin0,k,red,green,blue,a0);
				vertex(bb,pose,r,cos1,sin1,k,red,green,blue,a1);
				vertex(bb,pose,r,cos1,sin1,k+1,red,green,blue,a1);
				vertex(bb,pose,r,cos0,sin0,k+1,red,green,blue,a0);
			}
		}
	}

	private static final float[] HAZE_RGB = new float[(AROUND + 1) * 3];

	/** The sun's weight at azimuth t (world x = cos t): 1 within some 70° of the sun, 0 from 120° away on. */
	static float sunSide(double t, float sunX) {
		// (bench D 11-25, V8 pixdiff: smooth(-0.2, 0.8) left the frame's sides facing the sun (±51° at FOV 70, 16:9) at 0.92: the
		// band 5.7-8% of pixels over 2% darker than the freeze there. Full now from 70° either side of the sun, none from 120° on)
		return (float) smooth(-0.5, 0.35, Math.cos(t) * Math.signum(sunX));
	}

	/** Each row uses the same quad diagonal and winding. Duplicate endpoints join the strips. */
	private static void hazeRing(BufferBuilder bb, Matrix4f pose, float r, double lo, double hi, int steps, float aLo, float aHi) {
		for (int s = 0; s < steps; s++) {
			double e0 = Math.toRadians(lo + (hi - lo) * s / steps), e1 = Math.toRadians(lo + (hi - lo) * (s + 1) / steps);
			float a0 = aLo + (aHi - aLo) * s / steps, a1 = aLo + (aHi - aLo) * (s + 1) / steps;
			float cos0 = (float) Math.cos(e0), cos1 = (float) Math.cos(e1);
			double sin0 = Math.sin(e0), sin1 = Math.sin(e1);
			hazeVertex(bb, pose, r, cos1, sin1, 0, a1);
			for (int az = 0; az <= AROUND; az++) {
				hazeVertex(bb, pose, r, cos1, sin1, az, a1);
				hazeVertex(bb, pose, r, cos0, sin0, az, a0);
			}
			hazeVertex(bb, pose, r, cos0, sin0, AROUND, a0);
		}
	}

	private static void hazeVertex(BufferBuilder bb, Matrix4f pose, float r, float c, double s, int az, float alpha) {
		int offset = az * 3;
		vertex(bb, pose, r, c, s, az, HAZE_RGB[offset], HAZE_RGB[offset + 1], HAZE_RGB[offset + 2], alpha);
	}

	private static void vertex(BufferBuilder bb, Matrix4f pose, float r, float c, double s, int az, float red, float green, float blue, float alpha) {
		bb.vertex(pose,(float)(AZ_COS[az]*c*r),(float)(s*r),(float)(AZ_SIN[az]*c*r)).color(red,green,blue,Math.max(0,Math.min(1,alpha))).endVertex();
	}

	static double smooth(double a, double b, double x) {
		double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}
}
