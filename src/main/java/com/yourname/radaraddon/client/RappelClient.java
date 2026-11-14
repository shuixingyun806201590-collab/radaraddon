package com.yourname.radaraddon.client;

import com.yourname.radaraddon.crane.CraneRopeClimbMath;
import com.yourname.radaraddon.crane.CraneRopeGrip;
import com.yourname.radaraddon.crane.CraneRopeSeg;
import com.yourname.radaraddon.rappel.RappelAnchorBlockEntity;
import com.yourname.radaraddon.rappel.RappelMath;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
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
 * VS's ship drag is cleared every tick (VsPhysics.clearShipDrag) - the rope is the only thing carrying them. Top-level
 * class.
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
		if (CraneRopeClimbMath.toPlayer(arr(s.top), arr(s.bottom), new double[] {p.getX(), p.getY(), p.getZ()})[2]
				> CraneRopeClimbMath.LET_GO) {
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

	private static double[] arr(Vec3 v) {
		return new double[] {v.x, v.y, v.z};
	}

}
