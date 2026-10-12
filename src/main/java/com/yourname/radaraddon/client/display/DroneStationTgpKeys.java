package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.client.EoWeapons;
import com.yourname.radaraddon.client.LaserPodFlirEffects;
import com.yourname.radaraddon.client.LaserPodTrackClient;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.network.LaserPodAimPacket;
import com.yourname.radaraddon.network.LaserPodLasePacket;
import com.yourname.radaraddon.network.LaserPodLockPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetGpsAimPacket;
import com.yourname.radaraddon.network.WingmanStrikeLockPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import com.yourname.radaraddon.wingman.DroneStationMenu;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import com.yourname.radaraddon.wingman.WingmanPodProfile;
import com.yourname.radaraddon.wingman.WingmanStripSnap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.function.IntConsumer;

/**
 * 站台 TGP 键：F/G/L/N/T/1-6。独立顶层类，禁止塞进 Screen。
 */
public final class DroneStationTgpKeys {

	private static boolean lasing;
	private static boolean flirWanted;
	private static int aimTick;

	private DroneStationTgpKeys() {}

	public static boolean lasing() {
		return lasing;
	}

	public static boolean flirWanted() {
		return flirWanted;
	}

	public static boolean flirShown() {
		return flirWanted && !ShaderPipelineCompat.packInUse();
	}

	public static boolean keyPressed(DroneStationMenu menu, int key, int pipX, int pipY, int pipW, int pipH,
									 IntConsumer selectStore) {
		if (menu == null) return false;
		BlockPos station = menu.getBlockPos();
		if (key == GLFW.GLFW_KEY_F) {
			pressF(menu, pipX, pipY, pipW, pipH);
			return true;
		}
		if (key == GLFW.GLFW_KEY_G) {
			pressG(station);
			return true;
		}
		if (key == GLFW.GLFW_KEY_L) {
			pressL(station);
			return true;
		}
		if (key == GLFW.GLFW_KEY_N) {
			pressN();
			return true;
		}
		if (key == GLFW.GLFW_KEY_T) {
			pressT(pipX, pipY, pipW, pipH);
			return true;
		}
		if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_6) {
			pressStore(menu, key - GLFW.GLFW_KEY_1, selectStore);
			return true;
		}
		return false;
	}

	public static boolean scrollSens(double delta) {
		float next = WingmanEoFeedCapture.nudgeSlewSens(delta);
		hint(String.format("灵敏度 %.2f", next));
		return true;
	}

	public static void tickAim(BlockPos station) {
		if (!lasing || station == null) return;
		aimTick++;
		if (aimTick % 2 != 0) return;
		sendAim(station);
	}

	public static void onClosed(BlockPos station) {
		if (lasing && station != null) {
			RadarAddonNetwork.sendToServer(new LaserPodLasePacket(station, false));
		}
		lasing = false;
		aimTick = 0;
		if (flirWanted) {
			flirWanted = false;
			LaserPodFlirEffects.onFlirChanged(false);
		}
		WingmanEoFeedCapture.clearStab();
	}

	private static void pressF(DroneStationMenu menu, int pipX, int pipY, int pipW, int pipH) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
		Vec3 tip = WingmanEoFeedCapture.tip();
		Vec3 dir = WingmanEoFeedCapture.pixelDir(pipX + pipW * 0.5, pipY + pipH * 0.5, pipX, pipY, pipW, pipH);
		if (tip == null || dir.lengthSqr() < 1.0e-8) {
			hint("无信号");
			return;
		}
		BlockPos station = menu.getBlockPos();
		WingmanPodProfile profile = WingmanPodProfile.byOrdinal(menu.profileOrd);
		if (profile == WingmanPodProfile.CRUISE) {
			Vec3 dest = cruiseGoto(menu, tip, dir);
			if (dest == null) {
				hint("准星内无目标");
				return;
			}
			RadarAddonNetwork.sendToServer(SetGpsAimPacket.point(station, dest));
			hint(String.format("前往 %.0f,%.0f", dest.x, dest.z));
			return;
		}
		if (profile == WingmanPodProfile.STRIKE) {
			long ship = clipShip(tip, dir);
			if (ship == 0L) {
				hint("准星内无舰");
				return;
			}
			RadarAddonNetwork.sendToServer(WingmanStrikeLockPacket.ship(station, ship));
			hint("锁舰 #" + ship);
			return;
		}
		long hit = LaserPodTrackClient.pickUnderReticle(tip, dir);
		if (hit == 0L) hit = clipShip(tip, dir);
		if (hit == 0L) {
			hint("准星内无目标");
			return;
		}
		RadarAddonNetwork.sendToServer(new LaserPodLockPacket(station, false, dir.x, dir.y, dir.z, hit));
		WingmanEoFeedCapture.armFollowLock();
		hint("锁舰 #" + hit);
	}

	private static long clipShip(Vec3 tip, Vec3 dir) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return 0L;
		long skip = 0L;
		if (mc.player != null) {
			Object own = VS2ReflectionHelper.getShipManagingPos(mc.level, mc.player.blockPosition());
			if (own != null) skip = VS2ReflectionHelper.getShipId(own);
		}
		WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, tip,
				tip.add(dir.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE)), skip);
		if (hit != null && hit.kind() == WorldShipRayKind.SHIP && hit.shipId() != 0L && hit.shipId() != skip) {
			return hit.shipId();
		}
		return 0L;
	}

	private static void pressG(BlockPos station) {
		LaserPodTrackClient.clear();
		WingmanEoFeedCapture.clearStab();
		WingmanEoFeedCapture.holdLookAsGimbal();
		RadarAddonNetwork.sendToServer(new LaserPodLockPacket(station, true, 0, 0, 0));
		hint("POINT 解锁");
	}

	private static void pressL(BlockPos station) {
		lasing = !lasing;
		if (lasing) sendAim(station);
		RadarAddonNetwork.sendToServer(new LaserPodLasePacket(station, lasing));
		hint(lasing ? "LASE ON" : "LASE OFF");
	}

	private static void pressN() {
		flirWanted = !flirWanted;
		LaserPodFlirEffects.onFlirChanged(flirWanted);
		if (flirWanted && ShaderPipelineCompat.packInUse()) {
			hint("光影下无 FLIR");
		} else {
			hint(flirWanted ? "FLIR" : "CCD");
		}
	}

	private static void pressT(int pipX, int pipY, int pipW, int pipH) {
		if (WingmanEoFeedCapture.hasStab()) {
			WingmanEoFeedCapture.clearStab();
			hint("STAB OFF");
			return;
		}
		Vec3 tip = WingmanEoFeedCapture.tip();
		Vec3 dir = WingmanEoFeedCapture.pixelDir(pipX + pipW * 0.5, pipY + pipH * 0.5, pipX, pipY, pipW, pipH);
		if (tip == null || dir.lengthSqr() < 1.0e-8) {
			hint("无信号");
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Vec3 point = tip.add(dir.scale(64.0));
		if (mc.level != null && VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) {
			WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, tip,
					tip.add(dir.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE)), 0L);
			if (hit != null && !hit.miss()) point = hit.location();
		}
		WingmanEoFeedCapture.setStab(point);
		hint("STAB ON");
	}

	private static void pressStore(DroneStationMenu menu, int slot, IntConsumer selectStore) {
		if (!WingmanPodProfile.byOrdinal(menu.profileOrd).weaponsAllowed()) {
			hint("静默禁武");
			return;
		}
		if (selectStore != null) selectStore.accept(slot);
		EoWeapons.sendSelect(menu.getBlockPos(), slot, LaserPodRackScan.FCR_MAX_SLOTS);
		hint("挂架 " + (slot + 1));
	}

	private static void sendAim(BlockPos station) {
		RadarAddonNetwork.sendToServer(new LaserPodAimPacket(station,
				WingmanEoFeedCapture.gimbalYaw(),
				WingmanEoFeedCapture.gimbalPitch(),
				WingmanEoFeedCapture.zoomMul()));
	}

	private static Vec3 cruiseGoto(DroneStationMenu menu, Vec3 tip, Vec3 dir) {
		Minecraft mc = Minecraft.getInstance();
		Vec3 hit = groundSolid(tip, dir);
		if (hit == null) {
			if (mc.level == null) return null;
			WorldShipRayHit clip = WorldShipRayClip.clip(mc.level, tip,
					tip.add(dir.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE)), 0L);
			if (clip != null && !clip.miss()) hit = clip.location();
			else hit = tip.add(dir.scale(64.0));
		}
		double y = Double.isFinite(menu.cruiseAlt) ? menu.cruiseAlt : hit.y;
		for (int i = 0; i < menu.strips.size(); i++) {
			if ((menu.selectedMask & (1 << i)) == 0) continue;
			WingmanStripSnap s = menu.strips.get(i);
			if (s != null && s.alive && !Double.isFinite(menu.cruiseAlt)) {
				y = s.alt;
				break;
			}
		}
		return new Vec3(hit.x, y, hit.z);
	}

	private static Vec3 groundSolid(Vec3 tip, Vec3 dir) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return null;
		WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, tip,
				tip.add(dir.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE)), 0L);
		if (hit != null && !hit.miss()) return hit.location();
		return null;
	}

	private static Entity pickLiving(Vec3 from, Vec3 dir) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || from == null || dir.lengthSqr() < 1.0e-8) return null;
		Vec3 d = dir.normalize();
		Vec3 to = from.add(d.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE));
		AABB box = new AABB(from, to).inflate(2.0);
		Entity best = null;
		double bestD = Double.MAX_VALUE;
		for (Entity e : mc.level.getEntities(mc.player, box, ent ->
				ent instanceof LivingEntity && ent.isAlive()
						&& !(ent instanceof LoyalWingmanEntity)
						&& ent != mc.player)) {
			var p = e.getBoundingBox().inflate(0.35).clip(from, to);
			if (p.isEmpty()) continue;
			double dist = from.distanceToSqr(p.get());
			if (dist < bestD) {
				bestD = dist;
				best = e;
			}
		}
		return best;
	}

	private static void hint(String msg) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.displayClientMessage(Component.literal("§a" + msg), true);
		}
	}
}
