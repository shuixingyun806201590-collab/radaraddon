package com.yourname.radaraddon.client;

import com.yourname.radaraddon.crane.CraneRopeClimbMath;
import com.yourname.radaraddon.crane.CraneRopeGrip;
import com.yourname.radaraddon.crane.CraneRopeSeg;
import com.yourname.radaraddon.rappel.RappelAnchorBlockEntity;
import com.yourname.radaraddon.rappel.RappelMath;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * RP-1 client: the local player on a rappel rope. Grabbing, holding on and letting go are the crane rope climb's
 * (CraneRopeClimbClient: the rappel ropes are among CraneRopeClimb.segments); here:
 * <ul>
 * <li>{@link #posed} (the anchor's tick, after the local player's): carried with the rope as the helicopter moves -
 * keeping the distance from the anchor ({@link RappelMath#followTop}), the view turning with the helicopter.</li>
 * <li>Tick END: the fast slide ({@link RappelMath#extraDrop}: keys off; sneak brakes, forward / jump climbs) and
 * hanging at the rope's end ({@link RappelMath#hangLift}). Landing lets go (CraneRopeClimbClient).</li>
 * </ul>
 * Moves collide with the world (MoverType.SHULKER, as the crane rope). RP-1 r2: while any rope holds the local player,
 * VS's ship drag is cleared every tick (VsPhysics.clearShipDrag) - the rope is the only thing carrying them. RP-1 r3:
 * climbing off at the top ({@link #toppingOut}, RappelMath.topOut). Top-level class.
 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RappelClient {
	private RappelClient() {}

	/** The anchor {@code a} worked out its rope this tick (client): carry the local player holding it. */
	public static void posed(RappelAnchorBlockEntity a) {
		LocalPlayer p = Minecraft.getInstance().player;
		CraneRopeSeg s = a.seg();
		if (p == null || s == null || a.getLevel() != p.level() || !CraneRopeGrip.holding(p.getId(), p.level())
				|| !CraneRopeGrip.is(s)) {
			return;
		}
		Vec3 top0 = CraneRopeGrip.top(), bottom0 = CraneRopeGrip.bottom();
		if (top0 == null || bottom0 == null) {
			CraneRopeGrip.letGo(CraneRopeClimbMath.COOLDOWN);
			return;
		}
		double dYaw = CraneRopeClimbMath.wrap(s.heading - CraneRopeGrip.heading());
		double[] d = RappelMath.followTop(arr(top0), arr(bottom0), arr(s.top), arr(s.bottom),
				new double[] {p.getX(), p.getY(), p.getZ()}, dYaw);
		if (d[0] * d[0] + d[1] * d[1] + d[2] * d[2] > 1.0E-12) {
			p.move(MoverType.SHULKER, new Vec3(d[0], d[1], d[2]));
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
		// the move may have touched the hull (VS then marks the ship as stood on): no drag at the end of this tick either
		VsPhysics.clearShipDrag(p);
		// torn off the rope: past CraneRopeClimbMath.LET_GO, or past the top-out reach at the top (RP-1 r3)
		if (CraneRopeClimbMath.toPlayer(arr(s.top), arr(s.bottom), new double[] {p.getX(), p.getY(), p.getZ()})[2]
				> Math.max(CraneRopeClimbMath.LET_GO, RappelMath.letGo(p.getY() + p.getBbHeight(), s.top.y))) {
			CraneRopeGrip.letGo(CraneRopeClimbMath.COOLDOWN);
		}
	}

	@SubscribeEvent
	public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || !event.side.isClient() || !(event.player instanceof LocalPlayer p)
				|| p != Minecraft.getInstance().player || !CraneRopeGrip.holding(p.getId(), p.level())) {
			return;
		}
		// RP-1 r2: any rope (rappel or crane) carries the player itself; VS's EntityDragger (end of the client tick) would
		// move and turn a player who stood on the ship within 20 ticks a second time - flung off a moving helicopter
		VsPhysics.clearShipDrag(p);
		if (!CraneRopeGrip.rappel()) {
			return;
		}
		Vec3 bottom = CraneRopeGrip.bottom();
		if (bottom == null) {
			return;
		}
		boolean climb = p.input.forwardImpulse > 0.0F || p.input.jumping;
		double drop = RappelMath.extraDrop(p.isShiftKeyDown(), climb, p.onGround(), p.getY(), bottom.y);
		if (drop > 0.0) {
			p.move(MoverType.SHULKER, new Vec3(0.0, -drop, 0.0));
		}
		double lift = RappelMath.hangLift(p.getY(), bottom.y);
		if (lift > 0.0) {
			p.move(MoverType.SHULKER, new Vec3(0.0, lift, 0.0));
			Vec3 v = p.getDeltaMovement();
			if (v.y < 0.0) {
				p.setDeltaMovement(v.x, 0.0, v.z);
			}
		}
	}

	/**
	 * RP-1 r3: the local player is climbing off at the top of the rappel rope whose top is {@code top} (RappelMath.topOut):
	 * forward held, the head at the anchor, and terrain or a ship ahead within RappelMath.TOP_AHEAD past the body - a hull
	 * or wall at knee or waist height, or a floor to stand on (probed down from waist height to just under the feet: once
	 * the player has risen past the sill, the door opening ahead is empty at those heights).
	 */
	public static boolean toppingOut(LocalPlayer p, Vec3 top) {
		boolean forward = p.input.forwardImpulse > 0.0F;
		double head = p.getY() + p.getBbHeight();
		if (!forward || !RappelMath.atTop(head, top.y)) {
			return false;
		}
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 f = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
		double reach = p.getBbWidth() * 0.5 + RappelMath.TOP_AHEAD;
		boolean ahead = false;
		for (double up : new double[] {0.3, 1.0}) {
			Vec3 from = p.position().add(0.0, up, 0.0);
			WorldShipRayHit h = WorldShipRayClip.clip(p.level(), from, from.add(f.scale(reach)), -1L);
			if (h != null && !h.miss()) {
				ahead = true;
				break;
			}
		}
		for (double d = p.getBbWidth() * 0.5 + 0.3; !ahead && d <= reach + 1.0E-6; d += 0.45) {
			Vec3 from = p.position().add(f.scale(d)).add(0.0, 1.2, 0.0);
			WorldShipRayHit h = WorldShipRayClip.clip(p.level(), from, from.add(0.0, -1.8, 0.0), -1L);
			ahead = h != null && !h.miss();
		}
		return RappelMath.topOut(forward, head, top.y, ahead);
	}

	/** Lift over the sill first. Every step uses normal collision movement. */
	static boolean stepInside(LocalPlayer p,Vec3 top){
		if(p.isShiftKeyDown() || p.input.forwardImpulse<=0 || !RappelMath.atTop(p.getY()+p.getBbHeight(),top.y))return false;
		double yaw=Math.toRadians(p.getYRot());
		Vec3 forward=new Vec3(-Math.sin(yaw),0,Math.cos(yaw));
		for(double d=.52;d<1.95;d+=.22){
			Vec3 q=p.position().add(forward.scale(d));
			if(Math.hypot(q.x-top.x,q.z-top.z)>RappelMath.TOP_REACH+.1)break;
			Vec3 start=new Vec3(q.x,p.getY()+1.35,q.z);
			WorldShipRayHit hit=WorldShipRayClip.clip(p.level(),start,start.add(0,-1.85,0),-1L);
			if(hit==null || hit.miss())continue;
			double up=hit.location().y-p.getY()+.04;
			if(up>1.28 || up<-.45)continue;
			Vec3 step=forward.scale(d).add(0,up,0);
			if(!p.level().noCollision(p,p.getBoundingBox().move(step)))continue;
			if(up>.08)p.move(MoverType.SHULKER,new Vec3(0,Math.min(.15,up),0));
			else p.move(MoverType.SHULKER,forward.scale(.12));
			return true;
		}
		return false;
	}

	/** RP-1 r3: terrain or a ship within RappelMath.TOP_FLOOR under the local player's feet (climbing off: let go there). */
	static boolean floorUnder(LocalPlayer p) {
		Vec3 from = p.position().add(0.0, 0.05, 0.0);
		WorldShipRayHit h = WorldShipRayClip.clip(p.level(), from, from.add(0.0, -0.05 - RappelMath.TOP_FLOOR, 0.0), -1L);
		return h != null && !h.miss();
	}

	private static double[] arr(Vec3 v) {
		return new double[] {v.x, v.y, v.z};
	}

}
