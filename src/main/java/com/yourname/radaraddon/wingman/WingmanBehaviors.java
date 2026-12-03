package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * 人在回路任务：前出切线 CAP / 射手 WEZ / Bingo。不自动开火。
 */
public final class WingmanBehaviors {

	public static final double ISR_STANDOFF = 56.0;
	public static final int FIRE_ASK_TTL = 200;
	public static final double WEZ_MIN = 18.0;
	public static final double WEZ_MAX = 560.0;
	public static final float WEZ_CONE = 55f;

	private WingmanBehaviors() {}

	public static void tick(LoyalWingmanEntity e) {
		if (e == null || !(e.level() instanceof ServerLevel sl)) return;
		syncFromMode(e);
		if (storesEmpty(e) && e.getMode() != WingmanMode.RTB && e.getMode() != WingmanMode.HOLD) {
			e.setBehavior(WingmanBehaviorKind.BINGO);
			e.setMode(WingmanMode.RTB);
			e.fireAsk = false;
			return;
		}
		if (e.behavior == WingmanBehaviorKind.SHOOTER) {
			tickShooter(e, sl);
		}
		if (e.fireAsk && e.fireAskTicks > 0) {
			e.fireAskTicks--;
			if (e.fireAskTicks <= 0) {
				e.fireAsk = false;
				notifyNear(sl, e, "§e射手窗口关闭");
			}
		}
	}

	public static void syncFromMode(LoyalWingmanEntity e) {
		if (e == null) return;
		if (e.podProfile() == WingmanPodProfile.LOYAL && e.lockShipId != 0L
				&& e.getMode() == WingmanMode.FOLLOW) {
			e.behavior = WingmanBehaviorKind.ESCORT;
			return;
		}
		if (e.behavior == WingmanBehaviorKind.EVAC || e.behavior == WingmanBehaviorKind.BINGO
				|| e.behavior == WingmanBehaviorKind.ISR || e.behavior == WingmanBehaviorKind.SHOOTER) {
			return;
		}
		WingmanMode mode = e.getMode();
		if (mode == WingmanMode.FOLLOW) {
			e.behavior = WingmanBehaviorKind.ESCORT;
		} else if (mode == WingmanMode.ORBIT) {
			e.behavior = WingmanBehaviorKind.CAP;
		} else {
			e.behavior = WingmanBehaviorKind.NONE;
		}
	}

	public static Vec3 isrPoint(LoyalWingmanEntity e, ServerLevel sl) {
		long lock = e.lockShipId;
		Vec3 home = e.followAnchor();
		if (lock == 0L) {
			Vec3 c = home.add(e.stationForward().scale(ISR_STANDOFF));
			return WingmanOrbit.aim(e, c, 8.0, WingmanOrbit.ISR_HEIGHT + e.slotIndex * 2.0);
		}
		Vec3 tgt = WingmanSensorTick.navigationPosition(sl, e, lock);
		if (tgt == null) {
			if (e.reacqTicks > 80) {
				e.setBehavior(WingmanBehaviorKind.ESCORT);
				e.setMode(WingmanMode.FOLLOW);
			} else {
				e.reacqTicks++;
			}
			return WingmanAirController.holdRacetrack(e);
		}
		e.reacqTicks = 0;
		if (e.orbitLockId != lock) {
			WingmanOrbit.invalidate(e);
			e.orbitLockId = lock;
		}
		return WingmanOrbit.aim(e, tgt, WingmanOrbit.ISR_RADIUS,
				WingmanOrbit.ISR_HEIGHT + e.slotIndex * 2.0);
	}

	private static void tickShooter(LoyalWingmanEntity e, ServerLevel sl) {
		if (e.lockShipId == 0L) return;
		if (e.fireAsk) return;
		if (!hasReadyStore(e)) return;
		if (!inWez(e, sl)) return;
		e.fireAsk = true;
		e.fireAskTicks = FIRE_ASK_TTL;
		if (sl.getBlockEntity(e.stationBlock()) instanceof DroneStationBlockEntity be) {
			be.setFireAsk(true);
		}
	}

	private static boolean inWez(LoyalWingmanEntity e, ServerLevel sl) {
		var observation = WingmanSensorTick.observation(e, e.lockShipId);
		if (observation == null || observation.friend) return false;
		LaserPodRackScan.Slot ready = firstReady(e);
		if (ready != null && WingmanOps.radarSeekerKind(ready.kind())
				&& WingmanSensorTick.stableObservation(e, e.lockShipId) == null) return false;
		Vec3 tgt = new Vec3(observation.x, observation.y, observation.z);
		Vec3 here = e.position();
		Vec3 to = tgt.subtract(here);
		double dist = to.length();
		if (dist < WEZ_MIN || dist > WEZ_MAX) return false;
		Vec3 nose = WingmanFlight.fromYawPitch(e.yaw, e.pitch);
		double den = Math.max(1.0e-6, dist);
		double cos = nose.dot(to) / den;
		double ang = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, cos))));
		return ang <= WEZ_CONE;
	}

	private static void notifyNear(ServerLevel sl, LoyalWingmanEntity e, String msg) {
		if (sl == null || e == null || msg == null) return;
		net.minecraft.core.BlockPos st = e.stationBlock();
		Vec3 at = e.position();
		if (st != null && !st.equals(net.minecraft.core.BlockPos.ZERO)) {
			Vec3 w = VsShipCache.getBlockWorldPos(sl, st);
			if (w != null) at = w;
		}
		Vec3 origin = at;
		for (ServerPlayer p : sl.players()) {
			if (p.distanceToSqr(origin.x, origin.y, origin.z) < 48.0 * 48.0) {
				p.displayClientMessage(Component.literal(msg), true);
			}
		}
	}

	public static boolean hasReadyStore(LoyalWingmanEntity e) {
		List<LaserPodRackScan.Slot> slots = new ArrayList<>();
		ContraptionRackAccess.collectOn(e, slots);
		for (LaserPodRackScan.Slot s : slots) {
			if (s != null && s.loaded() && s.count() > 0 && s.kind() != 21) return true;
		}
		return false;
	}

	public static int storeCount(LoyalWingmanEntity e) {
		List<LaserPodRackScan.Slot> slots = new ArrayList<>();
		ContraptionRackAccess.collectOn(e, slots);
		int n = 0;
		for (LaserPodRackScan.Slot s : slots) {
			if (s != null && s.loaded() && s.count() > 0 && s.kind() != 21) n += s.count();
		}
		return n;
	}

	public static boolean hasBombStore(LoyalWingmanEntity e) {
		List<LaserPodRackScan.Slot> slots = new ArrayList<>();
		ContraptionRackAccess.collectOn(e, slots);
		for (LaserPodRackScan.Slot s : slots) {
			if (s != null && s.loaded() && s.count() > 0 && LaserPodRackScan.isBombKind(s.kind())) {
				return true;
			}
		}
		return false;
	}

	public static boolean storesEmpty(LoyalWingmanEntity e) {
		List<LaserPodRackScan.Slot> slots = new ArrayList<>();
		ContraptionRackAccess.collectOn(e, slots);
		if (slots.isEmpty()) return false;
		for (LaserPodRackScan.Slot s : slots) {
			if (s != null && s.loaded() && s.count() > 0 && s.kind() != 21) return false;
		}
		return true;
	}

	public static LaserPodRackScan.Slot firstReady(LoyalWingmanEntity e) {
		List<LaserPodRackScan.Slot> slots = new ArrayList<>();
		ContraptionRackAccess.collectOn(e, slots);
		for (LaserPodRackScan.Slot s : slots) {
			if (s != null && s.loaded() && s.count() > 0 && s.kind() != 21) return s;
		}
		return null;
	}
}
