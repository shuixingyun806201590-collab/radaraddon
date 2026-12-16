package com.yourname.radaraddon.client;

import com.yourname.radaraddon.limb.LimbSeat;
import com.yourname.radaraddon.limb.LimbDriveNetwork;
import com.yourname.radaraddon.limb.LimbTentaclePacket;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.LimbTentacleWheel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

/**
 * LIMB-10 (client; user 11-18 「你可以长按鼠标右键 此时能唤出准信和菜单轮盘」): a player on a Create seat of a ship with
 * tentacles holds the right mouse button {@link #HOLD_TICKS} ticks (the radio wheel's RadioRoseModel#TAP_TICKS) - the
 * tentacle wheel opens (LimbTentacleOverlay, the radio's commo-rose system) on what the crosshair is on then: {@link #RANGE}
 * blocks along the look, ships' blocks too (VS clipIncludeShips; past the driver's own ship) and living things. The
 * wheel's options: LimbTentacleWheel (what the tentacles hold: their claws' state from the server). Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class LimbTentacleClient {
	/** Ticks the right button is held before the wheel opens (the radio wheel's). */
	public static final int HOLD_TICKS = RadioRoseModel.TAP_TICKS;
	/** How far the crosshair looks (blocks; the server's range). */
	public static final double RANGE = LimbTentacleWheel.RANGE;
	/** Tentacles are looked for this far round the seat (blocks, in the ship's yard). */
	static final int AROUND = 48;
	private static int held;
	private static int handTicks, tapOrder, lastSent;
	private static BlockPos handStation;
	private static boolean pickClick;
    private static boolean firing;
    private static long activeStation;
    private static boolean hasLance(Minecraft mc) {
        if (!available(mc)) return false;
        for (byte task:LimbStationClient.state().tasks) if (task>=20 && task<=29) return true;
        return false;
    }

    @SubscribeEvent
    public static void lanceInput(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        if (event.isAttack() && hasLance(Minecraft.getInstance())) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    private static void lanceTick(Minecraft mc) {
        if (!hasLance(mc) || firing && activeStation!=LimbStationClient.station().asLong()) {
            if (firing && mc.player!=null && mc.level!=null)
                LimbDriveNetwork.CHANNEL.sendToServer(new LimbTentaclePacket(LimbTentacleWheel.GUIDE,4,
                        0,0,0,activeStation,-1,-1));
            firing=false;
            return;
        }
        activeStation=LimbStationClient.station().asLong();
        boolean held=mc.options.keyAttack.isDown();
        boolean preview=!held && !firing;
        if (preview && mc.player.tickCount%3!=0) return;
        Vec3 eye=mc.player.getEyePosition();
        var hit=LimbStationClient.refreshAim(mc);
        Vec3 point=(held || preview) && hit!=null ? hit.hit : eye;
        if (point.distanceToSqr(eye)>RANGE*RANGE)
            point=eye.add(point.subtract(eye).normalize().scale(RANGE-0.5));
        LimbDriveNetwork.CHANNEL.sendToServer(new LimbTentaclePacket(LimbTentacleWheel.GUIDE,held?3:preview?5:4,
            point.x,point.y,point.z,LimbStationClient.station().asLong(),-1,-1));
        firing=held;
    }
	// Pick-block can be skipped by vanilla on a ray miss. Catch that edge too,
	// but keep the key mapping in charge of held state and user rebindings.
	@SubscribeEvent
	public static void pickPress(net.minecraftforge.client.event.InputEvent.MouseButton.Pre e) {
		Minecraft mc=Minecraft.getInstance();
		if (e.getAction()==org.lwjgl.glfw.GLFW.GLFW_PRESS && mc.options.keyPickItem.matchesMouse(e.getButton())
				&& available(mc)) pickClick=true;
	}
	private static double depth=8;
	private static Vec3 previous;

	static int handTicks() { return handTicks; }
	static double handDepth() { return depth; }
	static boolean waitingForGrip() { return tapOrder!=LimbTentacleWheel.RETRACT && LimbStationClient.hold()==0; }
	private static long tappedUntil;
	static int recentTap() {
		return handTicks==0 && net.minecraft.Util.getMillis()<tappedUntil && handStation!=null
				&& handStation.equals(LimbStationClient.station()) ? tapOrder : -1;
	}

	private static boolean available(Minecraft mc) {
		var state=LimbStationClient.state();
		return mc.player!=null && mc.level!=null && mc.screen==null && mc.isWindowActive()
				&& state!=null && state.tasks.length>0 && LimbStationClient.linked()
				&& !LimbTentacleOverlay.isOpen()
                && !com.yourname.radaraddon.crew.client.CrewWheel.isOpen()
                && !com.yourname.radaraddon.crew.client.CrewWheel.isArmed()
                && (firing || handTicks>0 || !crewWheelsTurn(mc,mc.player));
	}

	@SubscribeEvent
	public static void scroll(net.minecraftforge.client.event.InputEvent.MouseScrollingEvent e) {
		if(LimbFootInput.scroll(e.getScrollDelta())){e.setCanceled(true);return;}
        if (handTicks==0 || !available(Minecraft.getInstance())) return;
		depth=Math.max(2,Math.min(RANGE-1,depth+e.getScrollDelta()*Math.max(0.5,depth*0.1)));
		e.setCanceled(true);
	}

	private static void sendHand(int kind, Vec3 at) {
		LimbDriveNetwork.CHANNEL.sendToServer(new LimbTentaclePacket(LimbTentacleWheel.GUIDE,kind,
				at.x,at.y,at.z,handStation.asLong(),-1,-1));
	}

	private static void handTick(Minecraft mc) {
		boolean click=pickClick;
		pickClick=false;
		if (handTicks==0 && !click) return;
		if (!available(mc) || handTicks>0 && !handStation.equals(LimbStationClient.station())) {
			handTicks=0;
			return; // server lease expires even on disconnect / dismount
		}
		LocalPlayer p=mc.player;
		Vec3 eye=p.getEyePosition();
		if (handTicks==0) {
			LimbAimHit hit=LimbStationClient.aim();
			if (hit==null) return;
			handStation=LimbStationClient.station();
			tappedUntil=0;
			tapOrder=LimbTentacleWheel.quick(hit.aim,LimbStationClient.hold());
			previous=null;
			if (tapOrder==LimbTentacleWheel.GRAB || tapOrder==LimbTentacleWheel.LIFT_SHIP) {
				LimbDriveNetwork.CHANNEL.sendToServer(new LimbTentaclePacket(tapOrder,hit.aim,hit.hit.x,hit.hit.y,
						hit.hit.z,hit.block,hit.face,hit.entity));
			}
			if (tapOrder!=LimbTentacleWheel.RELEASE)
				depth=hit.aim==LimbTentacleWheel.AIM_NONE ? 8 : Math.max(2,Math.min(RANGE-1,eye.distanceTo(hit.hit)));
		}
		if (!mc.options.keyPickItem.isDown()) {
			if (handTicks<4) tappedUntil=net.minecraft.Util.getMillis()+650;
			if (handTicks<4 && (tapOrder==LimbTentacleWheel.RELEASE || tapOrder==LimbTentacleWheel.RETRACT)) {
				LimbDriveNetwork.CHANNEL.sendToServer(new LimbTentaclePacket(tapOrder,0,eye.x,eye.y,eye.z,0,-1,-1));
			} else if (previous!=null) sendHand(0,eye);
			handTicks=0;
			return;
		}
		if (++handTicks<4 || previous!=null && handTicks-lastSent<2) return;
		boolean carry=tapOrder!=LimbTentacleWheel.RETRACT;
		if (carry && LimbStationClient.hold()==LimbTentacleWheel.HOLD_NONE) return;
		// Same sight line as aiming, even with the orbit camera behind the hull.
		Vec3 goal=eye.add(p.getViewVector(1).scale(depth));
		if (com.yourname.radaraddon.crew.client.CrewGunnerCam.active()) {
			var cam=mc.gameRenderer.getMainCamera();
			Vec3 look=Vec3.directionFromRotation(cam.getXRot(),cam.getYRot());
			Vec3 origin=cam.getPosition();
			Vec3 offset=origin.add(look.scale(eye.subtract(origin).dot(look))).subtract(eye);
			goal=eye.add(offset.add(look.scale(Math.sqrt(Math.max(0.01,depth*depth-offset.lengthSqr())))).normalize().scale(depth));
		}
		if (previous!=null && handTicks-lastSent<4 && goal.distanceToSqr(previous)<0.0025) return;
		sendHand(carry?2:1,goal);
		previous=goal;
		lastSent=handTicks;
	}
	/** The ship the seat is on (its own blocks are not targets: the crosshair looks past them). */
	private static long seatShip = -1L;

	/**
	 * A seated driver's right button is the wheel's on a ship with tentacles: no use of the block or thing looked at (LIMB-10
	 * real client: holding it while seated put the tentacle's own base back - the empty-hand use - and dropped what it held).
	 */
	@SubscribeEvent
	public static void onUse(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered e) {
		Minecraft mc = Minecraft.getInstance();
		BlockPos at = LimbSeat.cell(mc.player);
		if (e.isPickBlock() && available(mc)) {
			pickClick=true;
			e.setCanceled(true);
			e.setSwingHand(false);
			return;
		}
		if (e.isUseItem() && at != null && mc.level != null && !crewWheelsTurn(mc, mc.player)
				&& !tentacles(mc.level, at).isEmpty()) {
			e.setCanceled(true);
			e.setSwingHand(false);
		}
	}

	private LimbTentacleClient() {}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		LimbFootInput.tick(mc);
        lanceTick(mc);
        handTick(mc);
		LocalPlayer p = mc.player;
		BlockPos at = LimbSeat.cell(p);
		if (at!=null && mc.level!=null && mc.screen==null && !mc.options.keyUse.isDown()
				&& held>0 && held<HOLD_TICKS && !crewWheelsTurn(mc,p) && !LimbTentacleOverlay.isOpen()
				&& p.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity) {
			var arms=tentacles(mc.level,at);
			if (!arms.isEmpty()) {
				long id=com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.shipAt(mc.level,at));
				LimbAimHit hit=aim(mc,p,id);
				boolean carrying=arms.stream().anyMatch(b->b.clawHeld()!=LimbTentacleWheel.HOLD_NONE);
				int action=carrying ? LimbTentacleWheel.RELEASE : hit.aim==LimbTentacleWheel.AIM_SHIP ?
						LimbTentacleWheel.LIFT_SHIP : hit.aim==LimbTentacleWheel.AIM_MOB ? LimbTentacleWheel.GRAB : -1;
				if (action>=0) com.yourname.radaraddon.limb.LimbDriveNetwork.CHANNEL.sendToServer(
						new com.yourname.radaraddon.limb.LimbTentaclePacket(action,hit.aim,hit.hit.x,hit.hit.y,hit.hit.z,hit.block,hit.face,hit.entity));
			}
		}
		if (at == null || mc.level == null || mc.screen != null || !mc.options.keyUse.isDown()
				|| crewWheelsTurn(mc, p)) {
			held = 0;
			return;
		}
		if (++held != HOLD_TICKS || LimbTentacleOverlay.isOpen()) {
			return;
		}
		seatShip = com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.shipAt(mc.level, at));
		List<LimbBaseBlockEntity> ts = tentacles(mc.level, at);
		if (ts.isEmpty()) {
			return;
		}
		int hold = LimbTentacleWheel.HOLD_NONE;
		for (LimbBaseBlockEntity b : ts) {
			hold = Math.max(hold, b.clawHeld());
		}
		open(mc, p, hold);
	}

	/**
	 * The same held right click belongs to the crew command wheel (CREW-UI1: held on one of the player's own crew members, or
	 * that wheel already up / waiting for a point): the tentacle wheel stays shut so the two never open together.
	 */
	static boolean crewWheelsTurn(Minecraft mc, LocalPlayer p) {
		if (com.yourname.radaraddon.crew.client.CrewWheel.isOpen() || com.yourname.radaraddon.crew.client.CrewWheel.isArmed()) {
			return true;
		}
		return mc.hitResult instanceof EntityHitResult eh && eh.getEntity() instanceof com.yourname.radaraddon.crew.CrewMember m
				&& m.isAlive() && p.getUUID().equals(m.syncedOwner());
	}

	/** The player sits on a Create seat (the wheel shuts when they get up). */
	static boolean seated(Minecraft mc) {
		BlockPos at = LimbSeat.cell(mc.player);
		return at != null && mc.level != null && seatShip >= 0
				&& com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.shipAt(mc.level, at)) == seatShip;
	}

	/** The wheel on what the crosshair is on now. */
	static void open(Minecraft mc, LocalPlayer p, int hold) {
		LimbAimHit a = aim(mc, p, seatShip);
		LimbTentacleOverlay.open(mc, LimbTentacleWheel.options(a.aim, hold), a.aim, a.hit, a.block, a.face, a.entity);
	}

	/**
	 * What the crosshair is on (the wheel; LIMB-11 the control helmet): {@link #RANGE} blocks along the look, ships' blocks
	 * too (VS clipIncludeShips) past ship {@code skipShip} (the driver's own; 0 none), and living things before the block -
	 * not the player, nor one riding the same seat.
	 */
	static LimbAimHit aim(Minecraft mc, LocalPlayer p, long skipShip) {
		boolean orbit=com.yourname.radaraddon.crew.client.CrewGunnerCam.active() || !mc.options.getCameraType().isFirstPerson();
		var cam=mc.gameRenderer.getMainCamera();
		Vec3 eye = orbit ? cam.getPosition() : p.getEyePosition(1.0F);
		Vec3 look = orbit ? Vec3.directionFromRotation(cam.getXRot(),cam.getYRot()) : p.getViewVector(1.0F);
		// End on the centre ray even when the camera sits off the player's axis.
        Vec3 delta=p.getEyePosition().subtract(eye);
        double along=delta.dot(look);
        double radius=RANGE-.5;
        double far=along+Math.sqrt(Math.max(0,radius*radius-delta.lengthSqr()+along*along));
        Vec3 end = eye.add(look.scale(Math.max(0,far)));
		BlockHitResult bh = RaycastUtilsKt.clipIncludeShips(mc.level, new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p), true,
				skipShip > 0L ? skipShip : null);
		Vec3 blockAt = bh == null || bh.getType() == HitResult.Type.MISS ? null : bh.getLocation();
		Vec3 reach = blockAt != null ? blockAt : end;
		EntityHitResult eh = ProjectileUtil.getEntityHitResult(mc.level, p, eye, reach, new AABB(eye, reach).inflate(1.0),
				x -> x instanceof LivingEntity && x.isAlive() && !x.isSpectator() && x != p && (p.getVehicle() == null || x.getVehicle() != p.getVehicle()));
		if (eh != null) {
			Vec3 onRay=eh.getEntity().getBoundingBox().clip(eye,reach).orElseGet(()->eye.add(look.scale(
                    Math.max(0,Math.min(eye.distanceTo(reach),eh.getLocation().subtract(eye).dot(look))))));
            return new LimbAimHit(LimbTentacleWheel.AIM_MOB, onRay, 0L, -1, eh.getEntity().getId());
		}
		if (blockAt != null) {
			BlockPos bp = bh.getBlockPos();
			boolean onShip = com.yourname.radaraddon.vs2.VS2ReflectionHelper.isOfficialShipyardChunk(mc.level, bp.getX() >> 4, bp.getZ() >> 4);
			return new LimbAimHit(LimbTentacleWheel.aimOf(true, bh.getDirection().getStepY(), onShip, false), blockAt, bp.asLong(), bh.getDirection().get3DDataValue(), -1);
		}
		return new LimbAimHit(LimbTentacleWheel.AIM_NONE, end, 0L, -1, -1);
	}

	/** The tentacles (client block entities: assembled, a claw on the tip) round {@code seat} in its ship's yard. */
	static List<LimbBaseBlockEntity> tentacles(ClientLevel level, BlockPos seat) {
		List<LimbBaseBlockEntity> out = new ArrayList<>();
		int cx0 = (seat.getX() - AROUND) >> 4, cx1 = (seat.getX() + AROUND) >> 4, cz0 = (seat.getZ() - AROUND) >> 4, cz1 = (seat.getZ() + AROUND) >> 4;
		for (int cx = cx0; cx <= cx1; cx++) {
			for (int cz = cz0; cz <= cz1; cz++) {
				LevelChunk c = level.getChunkSource().getChunk(cx, cz, false);
				if (c == null) {
					continue;
				}
				for (BlockEntity be : c.getBlockEntities().values()) {
					if (be instanceof LimbBaseBlockEntity b && b.tentacle() && b.getBlockPos().distManhattan(seat) <= 3 * AROUND) {
						out.add(b);
					}
				}
			}
		}
		return out;
	}
}
