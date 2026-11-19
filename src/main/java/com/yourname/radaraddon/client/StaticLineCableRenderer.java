package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.parachute.StaticLineCableBlockEntity;
import com.yourname.radaraddon.parachute.StaticLineHook;
import com.yourname.radaraddon.parachute.StaticLineMath;
import com.yourname.radaraddon.parachute.StaticLineTrail;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * PC-6: the static lines of a cable (伞兵钢索). A hooked jumper's line from its snap on the cable to the top of his pack
 * (sagging while slack: StaticLineMath.sag); a used line (user 11-14 "拉绳和包盖留在门外") from its snap out over the
 * door sill and away on the relative wind - the ship's velocity there, reversed (hanging down when it hovers) - its
 * end fluttering, the torn-off pack cover on it. On a ship the pose stack is the ship's (VS draws its block entities in
 * it): world points and directions are turned into it with the ship's render transform each frame (TK-015 rule 1). The
 * line is a thin white crossed ribbon, the cover a khaki box, both off T5PackModel's texture in the block's light.
 * Top-level class.
 */
public final class StaticLineCableRenderer implements BlockEntityRenderer<StaticLineCableBlockEntity> {

	/** The ribbon's half width; the cover's half sizes (blocks); trailing segments. */
	static final double W = 0.03, COVER_X = 0.2, COVER_Y = 0.28, COVER_Z = 0.065;
	static final int SEGMENTS = 10;
	/** Below this ship speed (blocks a second) a used line hangs down instead of streaming. */
	static final double STREAM_SPEED = 2.0;
	static final float PX = 0.9375F / 16.0F;

	public StaticLineCableRenderer(BlockEntityRendererProvider.Context ctx) {
	}

	@Override
	public void render(StaticLineCableBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffers, int light, int overlay) {
		Level level = be.getLevel();
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		BlockPos pos = be.getBlockPos();
		java.util.List<Integer> cabin = StaticLineCabinHooks.on(pos, level.getGameTime());
		if (be.hooks().isEmpty() && be.trails().isEmpty() && cabin.isEmpty()) {
			return;
		}
		Object ship = VsPhysics.shipAt(level, pos);
		Vec3 origin = Vec3.atLowerCornerOf(pos);
		Vec3 down = new Vec3(0.0, -1.0, 0.0);
		if (ship != null) {
			Vec3 d = VsPhysics.directionToLocal(ship, down, true);
			if (d != null && d.lengthSqr() > 1.0E-9) {
				down = d.normalize();
			}
		}
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(T5PackModel.TEX));
		Matrix4f m = ms.last().pose();
		Matrix3f nm = ms.last().normal();
		for (StaticLineHook h : be.hooks()) {
			LivingEntity p = jumper(level, h);
			if (p == null || p.isPassenger()) {
				continue;
			}
			Vec3 packW = packTop(p, pt), pack = ship == null ? packW : VsPhysics.pointToLocal(ship, packW, true);
			if (pack == null) {
				continue;
			}
			Vec3 snap = be.snapPoint(h, pack);
			if (snap.distanceTo(pack) > StaticLineMath.FAR) {
				continue;
			}
			double sag = StaticLineMath.sag(StaticLineMath.LINE - snap.distanceTo(pack));
			Vec3 mid = snap.add(pack).scale(0.5).add(down.scale(sag)), prev = snap;
			for (int k = 1; k <= SEGMENTS; k++) {
				double s = (double) k / SEGMENTS, a = (1 - s) * (1 - s), b = 2 * s * (1 - s), c = s * s;
				Vec3 q = snap.scale(a).add(mid.scale(b)).add(pack.scale(c));
				ribbon(vc, m, nm, prev, q, origin, light, T5PackModel.WHITE_U, T5PackModel.WHITE_V);
				prev = q;
			}
		}
		// user 11-18: the jumpers hooked up in the cabin (StaticLineCabinHooks) - this cable block's span, its line to the pack
		for (int id : cabin) {
			if (!(level.getEntity(id) instanceof LivingEntity p)) {
				continue;
			}
			Vec3 packW = packTop(p, pt), pack = ship == null ? packW : VsPhysics.pointToLocal(ship, packW, true);
			if (pack == null) {
				continue;
			}
			int self = be.axis() == net.minecraft.core.Direction.Axis.X ? pos.getX() : pos.getZ();
			Vec3 snap = be.at(StaticLineMath.snap(self + 0.1, self + 0.9, be.along(pack)));
			if (snap.distanceTo(pack) > StaticLineMath.FAR) {
				continue;
			}
			line(vc, m, nm, snap, pack, down, origin, light);
		}
		double time = level.getGameTime() + pt;
		int i = 0;
		for (StaticLineTrail t : be.trails()) {
			trail(vc, m, nm, be, t, ship, down, origin, light, time, i++);
		}
	}

	/** A hooked line: snap -> pack, sagging by the slack left of StaticLineMath.LINE. */
	static void line(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vec3 snap, Vec3 pack, Vec3 down, Vec3 origin, int light) {
		double sag = StaticLineMath.sag(StaticLineMath.LINE - snap.distanceTo(pack));
		Vec3 mid = snap.add(pack).scale(0.5).add(down.scale(sag)), prev = snap;
		for (int k = 1; k <= SEGMENTS; k++) {
			double s = (double) k / SEGMENTS, a = (1 - s) * (1 - s), b = 2 * s * (1 - s), c = s * s;
			Vec3 q = snap.scale(a).add(mid.scale(b)).add(pack.scale(c));
			ribbon(vc, m, nm, prev, q, origin, light, T5PackModel.WHITE_U, T5PackModel.WHITE_V);
			prev = q;
		}
	}

	/** One used line: snap -> out over the sill -> streaming on the relative wind, the cover at its end. */
	private static void trail(VertexConsumer vc, Matrix4f m, Matrix3f nm, StaticLineCableBlockEntity be, StaticLineTrail t, Object ship, Vec3 down,
			Vec3 origin, int light, double time, int index) {
		Vec3 snap = be.at(t.snap);
		Vec3 toSill = t.sill.subtract(snap), flat = toSill.subtract(down.scale(toSill.dot(down)));
		Vec3 out = flat.lengthSqr() > 1.0E-6 ? flat.normalize() : Vec3.ZERO;
		Vec3 door = t.sill.add(out.scale(0.4));
		Vec3 wind = down;
		double flutter = 0.03;
		if (ship != null) {
			Vec3 doorW = VsPhysics.pointToWorld(ship, door, true);
			Vec3 v = doorW == null ? null : VsPhysics.pointVelocity(ship, doorW);
			if (v != null && v.length() > STREAM_SPEED) {
				Vec3 w = VsPhysics.directionToLocal(ship, v.scale(-1.0 / v.length()), true);
				if (w != null && w.lengthSqr() > 1.0E-9) {
					wind = w.normalize().add(down.scale(0.35)).normalize();
					flutter = 0.14;
				}
			}
		}
		double rest = Math.max(1.0, StaticLineMath.LINE - snap.distanceTo(door));
		Vec3 p1 = Math.abs(wind.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
		Vec3 side = wind.cross(p1).normalize(), up = side.cross(wind).normalize();
		Vec3[] pts = new Vec3[SEGMENTS + 2];
		pts[0] = snap;
		pts[1] = door;
		double ph = index * 1.7;
		for (int k = 1; k <= SEGMENTS; k++) {
			double s = (double) k / SEGMENTS;
			pts[k + 1] = door.add(wind.scale(rest * s)).add(side.scale(Math.sin(time * 0.9 + s * 5.0 + ph) * flutter * s))
					.add(up.scale(Math.cos(time * 0.7 + s * 4.0 + ph) * flutter * 1.2 * s));
		}
		// user 11-18: reeling back to the cable - only the first part of the line is left, the end (and cover) sliding back
		double total = 0.0;
		for (int k = 1; k < pts.length; k++) {
			total += pts[k].distanceTo(pts[k - 1]);
		}
		double keep = StaticLineMath.lineLeft(time, t.reelFrom) * total;
		if (keep <= 1.0E-3) {
			return;
		}
		Vec3 prev = pts[0], last = pts[0];
		for (int k = 1; k < pts.length && keep > 1.0E-6; k++) {
			double len = pts[k].distanceTo(prev);
			Vec3 q = len <= keep ? pts[k] : prev.add(pts[k].subtract(prev).scale(keep / len));
			keep -= Math.min(len, keep);
			ribbon(vc, m, nm, prev, q, origin, light, T5PackModel.WHITE_U, T5PackModel.WHITE_V);
			last = prev;
			prev = q;
		}
		Vec3 along = prev.subtract(last);
		along = along.lengthSqr() > 1.0E-9 ? along.normalize() : wind;
		Vec3 cs = along.cross(p1).lengthSqr() > 1.0E-6 ? along.cross(p1).normalize() : side, cn = cs.cross(along).normalize();
		if (t.cover) {
			box(vc, m, nm, prev.add(along.scale(COVER_Y)), cs, along, cn, origin, light);
		}
	}

	/** The top of a player's pack, behind the left shoulder (world, this frame). */
	/**
	 * PC-7: the hooked jumper - a player by UUID; an NPC by the entity id the cable synced, checked against the UUID (an id
	 * is not his after a reload).
	 */
	static LivingEntity jumper(Level level, StaticLineHook h) {
		if (h.entity < 0) {
			return level.getPlayerByUUID(h.player);
		}
		return level.getEntity(h.entity) instanceof LivingEntity l && h.player.equals(l.getUUID()) ? l : null;
	}

	static Vec3 packTop(LivingEntity p, float pt) {
		double b = Math.toRadians(Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot));
		Vec3 feet = p.getPosition(pt);
		double fx = -Math.sin(b), fz = Math.cos(b), lx = Math.cos(b), lz = Math.sin(b);
		double left = 2.6 * PX, back = 5.5 * PX, up = 23.0 * PX;
		return feet.add(lx * left - fx * back, up, lz * left - fz * back);
	}

	/** A segment of line: two crossed quads, visible from any side. */
	static void ribbon(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vec3 a, Vec3 b, Vec3 origin, int light, float u, float v) {
		Vec3 d = b.subtract(a);
		if (d.lengthSqr() < 1.0E-8) {
			return;
		}
		Vec3 t = d.normalize(), h = Math.abs(t.y) < 0.95 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
		Vec3 s1 = t.cross(h).normalize().scale(W), s2 = t.cross(s1).normalize().scale(W);
		for (Vec3 s : new Vec3[] {s1, s2}) {
			Vec3 n = t.cross(s).normalize();
			quad(vc, m, nm, a.subtract(s), a.add(s), b.add(s), b.subtract(s), n, origin, light, u, v, 0xFFF2F0E6);
		}
	}

	/** The pack cover: a box centred at {@code c}, axes {@code ax, ay, az} (unit), half sizes COVER_X / Y / Z. */
	static void box(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vec3 c, Vec3 ax, Vec3 ay, Vec3 az, Vec3 origin, int light) {
		Vec3 x = ax.scale(COVER_X), y = ay.scale(COVER_Y), z = az.scale(COVER_Z);
		Vec3[][] faces = {
				{x, y, z}, {x.scale(-1), y, z.scale(-1)}, {z, y, x.scale(-1)}, {z.scale(-1), y, x}, {x, z.scale(-1), y}, {x, z, y.scale(-1)}};
		for (Vec3[] f : faces) {
			Vec3 r = f[0], u = f[1], n = f[2], cc = c.add(n);
			quad(vc, m, nm, cc.subtract(r).subtract(u), cc.add(r).subtract(u), cc.add(r).add(u), cc.subtract(r).add(u), n.normalize(), origin, light,
					T5PackModel.KHAKI_U, T5PackModel.KHAKI_V, 0xFFFFFFFF);
		}
	}

	static void quad(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 n, Vec3 origin, int light, float u, float v, int argb) {
		for (Vec3 p : new Vec3[] {a, b, c, d}) {
			vc.vertex(m, (float) (p.x - origin.x), (float) (p.y - origin.y), (float) (p.z - origin.z))
					.color((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, (argb >>> 24) & 255).uv(u, v)
					.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, (float) n.x, (float) n.y, (float) n.z).endVertex();
		}
	}

	@Override
	public boolean shouldRenderOffScreen(StaticLineCableBlockEntity be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 128;
	}
}
