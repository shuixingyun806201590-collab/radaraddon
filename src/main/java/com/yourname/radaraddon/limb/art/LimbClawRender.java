package com.yourname.radaraddon.limb.art;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.LimbClawBlock;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * LIMB-10 (client): a tentacle's claw drawn per how far it is open (LimbBaseBlockEntity#clawOpen, interpolated) - the claw
 * block itself draws nothing inside the limb ({@link LimbClawModel}). In the last part's frame at the claw's cell, pointing
 * along the limb (its base's facing): the hub at the back of the cell, four blades round the axis (up, right, down, left),
 * each a knife-like blade (diamond section: a thick spine, both sides edged) hinged at the hub's rim, its tip piece bent in
 * toward the axis and drawn to a point. Closed, the tips meet ahead of the cell;
 * open, the blades spread {@link #OPEN_DEG}. Drawn by the limb's first part, as the hinges (LimbHingeRender). Top-level class.
 */
public final class LimbClawRender {
	/** Blade spread (degrees from the axis): closed, open. */
	public static final double CLOSED_DEG = 6.0, OPEN_DEG = 58.0;
	/** The tip plate bends in this much from its root plate (degrees). */
	public static final double TIP_BEND = 42.0;
	/** A blade's diamond section (half width across, half thickness of the spine; blocks): at its root, where it bends. */
	public static final double ROOT_HALF_W = 0.15, ROOT_HALF_T = 0.07, TIP_HALF_W = 0.13, TIP_HALF_T = 0.06;
	/** Blade root: along the axis from the cell's centre, out from the axis (blocks); root / tip plate lengths. */
	public static final double ROOT_X = 0.05, ROOT_R = 0.2, ROOT_LEN = 0.46, TIP_LEN = 0.32;

	private LimbClawRender() {}

	/** From CranePartRenderer#render: the claw of the tentacle whose first part this is. */
	public static void render(CranePartEntity part, float pt, PoseStack ms, MultiBufferSource buffers, int light) {
		LimbBaseBlockEntity be = LimbHingeRender.base(part);
		if (be == null || !be.tentacle()) {
			return;
		}
		List<CranePartEntity> parts = be.boundParts();
		if (parts.isEmpty() || parts.get(0) != part) {
			return;
		}
		CranePartEntity last = parts.get(parts.size() - 1);
		BlockPos cell = last == null || !last.renderablePart() ? null : clawIn(last);
		if (cell == null) {
			return;
		}
		Vec3 origin = new Vec3(Mth.lerp(pt, part.xo, part.getX()), Mth.lerp(pt, part.yo, part.getY()), Mth.lerp(pt, part.zo, part.getZ()));
		double[] g = LimbHingeRender.partFrame(last, pt, origin, new Vec3(cell.getX() + 0.5, cell.getY() + 0.5, cell.getZ() + 0.5));
		Direction f = be.facing();
		double fx = f.getStepX(), fz = f.getStepZ();
		// claw frame → part frame: x forward (the limb's facing), y up, z right (forward × up)
		double[] frame = {fx, 0, fz, 0, 0, 1, 0, 0, -fz, 0, fx, 0, 0, 0, 0, 1};
		double[] m = LimbHingePose.mul(g, frame);
		TextureAtlas atlas = Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
		TextureAtlasSprite hub = atlas.getSprite(new ResourceLocation("radaraddon", "block/limb/plate"));
		TextureAtlasSprite blade = atlas.getSprite(new ResourceLocation("radaraddon", "block/limb/armor"));
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
		Matrix4f pose = ms.last().pose();
		Matrix3f normal = ms.last().normal();
		box(vc, pose, normal, m, hub, light, -0.30, 0, 0, 1, 0, 0, 0, 1, 0, 0.20, 0.32, 0.32);   // mount plate
		box(vc, pose, normal, m, hub, light, -0.03, 0, 0, 1, 0, 0, 0, 1, 0, 0.08, 0.21, 0.21);   // collar
		double a = Math.toRadians(CLOSED_DEG + (OPEN_DEG - CLOSED_DEG) * be.clawOpen(pt));
		double b = a - Math.toRadians(TIP_BEND);
		for (int i = 0; i < 4; i++) {
			double phi = i * Math.PI / 2.0;
			double ry = Math.cos(phi), rz = Math.sin(phi);   // out from the axis
			double ty = -rz, tz = ry;                        // across the blade
			// root plate: from the hub's rim, spread a from the axis
			double dx = Math.cos(a), dy = Math.sin(a) * ry, dz = Math.sin(a) * rz;
			double px = ROOT_X, py = ROOT_R * ry, pz = ROOT_R * rz;
			// user 11-18 「爪刃可以做成刀刃或者更粗一点」: a blade of diamond section (thick spine, both sides edged), thicker
			edge(vc, pose, normal, m, blade, light, px, py, pz, dx, dy, dz, ty, 0, tz, ROOT_LEN, ROOT_HALF_W, ROOT_HALF_T, TIP_HALF_W, TIP_HALF_T);
			// tip plate: bent in toward the axis
			double ex = px + dx * ROOT_LEN, ey = py + dy * ROOT_LEN, ez = pz + dz * ROOT_LEN;
			double tx2 = Math.cos(b), ty2 = Math.sin(b) * ry, tz2 = Math.sin(b) * rz;
			edge(vc, pose, normal, m, blade, light, ex, ey, ez, tx2, ty2, tz2, ty, 0, tz, TIP_LEN, TIP_HALF_W, TIP_HALF_T, 0.012, 0.01);   // to a point
		}
	}

	/**
	 * A blade piece in the claw frame: from {@code (x0, y0, z0)} along unit {@code (ax, ay, az)} for {@code len}; its section
	 * a diamond - across ({@code (bx, by, bz)}, half width w) the two cutting edges, through it (their cross, half t) the
	 * spine - going from (w0, t0) at the start to (w1, t1) at the end (to a point: small w1, t1).
	 */
	static void edge(VertexConsumer vc, Matrix4f pose, Matrix3f normal, double[] m, TextureAtlasSprite sp, int light, double x0, double y0, double z0,
			double ax, double ay, double az, double bx, double by, double bz, double len, double w0, double t0, double w1, double t1) {
		double cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
		double[][] near = new double[4][], far = new double[4][];
		double[][] sec = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};   // edge, spine, edge, spine
		for (int k = 0; k < 4; k++) {
			double u0 = sec[k][0] * w0, v0 = sec[k][1] * t0, u1 = sec[k][0] * w1, v1 = sec[k][1] * t1;
			near[k] = LimbHingePose.apply(m, x0 + bx * u0 + cx * v0, y0 + by * u0 + cy * v0, z0 + bz * u0 + cz * v0);
			far[k] = LimbHingePose.apply(m, x0 + ax * len + bx * u1 + cx * v1, y0 + ay * len + by * u1 + cy * v1, z0 + az * len + bz * u1 + cz * v1);
		}
		float[][] uv = {{sp.getU0(), sp.getV0()}, {sp.getU1(), sp.getV0()}, {sp.getU1(), sp.getV1()}, {sp.getU0(), sp.getV1()}};
		for (int k = 0; k < 4; k++) {
			int k2 = (k + 1) % 4;
			quad(vc, pose, normal, uv, light, near[k], near[k2], far[k2], far[k]);
		}
		quad(vc, pose, normal, uv, light, near[3], near[2], near[1], near[0]);
		quad(vc, pose, normal, uv, light, far[0], far[1], far[2], far[3]);
	}

	/** One quad (no culling: entityCutoutNoCull), its normal from its corners. */
	private static void quad(VertexConsumer vc, Matrix4f pose, Matrix3f normal, float[][] uv, int light, double[] a, double[] b, double[] c, double[] d) {
		double ux = c[0] - a[0], uy = c[1] - a[1], uz = c[2] - a[2], vx = d[0] - b[0], vy = d[1] - b[1], vz = d[2] - b[2];
		double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx, l = Math.sqrt(nx * nx + ny * ny + nz * nz);
		float fx = (float) (l > 1e-12 ? nx / l : 0), fy = (float) (l > 1e-12 ? ny / l : 1), fz = (float) (l > 1e-12 ? nz / l : 0);
		double[][] v = {a, b, c, d};
		for (int k = 0; k < 4; k++) {
			vc.vertex(pose, (float) v[k][0], (float) v[k][1], (float) v[k][2]).color(255, 255, 255, 255).uv(uv[k][0], uv[k][1])
					.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normal, fx, fy, fz).endVertex();
		}
	}

	/** The claw's cell in part {@code p} (contraption-local), or null. */
	static BlockPos clawIn(CranePartEntity p) {
		if (p.getContraption() == null) {
			return null;
		}
		for (Map.Entry<BlockPos, StructureTemplate.StructureBlockInfo> e : p.getContraption().getBlocks().entrySet()) {
			if (LimbClawBlock.is(e.getValue().state())) {
				return e.getKey();
			}
		}
		return null;
	}

	/**
	 * A box in the claw frame: centre (cx, cy, cz), long axis (ax, ay, az) and across axis (bx, by, bz) (units, at right
	 * angles; the third is their cross), half sizes hu, hv, hw along them; through {@code m} (claw frame → render space).
	 */
	static void box(VertexConsumer vc, Matrix4f pose, Matrix3f normal, double[] m, TextureAtlasSprite sp, int light, double cx, double cy, double cz,
			double ax, double ay, double az, double bx, double by, double bz, double hu, double hv, double hw) {
		double wx = ay * bz - az * by, wy = az * bx - ax * bz, wz = ax * by - ay * bx;
		double[][] c = new double[8][];
		for (int k = 0; k < 8; k++) {
			double su = (k & 1) == 0 ? -hu : hu, sv = (k & 2) == 0 ? -hv : hv, sw = (k & 4) == 0 ? -hw : hw;
			c[k] = LimbHingePose.apply(m, cx + ax * su + bx * sv + wx * sw, cy + ay * su + by * sv + wy * sw, cz + az * su + bz * sv + wz * sw);
		}
		// faces as corner indices (counter-clockwise seen from outside) and their outward axis
		int[][] faces = {{0, 2, 6, 4}, {1, 5, 7, 3}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 1, 3, 2}, {4, 6, 7, 5}};
		double[][] out = {{-ax, -ay, -az}, {ax, ay, az}, {-bx, -by, -bz}, {bx, by, bz}, {-wx, -wy, -wz}, {wx, wy, wz}};
		float[][] uv = {{sp.getU0(), sp.getV0()}, {sp.getU1(), sp.getV0()}, {sp.getU1(), sp.getV1()}, {sp.getU0(), sp.getV1()}};
		for (int f = 0; f < 6; f++) {
			double[] n = LimbHingePose.applyDir(m, out[f][0], out[f][1], out[f][2]);
			double len = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
			float nx = (float) (len > 1e-9 ? n[0] / len : 0), ny = (float) (len > 1e-9 ? n[1] / len : 1), nz = (float) (len > 1e-9 ? n[2] / len : 0);
			for (int k = 0; k < 4; k++) {
				double[] v = c[faces[f][k]];
				vc.vertex(pose, (float) v[0], (float) v[1], (float) v[2]).color(255, 255, 255, 255).uv(uv[k][0], uv[k][1])
						.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normal, nx, ny, nz).endVertex();
			}
		}
	}
}
