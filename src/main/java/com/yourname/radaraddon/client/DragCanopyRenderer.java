package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.parachute.DragCanopyEntity;
import com.yourname.radaraddon.parachute.DragChuteMath;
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
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * PC-5: one canopy of a fighter's drag chute, after the reference photos (card). ROUND (J-10 / F-16 / Typhoon): a long
 * riser strap from the fin root to the confluence, the lines fanning out to a ribbon canopy - RoundShape at
 * {@link #ROUND_XZ} across and {@link #ROUND_Y} along (narrower and deeper than a paratrooper's: about 4.6 m across,
 * 3 m deep on 5.9 m lines, as the J-10's) - white with dark crown and skirt bands, its ribbon gaps open. CROSS (Su-27 / Su-30 / J-11 pair): the lines
 * straight from the tail cone to a cruciform canopy (CrossCanopyDraw), orange crown, cream ribbon walls. Both trail an
 * orange pilot chute off the crown. Attached, it is drawn on this client's render of the ship (VsPhysics render
 * transform) along DragCanopyEntity.stream: the synced trailing direction (a pair's already splayed apart), riding up the
 * wake; slowing below DragChuteMath.V_SAG it sags and empties, kept over the ground the server sees under it. Free, at
 * the entity: emptying from as full as it was, sinking, lying spread flat on the ground. Motion (r4, user 11-12 "感觉伞的
 * 物理动画还需要精进 主要是感觉帧数低"): the synced direction, speed and ground eased every frame (DragCanopyEntity.easeDrawn,
 * no 20 Hz steps: a turn swings the chute across, slowing sags it smoothly), the whole chute swinging about the tail
 * (DragChuteMath.sway: a slow coning, a quicker shake) and breathing (DragChuteMath.pulse), smooth in time at any frame
 * rate. Top-level class.
 */
public final class DragCanopyRenderer extends EntityRenderer<DragCanopyEntity> {

	static final ResourceLocation TEX = new ResourceLocation("radaraddon", "textures/entity/drag_canopy.png");
	static final ResourceLocation TEX_CROSS = new ResourceLocation("radaraddon", "textures/entity/drag_canopy_cross.png");
	/** The round canopy's scale off RoundShape: across, along the stream. */
	static final float ROUND_XZ = 0.64F, ROUND_Y = 1.1F;
	/** The riser strap's half width (m) and colour; lying flat, the canopy's lift so its squashed lower half is not underground (m). */
	static final double STRAP = 0.035, REST_LIFT = 0.4;
	static final int STRAP_RGB = 0xD8C8A0;

	public DragCanopyRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		shadowRadius = 0.0F;
	}

	@Override
	public ResourceLocation getTextureLocation(DragCanopyEntity e) {
		return e.kind() == DragCanopyEntity.CROSS ? TEX_CROSS : TEX;
	}

	@Override
	public void render(DragCanopyEntity e, float entityYaw, float pt, PoseStack ms, MultiBufferSource buffers, int light) {
		Vec3 base = new Vec3(Mth.lerp(pt, e.xo, e.getX()), Mth.lerp(pt, e.yo, e.getY()), Mth.lerp(pt, e.zo, e.getZ()));
		double time = e.age() + pt, full = RoundShape.FULL_TICKS, from = RoundShape.INFLATE_FROM;
		boolean cross = e.kind() == DragCanopyEntity.CROSS;
		double riser = DragCanopyEntity.riser(e.kind());
		boolean attached = e.state() == DragCanopyEntity.OPEN;
		boolean resting = !attached && !Float.isNaN(e.restY());
		e.easeDrawn(time);                                                   // the synced values eased every frame: no 20 Hz steps
		double speed = e.drawSpeed(), seed = e.getId() * 0.618;
		Vec3 d = e.drawDir(), at, conf;
		double deploy;
		if (attached) {
			Object ship = VsPhysics.isLiveLevel(e.level()) ? VsPhysics.shipAt(e.level(), e.attach()) : null;
			Vec3 exit = ship != null && VsPhysics.shipId(ship) == e.shipId() ? DragCanopyEntity.exitWorld(ship, e.attach(), e.face(), true) : null;
			at = exit != null ? exit : base;
			// it fills at speed, riding up the wake; slowing, it sags behind and below and empties - never into the ground
			double s = DragChuteMath.fill(speed);
			d = DragCanopyEntity.stream(e.kind(), d, e.age() > full ? speed : DragChuteMath.V_SAG, at.y, e.drawFloor());
			// it swings about the tail: a slow coning, a quicker shake in the wake (smooth in time)
			d = swayed(d, DragChuteMath.sway(time, Math.min(speed, time * 3.0), seed));
			deploy = time < full || s >= 1.0 ? Math.min(time, full) : from + (full - from) * s;
			conf = at.add(d.scale(riser));
		} else {
			conf = base;
			// let go, it empties from as full as it was to a heap of fabric (still spread a little: it lies flat on the ground)
			double empty = 1.0 - Math.min(1.0, (e.stateAge() + pt) / DragCanopyEntity.EMPTY_TICKS);
			double start = RoundShape.FILL_FROM + (full - RoundShape.FILL_FROM) * Math.min(0.6, DragChuteMath.fill(speed));
			deploy = RoundShape.FILL_FROM + (start - RoundShape.FILL_FROM) * (0.75 + 0.25 * empty);
			at = conf.subtract(safe(d).scale(riser));                      // the riser's loose end trails ahead of it
			if (resting) {
				at = new Vec3(at.x, conf.y, at.z);
			}
		}
		d = safe(d);
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(e)));
		int canopyLight = ParachuteRenderer.brighter(light, LevelRenderer.getLightColor(e.level(), BlockPos.containing(conf.add(d.scale(5.0)))));
		ms.pushPose();
		ms.translate(conf.x - base.x, conf.y - base.y, conf.z - base.z);
		// the riser strap, tail to confluence
		strap(vc, ms.last().pose(), ms.last().normal(), new double[] {at.x - conf.x, at.y - conf.y, at.z - conf.z}, new double[] {0.0, 0.0, 0.0}, STRAP_RGB, light);
		if (resting) {
			ms.translate(0.0, REST_LIFT, 0.0);
			ms.scale(1.0F, 0.18F, 1.0F);                                    // lying flat on the ground
		}
		// the lines and the canopy, their axis down the stream (the shapes' +y), breathing in the wake
		ms.mulPose(new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, (float) d.x, (float) d.y, (float) d.z));
		float b = attached ? (float) DragChuteMath.pulse(time, speed, seed) : 0.0F;
		ms.scale(1.0F + b, 1.0F - 0.5F * b, 1.0F + b);
		if (cross) {
			CrossCanopyDraw.draw(vc, ms.last().pose(), ms.last().normal(), deploy, time, e.color(), canopyLight, light);
		} else {
			round(vc, ms, deploy, time, attached ? 0.25 : 0.6, e.color(), canopyLight, light);
		}
		ms.popPose();
		super.render(e, entityYaw, pt, ms, buffers, light);
	}

	/** The round ribbon canopy, RoundShape scaled to a fighter's, and its pilot chute (drawn unscaled) off the crown or the bag. */
	private static void round(VertexConsumer vc, PoseStack ms, double deploy, double time, double calm, int rgb, int canopyLight, int light) {
		double[] sw = RoundShape.swing(time, Math.max(deploy, RoundShape.INFLATE_FROM));
		double[][][] risers = {{{0.0, 0.0, 0.0}, {0.0, 0.0, 0.0}}, {{0.0, 0.0, 0.0}, {0.0, 0.0, 0.0}}};   // the lines meet at the confluence
		ms.pushPose();
		ms.scale(ROUND_XZ, ROUND_Y, ROUND_XZ);
		RoundCanopyDraw.draw(vc, ms.last().pose(), ms.last().normal(), deploy, time, sw[0] * calm, sw[1] * calm, 0.0, 0.0, Double.NEGATIVE_INFINITY,
				rgb, canopyLight, light, risers);
		ms.popPose();
		double[] bag = RoundShape.bag(deploy);
		double tip;
		if (bag != null) {
			tip = (bag[1] + bag[3] * 0.5) * ROUND_Y;
		} else if (deploy < RoundShape.INFLATE_FROM) {
			tip = RoundShape.LINE * 0.95 * ROUND_Y;
		} else {
			tip = RoundShape.point(0, 0.5, 0.0, true, deploy, time, 0.0)[1] * ROUND_Y;
		}
		CrossCanopyDraw.pilotChute(vc, ms.last().pose(), ms.last().normal(), new double[] {0.0, tip, 0.0}, bag != null ? Math.min(1.0, deploy / 2.0) : 1.0,
				time, canopyLight, light);
	}

	/** {@code d} (unit) turned by the sway (rad: across, up), about the tail. */
	static Vec3 swayed(Vec3 d, double[] sway) {
		Vec3 across = d.cross(new Vec3(0.0, 1.0, 0.0));
		if (across.lengthSqr() < 1.0E-6) {
			across = new Vec3(1.0, 0.0, 0.0);
		}
		across = across.normalize();
		Vec3 up = across.cross(d).normalize();
		return d.add(across.scale(sway[0])).add(up.scale(sway[1])).normalize();
	}

	private static Vec3 safe(Vec3 d) {
		double l = d.length();
		return l < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : d.scale(1.0 / l);
	}

	/** The riser: a flat webbing strap from {@code a} to {@code b}, both ways across (a cross of two quads). */
	static void strap(VertexConsumer vc, Matrix4f m, Matrix3f nm, double[] a, double[] b, int rgb, int light) {
		double[] d = ParachuteRenderer.sub(b, a);
		double len = Math.sqrt(ParachuteRenderer.dot(d, d));
		if (len < 1.0E-6) {
			return;
		}
		double[] up = Math.abs(d[1]) < 0.9 * len ? new double[] {0, 1, 0} : new double[] {1, 0, 0};
		double[] w1 = ParachuteRenderer.scale(ParachuteRenderer.unitD(ParachuteRenderer.cross(d, up)), STRAP);
		double[] w2 = ParachuteRenderer.scale(ParachuteRenderer.unitD(ParachuteRenderer.cross(d, w1)), STRAP);
		for (double[][] w : new double[][][] {{w1, w2}, {w2, w1}}) {
			float[] n = ParachuteRenderer.unit(w[1]);
			ParachuteRenderer.vertex(vc, m, nm, ParachuteRenderer.add(a, w[0]), ParachuteRenderer.PLAIN_U, ParachuteRenderer.PLAIN_V, rgb, light, n);
			ParachuteRenderer.vertex(vc, m, nm, ParachuteRenderer.add(b, w[0]), ParachuteRenderer.PLAIN_U, ParachuteRenderer.PLAIN_V, rgb, light, n);
			ParachuteRenderer.vertex(vc, m, nm, ParachuteRenderer.sub(b, w[0]), ParachuteRenderer.PLAIN_U, ParachuteRenderer.PLAIN_V, rgb, light, n);
			ParachuteRenderer.vertex(vc, m, nm, ParachuteRenderer.sub(a, w[0]), ParachuteRenderer.PLAIN_U, ParachuteRenderer.PLAIN_V, rgb, light, n);
		}
	}
}
