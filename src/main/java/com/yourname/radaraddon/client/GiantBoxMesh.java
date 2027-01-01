package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Closed GT-1 boxes. One scratch set per cached part type, used only on the render thread. */
final class GiantBoxMesh {
	// art/track/giant.py CORNER_FACES. The first two sides contain all eight corners.
	private static final int[] CORNER = {0,4,6,2, 1,3,7,5, 0,1,5,4, 2,6,7,3, 0,2,3,1, 4,5,7,6};
	private static final int[] OFFSET = {0,12,9,15,3,21,6,18};
	private final GiantMesh mesh;
	private final Vector3f lo = new Vector3f(Float.POSITIVE_INFINITY), hi = new Vector3f(Float.NEGATIVE_INFINITY);
	private final Vector3f[] corners = new Vector3f[8];
	private final Matrix4f view = new Matrix4f(), clip = new Matrix4f();
	private final Vector3f eye = new Vector3f(), normal = new Vector3f();
	private float radius;

	static GiantBoxMesh of(GiantMesh mesh) {
		GiantBoxMesh boxes = new GiantBoxMesh(mesh);
		return boxes.closed() ? boxes : null;
	}

	private GiantBoxMesh(GiantMesh mesh) {
		this.mesh = mesh;
		for (int i = 0; i < corners.length; i++) corners[i] = new Vector3f();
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

	private boolean outside(Matrix4f proj) {
		float near = proj.m32() / (proj.m22() - 1);
		float closest = view.m32() + view.m02() * (view.m02() > 0 ? hi.x : lo.x)
				+ view.m12() * (view.m12() > 0 ? hi.y : lo.y) + view.m22() * (view.m22() > 0 ? hi.z : lo.z);
		// A cut through the solid exposes its back faces. Mirrored or degenerate
		// transforms, cameras inside the part and off-axis clipping use the original draw.
		return near > 0 && closest < -near - .02f && view.determinant3x3() > 1e-8f;
	}

	boolean draw(Matrix4f model, Matrix3f rotation, Matrix4f mv, Matrix4f proj,
			VertexConsumer vc, int light, int overlay, int shade) {
		if (!model.isAffine() || !mv.isAffine() || !perspective(proj)) return false;
		view.set(mv).mul(model);
		if (!outside(proj)) return false;
		// Reject a whole wheel or link before touching its corners. Keep a small margin for jitter.
		if (!clip.set(proj).mul(view).testAab(lo.x-1, lo.y-1, lo.z-1, hi.x+1, hi.y+1, hi.z+1)) return true;
		view.invertAffine().getTranslation(eye);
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
		for (int base = 0; base < mesh.quads; base += 6) {
			for (int i = 0; i < 8; i++) {
				int o = base * 12 + OFFSET[i];
				model.transformPosition(p[o], p[o+1], p[o+2], corners[i]);
			}
			for (int q = base; q < base + 6; q++) {
				int t = q * 3, o = q * 12;
				float nx = n[t], ny = n[t+1], nz = n[t+2];
				if (cull && nx * (eye.x - p[o]) + ny * (eye.y - p[o+1]) + nz * (eye.z - p[o+2]) < -margin) continue;
				rotation.transform(nx, ny, nz, normal);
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
