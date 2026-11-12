package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.parachute.RetroCanopyEntity;
import com.yourname.radaraddon.parachute.RetroMath;
import com.yourname.radaraddon.parachute.RoundShape;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * PC-4: a tank's canopies, drawn on this client's render of its ship (VsPhysics render transform), not at the entity's
 * own interpolated box - so they never trail the tank: the cluster of three (RoundCanopyDraw.drawCluster) at
 * RetroCanopyEntity.SCALE, the slings from the confluence to the tank's four top corners, the rocket pack hanging under
 * the confluence (its nozzles burning while it fires), and the two ground probes hanging under the hull. Cut, the
 * canopies come down round the tank and the probes are gone. Top-level class.
 */
public final class RetroCanopyRenderer extends EntityRenderer<RetroCanopyEntity> {

	/** The probes' length: the rockets light as they touch, for a design load at its steady sink. */
	static final double PROBE_LEN = RetroMath.DESIGN_SINK * RetroMath.DESIGN_SINK / (2.0 * RetroMath.A_FIRE) + RetroMath.FIRE_MARGIN;
	static final int PACK_RGB = 0x50573F, METAL_RGB = 0x3B3E42, NOZZLE_RGB = 0x24262A, BAND_RGB = 0xD8A72A, PROBE_RGB = 0x6B6E70;
	static final int[] FLAME_RGB = {0xFFF4C0, 0xFFC04A, 0xFF7A20};
	/** How far in along the diagonal a sling looks for a corner block (columns). */
	static final int LIFT_INSET = 2;

	public RetroCanopyRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		shadowRadius = 0.0F;
	}

	@Override
	public ResourceLocation getTextureLocation(RetroCanopyEntity e) {
		return RoundCanopyDraw.TEX;
	}

	@Override
	public void render(RetroCanopyEntity e, float entityYaw, float pt, PoseStack ms, MultiBufferSource buffers, int light) {
		Object ship = VsPhysics.isLiveLevel(e.level()) ? VsPhysics.shipAt(e.level(), e.attach()) : null;
		if (ship != null && VsPhysics.shipId(ship) != e.shipId()) {
			ship = null;
		}
		Vec3 base = new Vec3(Mth.lerp(pt, e.xo, e.getX()), Mth.lerp(pt, e.yo, e.getY()), Mth.lerp(pt, e.zo, e.getZ()));
		Vec3 at = ship == null ? null : RetroCanopyEntity.attachWorld(ship, e.attach(), true);
		if (at == null) {
			at = base;
		}
		boolean cut = e.state() == RetroCanopyEntity.CUT;
		double deploy = e.deployTicks(pt), time = e.deployTicks(pt), collapse = e.collapse(pt);
		double k = RetroCanopyEntity.SCALE;
		ms.pushPose();
		ms.translate(at.x - base.x, at.y - base.y, at.z - base.z);         // the pack's top, as this client draws the ship
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RoundCanopyDraw.TEX));
		AABB lb = ship == null ? null : VsPhysics.localBounds(ship);
		double[][] corners = tankCorners(e.level(), ship, lb, at, k);
		double ground = cut ? (e.groundY() - at.y) / k + 0.03 : Double.NEGATIVE_INFINITY;
		double[] sw = RoundShape.swing(time, deploy);
		double calm = 0.3 * (1.0 - collapse);                               // tens of tonnes swing little
		double pitch = sw[0] * calm, bank = sw[1] * calm;
		int canopyLight = ParachuteRenderer.brighter(light, LevelRenderer.getLightColor(e.level(), BlockPos.containing(at.add(0.0, 12.0, 0.0))));
		double drape = cut ? RoundShape.drape(collapse) : 0.0;
		// the cluster, its slings and the confluence, a size up
		ms.pushPose();
		ms.scale((float) k, (float) k, (float) k);
		RoundCanopyDraw.drawCluster(vc, ms.last().pose(), ms.last().normal(), deploy, time, pitch, bank, collapse, drape, ground, e.color(),
				canopyLight, light, corners);
		ms.popPose();
		Matrix4f m = ms.last().pose();
		Matrix3f nm = ms.last().normal();
		double[] conf = ParachuteRenderer.scale(RoundCanopyDraw.confluence(pitch, bank, collapse, ground), k);
		rocketPack(vc, m, nm, conf, e.state() == RetroCanopyEntity.FIRING, e.tickCount + pt, light);
		if (!cut && ship != null && lb != null) {
			probes(vc, m, nm, ship, lb, at, light);
		}
		ms.popPose();
		super.render(e, entityYaw, pt, ms, buffers, light);
	}

	/**
	 * The slings' ends (render transform), in the cluster's frame (from the pack's top, a size down): at each of the hull's
	 * four corners, the top of the highest block in the corner column (or, the corner cut away, a column or two in along
	 * the diagonal) - the hull's lifting points, not the bounding box's empty corners.
	 */
	static double[][] tankCorners(Level level, Object ship, AABB lb, Vec3 at, double k) {
		double[][] out = new double[4][];
		for (int i = 0; i < 4; i++) {
			int sx = (i & 2) == 0 ? 1 : -1, sz = (i & 1) == 0 ? 1 : -1;      // inward
			Vec3 local = lb == null ? null : liftPoint(level, lb, sx, sz);
			Vec3 w = local == null ? null : VsPhysics.pointToWorld(ship, local, true);
			out[i] = w == null ? new double[] {-sx * 0.45 / k, 0.0, -sz * 0.45 / k} : new double[] {(w.x - at.x) / k, (w.y - at.y) / k, (w.z - at.z) / k};
		}
		return out;
	}

	/** Shipyard: the top outer corner of the highest block near one corner of the hull's box ({@code sx, sz}: inward). */
	static Vec3 liftPoint(Level level, AABB lb, int sx, int sz) {
		int x0 = sx > 0 ? Mth.floor(lb.minX) : Mth.floor(lb.maxX) - 1, z0 = sz > 0 ? Mth.floor(lb.minZ) : Mth.floor(lb.maxZ) - 1;
		int top = Mth.floor(lb.maxY) - 1, bottom = Mth.floor(lb.minY);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int in = 0; in <= LIFT_INSET; in++) {
			int x = x0 + sx * in, z = z0 + sz * in;
			for (int y = top; y >= bottom; y--) {
				if (!level.getBlockState(p.set(x, y, z)).isAir()) {
					return new Vec3(x + 0.5 - sx * 0.4, y + 1.0, z + 0.5 - sz * 0.4);
				}
			}
		}
		return new Vec3(sx > 0 ? lb.minX : lb.maxX, lb.maxY, sz > 0 ? lb.minZ : lb.maxZ);
	}

	/**
	 * The rocket pack under the confluence: an olive drum with a warning band, four nozzles under it; firing, a flame out
	 * of each (full bright, flickering).
	 */
	static void rocketPack(VertexConsumer vc, Matrix4f m, Matrix3f nm, double[] conf, boolean firing, double t, int light) {
		double x = conf[0], y = conf[1], z = conf[2];
		cuboid(vc, m, nm, x - 0.36, y - 0.85, z - 0.36, x + 0.36, y - 0.15, z + 0.36, PACK_RGB, light);
		cuboid(vc, m, nm, x - 0.38, y - 0.62, z - 0.38, x + 0.38, y - 0.52, z + 0.38, BAND_RGB, light);
		cuboid(vc, m, nm, x - 0.12, y - 0.15, z - 0.12, x + 0.12, y, z + 0.12, METAL_RGB, light);    // the riser shackle
		for (int n = 0; n < 4; n++) {
			double nx = x + (n % 2 == 0 ? -0.2 : 0.2), nz = z + (n < 2 ? -0.2 : 0.2);
			cuboid(vc, m, nm, nx - 0.09, y - 1.0, nz - 0.09, nx + 0.09, y - 0.85, nz + 0.09, NOZZLE_RGB, light);
			if (firing) {
				double flick = 0.75 + 0.25 * Math.sin(t * 2.7 + n * 1.9) * Math.sin(t * 4.1 + n);
				double len = 0.7 * flick, w = 0.08;
				for (int s = 0; s < 3; s++) {
					double y0 = y - 1.0 - len * s, y1 = y - 1.0 - len * (s + 1);
					cuboid(vc, m, nm, nx - w, y1, nz - w, nx + w, y0, nz + w, FLAME_RGB[s], LightTexture.FULL_BRIGHT);
					w *= 0.72;
				}
			}
		}
	}

	/** The two ground probes: rods hanging straight down under the hull's ends (along its long axis), a pad at each tip. */
	static void probes(VertexConsumer vc, Matrix4f m, Matrix3f nm, Object ship, AABB lb, Vec3 at, int light) {
		boolean alongX = lb.maxX - lb.minX > lb.maxZ - lb.minZ;
		double cx = (lb.minX + lb.maxX) * 0.5, cz = (lb.minZ + lb.maxZ) * 0.5;
		for (int s = -1; s <= 1; s += 2) {
			Vec3 local = alongX ? new Vec3(s < 0 ? lb.minX + 0.6 : lb.maxX - 0.6, lb.minY, cz) : new Vec3(cx, lb.minY, s < 0 ? lb.minZ + 0.6 : lb.maxZ - 0.6);
			Vec3 w = VsPhysics.pointToWorld(ship, local, true);
			if (w == null) {
				continue;
			}
			double[] top = {w.x - at.x, w.y - at.y, w.z - at.z};
			double[] tip = {top[0], top[1] - PROBE_LEN, top[2]};
			cuboid(vc, m, nm, top[0] - 0.035, tip[1], top[2] - 0.035, top[0] + 0.035, top[1], top[2] + 0.035, PROBE_RGB, light);
			cuboid(vc, m, nm, tip[0] - 0.12, tip[1] - 0.05, tip[2] - 0.12, tip[0] + 0.12, tip[1] + 0.03, tip[2] + 0.12, METAL_RGB, light);
		}
	}

	/** A plain box (the fabric's plain corner), lit by face like a block. */
	static void cuboid(VertexConsumer vc, Matrix4f m, Matrix3f nm, double x0, double y0, double z0, double x1, double y1, double z1, int rgb, int light) {
		double[][] c = {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
		int[][] faces = {{3, 2, 6, 7}, {4, 5, 1, 0}, {1, 5, 6, 2}, {4, 0, 3, 7}, {5, 4, 7, 6}, {0, 1, 2, 3}};
		float[][] normals = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
		double[] shade = {1.0, 0.55, 0.8, 0.8, 0.9, 0.9};
		for (int f = 0; f < 6; f++) {
			int col = ParachuteRenderer.shade(rgb, light == LightTexture.FULL_BRIGHT ? 1.0 : shade[f]);
			for (int v : faces[f]) {
				ParachuteRenderer.vertex(vc, m, nm, c[v], ParachuteRenderer.PLAIN_U, ParachuteRenderer.PLAIN_V, col, light, normals[f]);
			}
		}
	}
}
