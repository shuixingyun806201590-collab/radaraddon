package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.parachute.RetroCanopyEntity;
import com.yourname.radaraddon.parachute.RoundShape;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * PC-4: a tank's canopies, drawn on this client's render of its ship (VsPhysics render transform), not at the entity's
 * own interpolated box - so they never trail the tank: the cluster of three (RoundCanopyDraw.drawCluster) at
 * RetroCanopyEntity.SCALE, the slings from the confluence to the tank's four top corners, the rocket pack hanging under
 * the confluence (its flame and smoke are the bread arsenal's particles, RetroExhaust), and the two ground probes
 * hanging under the hull. Cut, the
 * canopies come down round the tank and the probes are gone. Top-level class.
 */
public final class RetroCanopyRenderer extends EntityRenderer<RetroCanopyEntity> {

	/** The ground probes' length (m): the altimeter heads hanging under the hull (the firing height is worked out from the sink). */
	static final double PROBE_LEN = 1.5;
	static final int PACK_RGB = 0x50573F, METAL_RGB = 0x3B3E42, NOZZLE_RGB = 0x24262A, BAND_RGB = 0xD8A72A, PROBE_RGB = 0x6B6E70;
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
		int canopyLight = ParachuteRenderer.brighter(light, LevelRenderer.getLightColor(e.level(), BlockPos.containing(at.add(0.0, RetroCanopyEntity.LIFT + 8.0, 0.0))));
        ms.pushPose();
        ms.translate(at.x-base.x,at.y-base.y,at.z-base.z);
        draw(ms,buffers,light,canopyLight,at,ship,e.liftPoints(),e.color(),e.deployTicks(pt),
                e.state()==RetroCanopyEntity.CUT,e.collapse(pt),e.groundY());
        ms.popPose();
        super.render(e,entityYaw,pt,ms,buffers,light);
    }

    static void draw(PoseStack ms,MultiBufferSource buffers,int light,int canopyLight,Vec3 at,Object ship,
                     Vec3[] lift,int color,double deploy,boolean cut,double collapse,double groundY) {
        double time=deploy,k=RetroCanopyEntity.SCALE;
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RoundCanopyDraw.TEX));
		AABB lb = ship == null ? null : VsPhysics.localBounds(ship);
		double raise = RetroCanopyEntity.RAISE;                             // the cluster's frame: RAISE over the pack's top, a size up
		double[][] corners = tankCorners(lift, ship, at, raise, k);
		double ground = cut ? (groundY - at.y - raise) / k + 0.03 : Double.NEGATIVE_INFINITY;
		double[] sw = RoundShape.swing(time, deploy);
		double calm = 0.3 * (1.0 - collapse);                               // tens of tonnes swing little
		double pitch = sw[0] * calm, bank = sw[1] * calm;
		double drape = cut ? RoundShape.drape(collapse) : 0.0;
		// the cluster, its long slings and the confluence (the rocket pack well over the tank), a size up
		ms.pushPose();
		ms.translate(0.0, raise, 0.0);
		ms.scale((float) k, (float) k, (float) k);
		RoundCanopyDraw.drawCluster(vc, ms.last().pose(), ms.last().normal(), deploy, time, pitch, bank, collapse, drape, ground, color,
				canopyLight, light, corners);
		ms.popPose();
		Matrix4f m = ms.last().pose();
		Matrix3f nm = ms.last().normal();
		double[] conf = ParachuteRenderer.add(ParachuteRenderer.scale(RoundCanopyDraw.confluence(pitch, bank, collapse, ground), k), new double[] {0.0, raise, 0.0});
		rocketPack(vc, m, nm, conf, light);
		if (!cut && ship != null && lb != null) {
			probes(vc, m, nm, ship, lb, at, light);
		}
	}

	/**
	 * The slings' ends (render transform), in the cluster's frame ({@code raise} over the pack's top, a size down): the
	 * hull's lifting points the entity's client tick found ({@link RetroCanopyEntity#liftPoints}, shipyard; no block reads
	 * here, in the render loop), or, none yet, round the pack.
	 */
	static double[][] tankCorners(Vec3[] lift, Object ship, Vec3 at, double raise, double k) {
		double[][] out = new double[4][];
		for (int i = 0; i < 4; i++) {
			int sx = (i & 2) == 0 ? 1 : -1, sz = (i & 1) == 0 ? 1 : -1;      // inward
			Vec3 w = lift == null || ship == null ? null : VsPhysics.pointToWorld(ship, lift[i], true);
			out[i] = w == null ? new double[] {-sx * 0.45 / k, -raise / k, -sz * 0.45 / k}
					: new double[] {(w.x - at.x) / k, (w.y - at.y - raise) / k, (w.z - at.z) / k};
		}
		return out;
	}

	/**
	 * The rocket pack under the confluence: an olive drum with a warning band, four nozzles under it. Their flame and smoke
	 * are the bread arsenal's particles (RetroExhaust), not drawn here.
	 */
	static void rocketPack(VertexConsumer vc, Matrix4f m, Matrix3f nm, double[] conf, int light) {
		double x = conf[0], y = conf[1], z = conf[2];
		cuboid(vc, m, nm, x - 0.36, y - 0.85, z - 0.36, x + 0.36, y - 0.15, z + 0.36, PACK_RGB, light);
		cuboid(vc, m, nm, x - 0.38, y - 0.62, z - 0.38, x + 0.38, y - 0.52, z + 0.38, BAND_RGB, light);
		cuboid(vc, m, nm, x - 0.12, y - 0.15, z - 0.12, x + 0.12, y, z + 0.12, METAL_RGB, light);    // the riser shackle
		for (int n = 0; n < 4; n++) {
			double nx = x + (n % 2 == 0 ? -0.2 : 0.2), nz = z + (n < 2 ? -0.2 : 0.2);
			cuboid(vc, m, nm, nx - 0.09, y - 1.0, nz - 0.09, nx + 0.09, y - 0.85, nz + 0.09, NOZZLE_RGB, light);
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
			int col = ParachuteRenderer.shade(rgb, shade[f]);
			for (int v : faces[f]) {
				ParachuteRenderer.vertex(vc, m, nm, c[v], ParachuteRenderer.PLAIN_U, ParachuteRenderer.PLAIN_V, col, light, normals[f]);
			}
		}
	}
}
