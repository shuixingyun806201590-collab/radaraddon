package com.yourname.radaraddon.limb.art;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * LIMB-IK2 perf (user 11-23 「激活后渲染会掉帧」; container scene P, 4 tentacles x 22 joints: 64 -> 179 ms a frame once
 * assembled, 62% of the render thread in CranePartRenderer, 70% of that in LimbHingeRender#draw): a hinge body's quads
 * baked once per resource reload - corners, normals and the atlas UVs as flat float arrays (the per-quad
 * {@code new ResourceLocation} + atlas lookup and the per-vertex {@code double[]} gone) - and drawn with one composed
 * matrix per body through the single-call vertex (BufferBuilder's fast path for the entity format). The same vertices,
 * UVs, light and normals as the per-quad path it replaces (normals not normalised there either). Render thread only.
 * Top-level class.
 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = "radaraddon", value = net.minecraftforge.api.distmarker.Dist.CLIENT,
		bus = net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.MOD)
public final class LimbHingeBaked {
	/** Baked bodies by the art's own quad list (identity); dropped whole when the art or the atlas reloads. */
	private static final Map<List<LimbHingeQuad>, LimbHingeBaked> CACHE = new IdentityHashMap<>();
	private static int cacheGen = -1;

	/** x, y, z of every corner (4 a quad). */
	final float[] pos;
	/** u, v on the atlas of every corner. */
	final float[] uv;
	/** The face normal, once a quad. */
	final float[] nrm;
	final int quads;
	final LimbFaceRuns faces;

	private LimbHingeBaked(List<LimbHingeQuad> qs, TextureAtlas atlas) {
		quads = qs.size();
		faces = new LimbFaceRuns(qs);
		pos = new float[quads * 12];
		uv = new float[quads * 8];
		nrm = new float[quads * 3];
		Map<String, TextureAtlasSprite> sprites = new java.util.HashMap<>();
		for (int i = 0; i < quads; i++) {
			LimbHingeQuad q = qs.get(i);
			TextureAtlasSprite s = sprites.computeIfAbsent(q.tile, t -> atlas.getSprite(new ResourceLocation("radaraddon", "block/limb/" + t)));
			for (int k = 0; k < 12; k++) {
				pos[i * 12 + k] = (float) q.pos[k];
			}
			for (int k = 0; k < 4; k++) {
				uv[i * 8 + 2 * k] = s.getU(q.uv[2 * k]);
				uv[i * 8 + 2 * k + 1] = s.getV(q.uv[2 * k + 1]);
			}
			for (int k = 0; k < 3; k++) {
				nrm[i * 3 + k] = (float) q.normal[k];
			}
		}
	}

	/** The baked form of {@code quads} for the atlas as it is now (made on first use after a reload). */
	static LimbHingeBaked of(List<LimbHingeQuad> quads, TextureAtlas atlas) {
		int gen = LimbHingeArt.generation();
		if (gen != cacheGen) {
			CACHE.clear();
			cacheGen = gen;
		}
		LimbHingeBaked b = CACHE.get(quads);
		if (b == null) {
			b = new LimbHingeBaked(quads, atlas);
			CACHE.put(quads, b);
		}
		return b;
	}

	/** The block atlas re-stitched (resource reload; the art may have reloaded before it): bake again on next use. */
	@net.minecraftforge.eventbus.api.SubscribeEvent
	public static void onStitch(net.minecraftforge.client.event.TextureStitchEvent.Post e) {
		if (e.getAtlas().location().equals(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)) {
			cacheGen = -1;
			LimbHingeGpu.retire();
		}
	}

	/**
	 * Draws the body at {@code m} (body frame -> the pose stack's frame, column-major 4x4 as LimbHingePose) under
	 * {@code pose} / {@code normal}: position = pose * m * p, normal = normal * rot(m) * n (as VertexConsumer#vertex(Matrix4f)
	 * and #normal(Matrix3f) on the per-quad path), white, no overlay, {@code light}.
	 */
	void draw(VertexConsumer vc, Matrix4f pose, Matrix3f normal, double[] m, int light, boolean perspective) {
		// c = pose * m (double: the same precision as the per-quad path's double m before its float pose)
		double p00 = pose.m00(), p01 = pose.m01(), p02 = pose.m02(), p10 = pose.m10(), p11 = pose.m11(), p12 = pose.m12();
		double p20 = pose.m20(), p21 = pose.m21(), p22 = pose.m22(), p30 = pose.m30(), p31 = pose.m31(), p32 = pose.m32();
		// JOML mCR = column C, row R; m[c * 4 + r]
		double c0x = p00 * m[0] + p10 * m[1] + p20 * m[2], c0y = p01 * m[0] + p11 * m[1] + p21 * m[2], c0z = p02 * m[0] + p12 * m[1] + p22 * m[2];
		double c1x = p00 * m[4] + p10 * m[5] + p20 * m[6], c1y = p01 * m[4] + p11 * m[5] + p21 * m[6], c1z = p02 * m[4] + p12 * m[5] + p22 * m[6];
		double c2x = p00 * m[8] + p10 * m[9] + p20 * m[10], c2y = p01 * m[8] + p11 * m[9] + p21 * m[10], c2z = p02 * m[8] + p12 * m[9] + p22 * m[10];
		double c3x = p00 * m[12] + p10 * m[13] + p20 * m[14] + p30, c3y = p01 * m[12] + p11 * m[13] + p21 * m[14] + p31;
		double c3z = p02 * m[12] + p12 * m[13] + p22 * m[14] + p32;
		// n = normal * rot(m)
		double n00 = normal.m00(), n01 = normal.m01(), n02 = normal.m02(), n10 = normal.m10(), n11 = normal.m11(), n12 = normal.m12();
		double n20 = normal.m20(), n21 = normal.m21(), n22 = normal.m22();
		double a0x = n00 * m[0] + n10 * m[1] + n20 * m[2], a0y = n01 * m[0] + n11 * m[1] + n21 * m[2], a0z = n02 * m[0] + n12 * m[1] + n22 * m[2];
		double a1x = n00 * m[4] + n10 * m[5] + n20 * m[6], a1y = n01 * m[4] + n11 * m[5] + n21 * m[6], a1z = n02 * m[4] + n12 * m[5] + n22 * m[6];
		double a2x = n00 * m[8] + n10 * m[9] + n20 * m[10], a2y = n01 * m[8] + n11 * m[9] + n21 * m[10], a2z = n02 * m[8] + n12 * m[9] + n22 * m[10];
		int overlay = OverlayTexture.NO_OVERLAY;
		// Solve C * eye = -translation once in body space, including VS and joint scale.
		double ax=c1y*c2z-c1z*c2y, ay=c1z*c2x-c1x*c2z, az=c1x*c2y-c1y*c2x;
		double det=c0x*ax+c0y*ay+c0z*az;
		double ex=0, ey=0, ez=0;
		boolean cull=perspective && Math.abs(det)>1e-9;
		if (cull) {
			ex=-(c3x*ax+c3y*ay+c3z*az)/det;
			ey=-(c3x*(c2y*c0z-c2z*c0y)+c3y*(c2z*c0x-c2x*c0z)+c3z*(c2x*c0y-c2y*c0x))/det;
			ez=-(c3x*(c0y*c1z-c0z*c1y)+c3y*(c0z*c1x-c0x*c1z)+c3z*(c0x*c1y-c0y*c1x))/det;
			cull=faces.outside(ex,ey,ez);
		}
		for (int i = 0; i < quads;) {
			int end=faces.end[i];
			double nx = nrm[i * 3], ny = nrm[i * 3 + 1], nz = nrm[i * 3 + 2];
			if (cull && faces.behind(i,nx,ny,nz,ex,ey,ez)) {
				i=end;
				continue;
			}
			float fx = (float) (a0x * nx + a1x * ny + a2x * nz), fy = (float) (a0y * nx + a1y * ny + a2y * nz), fz = (float) (a0z * nx + a1z * ny + a2z * nz);
			for (; i<end; i++) {
				int o = i * 12, t = i * 8;
				for (int k = 0; k < 4; k++) {
					double x = pos[o + 3 * k], y = pos[o + 3 * k + 1], z = pos[o + 3 * k + 2];
					vc.vertex((float) (c0x * x + c1x * y + c2x * z + c3x), (float) (c0y * x + c1y * y + c2y * z + c3y), (float) (c0z * x + c1z * y + c2z * z + c3z),
							1.0F, 1.0F, 1.0F, 1.0F, uv[t + 2 * k], uv[t + 2 * k + 1], overlay, light, fx, fy, fz);
				}
			}
		}
	}
}
