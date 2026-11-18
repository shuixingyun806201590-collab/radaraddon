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
 * each a root plate hinged at the hub's rim and a tip plate bent in toward the axis. Closed, the tips meet ahead of the cell;
 * open, the blades spread {@link #OPEN_DEG}. Drawn by the limb's first part, as the hinges (LimbHingeRender). Top-level class.
 */
public final class LimbClawRender {
	/** Blade spread (degrees from the axis): closed, open. */
	public static final double CLOSED_DEG = 6.0, OPEN_DEG = 58.0;
	/** The tip plate bends in this much from its root plate (degrees). */
	public static final double TIP_BEND = 42.0;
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
		BlockPos cell = last == null ? null : clawIn(last);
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
			box(vc, pose, normal, m, blade, light, px + dx * ROOT_LEN / 2, py + dy * ROOT_LEN / 2, pz + dz * ROOT_LEN / 2, dx, dy, dz, ty, 0, tz,
					ROOT_LEN / 2, 0.10, 0.045);
			// tip plate: bent in toward the axis
			double ex = px + dx * ROOT_LEN, ey = py + dy * ROOT_LEN, ez = pz + dz * ROOT_LEN;
			double tx2 = Math.cos(b), ty2 = Math.sin(b) * ry, tz2 = Math.sin(b) * rz;
			box(vc, pose, normal, m, blade, light, ex + tx2 * TIP_LEN / 2, ey + ty2 * TIP_LEN / 2, ez + tz2 * TIP_LEN / 2, tx2, ty2, tz2, ty, 0, tz,
					TIP_LEN / 2, 0.08, 0.045);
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
