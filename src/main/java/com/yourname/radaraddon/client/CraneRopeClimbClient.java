package com.yourname.radaraddon.client;

import com.yourname.radaraddon.crane.CraneRopeClimb;
import com.yourname.radaraddon.crane.CraneRopeClimbMath;
import com.yourname.radaraddon.crane.CraneRopeGrip;
import com.yourname.radaraddon.crane.CraneRopeSeg;
import com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * RIG-9 client: the local player grabs a crane rope, holds on and is carried with it.
 * <ul>
 * <li>Tick START (before the vanilla travel): not allowed to climb, or the rope gone - let go; not holding - grab the
 * nearest rope {@link CraneRopeClimbMath#grab} allows. Vanilla ladder physics then climbs (ContraptionClimb answers
 * onClimbable from CraneRopeGrip; MixinLocalPlayerContraptionLadder turns "forward" into a climb).</li>
 * <li>{@link #posed} (the crane base's tick, right after it posed its parts - review 1: the same ends the parts are drawn
 * from, not a tick late): follow the held rope's motion since the last pose, the view turning with the hook.</li>
 * <li>Tick END (after travel): back off to let go; otherwise stay within HOLD of the rope; standing on something lets
 * go.</li>
 * </ul>
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CraneRopeClimbClient {
	private CraneRopeClimbClient() {}

	@SubscribeEvent
	public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
		if (!event.side.isClient() || !(event.player instanceof LocalPlayer p) || p != Minecraft.getInstance().player) {
			return;
		}
		if (event.phase == TickEvent.Phase.START) {
			before(p);
		} else {
			after(p);
		}
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		CraneRopeClimb.clearClient();
	}

	private static void before(LocalPlayer p) {
		boolean held = CraneRopeGrip.holding(p.getId(), p.level());
		if (!CraneRopeClimb.eligible(p)) {
			if (held) {
				CraneRopeGrip.letGo(0);
			}
			return;
		}
		boolean cooling = CraneRopeGrip.cooling();
		if (!held && cooling) {
			return;
		}
		List<CraneRopeSeg> segs = new ArrayList<>();
		CraneRopeClimb.segments(p.level(), segs);
		if (held) {
			// the crane may not tick any more (unloaded, put back): then posed never comes
			if (find(segs) == null) {
				CraneRopeGrip.letGo(CraneRopeClimbMath.COOLDOWN);
			}
			return;
		}
		double[] feet = {p.getX(), p.getY(), p.getZ()};
		Vec3 look = p.getLookAngle();
		CraneRopeSeg best = null;
		double bestD = Double.MAX_VALUE;
		for (CraneRopeSeg s : segs) {
			double[] a = arr(s.top), b = arr(s.bottom);
			double[] c = CraneRopeClimbMath.toPlayer(a, b, feet);
			Vec3 on = s.bottom.add(s.top.subtract(s.bottom).scale(c[0]));
			double hx = on.x - p.getX(), hz = on.z - p.getZ(), hl = Math.sqrt(hx * hx + hz * hz);
			double ll = Math.sqrt(look.x * look.x + look.z * look.z);
			double face = hl < 1.0E-6 ? 1.0 : ll < 1.0E-6 ? 0.0 : (hx * look.x + hz * look.z) / (hl * ll);
			if (c[2] < bestD && CraneRopeClimbMath.grab(c[2], p.onGround(), p.input.forwardImpulse > 0.0F, face,
					CraneRopeClimbMath.ropeY(a, b, feet), p.getY(), CraneRopeClimbMath.minFeet(s.hoist(), s.bottom.y))) {
				bestD = c[2];
				best = s;
			}
		}
		if (best != null) {
			CraneRopeGrip.take(p.getId(), p.level(), best);
		}
	}

	/** The crane base {@code base} posed its parts this tick (client): carry the local player holding one of its ropes. */
	public static void posed(CraneBaseBlockEntity base) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null || base.getLevel() != p.level() || !CraneRopeGrip.holding(p.getId(), p.level())
				|| CraneRopeGrip.base() != base.getBlockPos().asLong()) {
			return;
		}
		List<CraneRopeSeg> segs = new ArrayList<>();
		CraneRopeClimb.ropes(p.level(), base, segs);
		CraneRopeSeg s = find(segs);
		Vec3 top0 = CraneRopeGrip.top(), bottom0 = CraneRopeGrip.bottom();
		if (s == null || top0 == null || bottom0 == null) {
			CraneRopeGrip.letGo(CraneRopeClimbMath.COOLDOWN);
			return;
		}
		double dYaw = CraneRopeClimbMath.wrap(s.heading - CraneRopeGrip.heading());
		double[] d = CraneRopeClimbMath.follow(arr(top0), arr(bottom0), arr(s.top), arr(s.bottom), s.hoist(),
				new double[] {p.getX(), p.getY(), p.getZ()}, dYaw);
		if (d[0] * d[0] + d[1] * d[1] + d[2] * d[2] > 1.0E-12) {
			p.move(MoverType.SHULKER, new Vec3(d[0], d[1], d[2]));
		}
		if (d[3] > 0.0) {
			// pressed under the guide sheave: no climbing on into it (review 10)
			Vec3 v = p.getDeltaMovement();
			if (v.y > 0.0) {
				p.setDeltaMovement(v.x, 0.0, v.z);
			}
		}
		if (dYaw != 0.0) {
			float y = (float) dYaw;
			p.setYRot(p.getYRot() + y);
			p.yRotO += y;
			p.yHeadRot += y;
			p.yHeadRotO += y;
			p.yBodyRot += y;
			p.yBodyRotO += y;
		}
		CraneRopeGrip.remember(s);
		if (CraneRopeClimbMath.toPlayer(arr(s.top), arr(s.bottom), new double[] {p.getX(), p.getY(), p.getZ()})[2]
				> CraneRopeClimbMath.LET_GO) {
			CraneRopeGrip.letGo(CraneRopeClimbMath.COOLDOWN);
		}
	}

	private static void after(LocalPlayer p) {
		if (!CraneRopeGrip.holding(p.getId(), p.level())) {
			return;
		}
		Vec3 top = CraneRopeGrip.top(), bottom = CraneRopeGrip.bottom();
		if (top == null || bottom == null) {
			CraneRopeGrip.letGo(0);
			return;
		}
		double[] c = CraneRopeClimbMath.toPlayer(arr(top), arr(bottom), new double[] {p.getX(), p.getY(), p.getZ()});
		Vec3 on = bottom.add(top.subtract(bottom).scale(c[0]));
		double ox = p.getX() - on.x, oz = p.getZ() - on.z;
		if (p.input.forwardImpulse < 0.0F) {
			// backing off: no pull this tick; one step past HOLD opens the hand (review 2)
			if (Math.sqrt(ox * ox + oz * oz) > CraneRopeClimbMath.LET_GO_BACK) {
				CraneRopeGrip.letGo(CraneRopeClimbMath.COOLDOWN);
			}
			return;
		}
		if (p.onGround() && p.input.forwardImpulse <= 0.0F) {
			// standing on the hook, a deck or the ground
			CraneRopeGrip.letGo(CraneRopeClimbMath.COOLDOWN);
			return;
		}
		if (CraneRopeGrip.rappel() && RappelClient.toppingOut(p, top)) {
			// RP-1 r3: climbing off at a rappel rope's top - no pull back to the line; over something to stand on, let go;
			// never further than the reach (nothing to fall into short of the deck)
			double off = Math.sqrt(ox * ox + oz * oz);
			if (com.yourname.radaraddon.rappel.RappelMath.topRelease(p.onGround(), RappelClient.floorUnder(p), off)) {
				CraneRopeGrip.letGo(CraneRopeClimbMath.COOLDOWN);
				return;
			}
			if(RappelClient.stepInside(p,top))return;
			double[] r = com.yourname.radaraddon.rappel.RappelMath.topHold(ox, oz);
			if (r[0] != 0.0 || r[1] != 0.0) {
				p.move(MoverType.SHULKER, new Vec3(r[0], 0.0, r[1]));
			}
			return;
		}
		double[] h = CraneRopeClimbMath.hold(ox, oz);
		if (h[0] != 0.0 || h[1] != 0.0) {
			p.move(MoverType.SHULKER, new Vec3(h[0], 0.0, h[1]));
		}
	}

	@Nullable
	private static CraneRopeSeg find(List<CraneRopeSeg> segs) {
		for (CraneRopeSeg s : segs) {
			if (CraneRopeGrip.is(s)) {
				return s;
			}
		}
		return null;
	}

	private static double[] arr(Vec3 v) {
		return new double[] {v.x, v.y, v.z};
	}
}
