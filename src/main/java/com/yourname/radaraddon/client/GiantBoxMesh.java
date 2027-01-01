package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashMap;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** Closed GT-1 boxes. One scratch set per cached part type, used only on the render thread. */
final class GiantBoxMesh {
	// art/track/giant.py CORNER_FACES. The first two sides contain all eight corners.
	private static final int[] CORNER = {0,4,6,2, 1,3,7,5, 0,1,5,4, 2,6,7,3, 0,2,3,1, 4,5,7,6};
	private static final int[] OFFSET = {0,12,9,15,3,21,6,18};
	private final GiantMesh mesh;
	private final Vector3f lo = new Vector3f(Float.POSITIVE_INFINITY), hi = new Vector3f(Float.NEGATIVE_INFINITY);
	private final Vector3f[] corners = new Vector3f[8];
	private final Matrix4f combined = new Matrix4f(), clip = new Matrix4f();
	private final Vector3f eye = new Vector3f(), normal = new Vector3f();
	private final int[] normalIndex;
	private final Vector3f[] directions, transformed;
	private float radius;

	static GiantBoxMesh of(GiantMesh mesh) {
		GiantBoxMesh boxes = new GiantBoxMesh(mesh);
		return boxes.closed() ? boxes : null;
	}

	private GiantBoxMesh(GiantMesh mesh) {
		this.mesh = mesh;
		for (int i = 0; i < corners.length; i++) corners[i] = new Vector3f();
		// Reuse exact baked directions, never a tolerance or packed normal. A stock road
		// wheel has only 26 distinct directions for its 840 quads, a pad has six.
		var unique = new LinkedHashMap<Vector3f, Integer>();
		normalIndex = new int[mesh.quads];
		for (int q = 0; q < mesh.quads; q++) {
			Vector3f n = new Vector3f(mesh.nrm[q*3], mesh.nrm[q*3+1], mesh.nrm[q*3+2]);
			normalIndex[q] = unique.computeIfAbsent(n, key -> unique.size());
		}
		directions = unique.keySet().toArray(Vector3f[]::new);
		transformed = new Vector3f[directions.length];
		for (int i = 0; i < transformed.length; i++) transformed[i] = new Vector3f();
	}

	// Never assume an external mesh has closed solids or outward normals. Both triangles
	// must agree with the baked normal to within the tolerance used by the eye test.
	private boolean closed() {
		if (mesh.quads == 0 || mesh.quads % 6 != 0) return false;
		float[] p = mesh.pos, n = mesh.nrm;
		Vector3f edge = new Vector3f(), face = new Vector3f(), center = new Vector3f();
		for (int base = 0; base < mesh.quads; base += 6) {
			center.zero();
			for (int i = 0; i < 8; i++) {
				int o = base * 12 + OFFSET[i];
				Vector3f c = corners[i].set(p[o], p[o+1], p[o+2]);
				lo.min(c);
				hi.max(c);
				center.add(c);
				radius = Math.max(radius, c.length());
			}
			center.mul(.125f);
			for (int i = 0; i < 24; i++) {
				int o = base * 12 + 3 * i;
				Vector3f c = corners[CORNER[i]];
				if (c.x != p[o] || c.y != p[o+1] || c.z != p[o+2]) return false;
			}
			for (int i = 0; i < 24; i += 4) {
				Vector3f a = corners[CORNER[i]];
				int t = (base + i/4) * 3;
				normal.set(n[t], n[t+1], n[t+2]);
				for (int j = 1; j <= 2; j++) {
					edge.set(corners[CORNER[i+j]]).sub(a);
					face.set(corners[CORNER[i+j+1]]).sub(a);
					edge.cross(face).normalize();
					if (!(edge.distanceSquared(normal) < 1e-8f && edge.dot(face.set(a).sub(center)) > 0)) return false;
				}
			}
		}
		return true;
	}

	static boolean perspective(Matrix4f proj) {
		return proj.m23() == -1 && proj.m33() == 0 && proj.m03() == 0 && proj.m13() == 0
				&& proj.m02() == 0 && proj.m12() == 0 && proj.m30() == 0 && proj.m31() == 0
				&& proj.m00() > 0 && proj.m11() > 0;
	}

	private boolean outside(Matrix4f view, Matrix4f proj) {
		float near = proj.m32() / (proj.m22() - 1);
		float closest = view.m32() + view.m02() * (view.m02() > 0 ? hi.x : lo.x)
				+ view.m12() * (view.m12() > 0 ? hi.y : lo.y) + view.m22() * (view.m22() > 0 ? hi.z : lo.z);
		// A cut through the solid exposes its back faces. Mirrored or degenerate
		// transforms, cameras inside the part and off-axis clipping use the original draw.
		return near > 0 && closest < -near - .02f;
	}

	// Only the last column of JOML 1.10.5 invertAffine is needed. Reuse the determinant
	// from the mirror test. Keep its term order even for the last row, since a differently
	// rounded eye can flip a face on the culling margin.
	static void localEye(Matrix4f m, float determinant, Vector3f out) {
		float a=m.m00(), b=m.m01(), c=m.m02(), d=m.m10(), e=m.m11(), f=m.m12();
		float g=m.m20(), h=m.m21(), i=m.m22(), x=m.m30(), y=m.m31(), z=m.m32();
		float inv = 1f / determinant;
		out.set((d*i*y - d*h*z + e*g*z - e*i*x + f*h*x - f*g*y) * inv,
				(g*c*y - g*b*z + h*a*z - h*c*x + i*b*x - i*a*y) * inv,
				(c*e*x - b*f*x + a*f*y - c*d*y + b*d*z - a*e*z) * inv);
	}

	boolean draw(Matrix4f model, Matrix3f rotation, Matrix4f mv, Matrix4f proj,
			VertexConsumer vc, int light, int overlay, int shade) {
		return draw(model, rotation, mv, proj, vc, light, overlay, shade, false);
	}

	boolean draw(Matrix4f model, Matrix3f rotation, Matrix4f mv, Matrix4f proj,
			VertexConsumer vc, int light, int overlay, int shade, boolean inside) {
		if (!model.isAffine() || !mv.isAffine() || !perspective(proj)) return false;
		Matrix4f view = (mv.properties() & Matrix4fc.PROPERTY_IDENTITY) != 0 ? model : mv.mul(model, combined);
		if (!outside(view, proj)) return false;
		float determinant = view.determinant3x3();
		if (!(determinant > 1e-8f)) return false;
		// Reject a whole wheel or link before touching its corners. Keep a small margin for jitter.
		if (!inside && !proj.mul(view, clip).testAab(lo.x-1, lo.y-1, lo.z-1, hi.x+1, hi.y+1, hi.z+1)) return true;
		localEye(view, determinant, eye);
		if (!eye.isFinite()) return false;
		emit(model, rotation, vc, light, overlay, shade, true);
		return true;
	}

	// Shadows, clipping and transparent replacement textures need every face, but still
	// share eight positions per box and one transformed shading normal per quad.
	void emit(Matrix4f model, Matrix3f rotation, VertexConsumer vc, int light, int overlay, int shade, boolean cull) {
		float[] p = mesh.pos, n = mesh.nrm, uv = mesh.uv;
		float gray = Math.max(0, Math.min(255, shade)) / 255f;
		// Bound the dot product error from baking rounded corners and normals.
		float margin = cull ? .001f + .0002f * (eye.length() + radius) : 0;
		for (int i = 0; i < directions.length; i++) rotation.transform(directions[i], transformed[i]);
		for (int base = 0; base < mesh.quads; base += 6) {
			for (int i = 0; i < 8; i++) {
				int o = base * 12 + OFFSET[i];
				model.transformPosition(p[o], p[o+1], p[o+2], corners[i]);
			}
			for (int q = base; q < base + 6; q++) {
				int t = q * 3, o = q * 12;
				float nx = n[t], ny = n[t+1], nz = n[t+2];
				if (cull && nx * (eye.x - p[o]) + ny * (eye.y - p[o+1]) + nz * (eye.z - p[o+2]) < -margin) continue;
				Vector3f normal = transformed[normalIndex[q]];
				for (int k = 0; k < 4; k++) {
					Vector3f v = corners[CORNER[(q - base) * 4 + k]];
					int u = q * 8 + k * 2;
					vc.vertex(v.x, v.y, v.z, gray, gray, gray, 1, uv[u], uv[u+1], overlay, light,
							normal.x, normal.y, normal.z);
				}
			}
		}
	}
}
