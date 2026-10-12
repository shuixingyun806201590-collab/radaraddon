package com.yourname.radaraddon.wingman;

import net.minecraft.world.phys.Vec3;

/**
 * DCS / Ghost Bat 楔形槽：后距 + 侧距 + 高度。尺度缩到方块。
 */
public final class WingmanFormation {

	public static final int MAX_SLOTS = 4;
	public static final double BACK = 14.0;
	public static final double SIDE = 8.0;
	public static final double UP = 10.0;

	private WingmanFormation() {}

	public static Vec3 slotOffset(Vec3 forward, int slot) {
		Vec3 f = forward == null || forward.horizontalDistanceSqr() < 1.0e-6
				? new Vec3(0, 0, 1) : new Vec3(forward.x, 0, forward.z).normalize();
		Vec3 right = new Vec3(-f.z, 0, f.x);
		int i = Math.floorMod(slot, MAX_SLOTS);
		double back = BACK + (i >= 2 ? 8.0 : 0.0);
		double side = SIDE + (i >= 2 ? 6.0 : 0.0);
		double sign = (i % 2 == 0) ? -1.0 : 1.0;
		double up = UP + (i * 2.0);
		return f.scale(-back).add(right.scale(sign * side)).add(0.0, up, 0.0);
	}

	public static Vec3 wedgePoint(LoyalWingmanEntity e) {
		if (e == null) return Vec3.ZERO;
		if (e.podProfile() == WingmanPodProfile.LOYAL && e.lockShipId != 0L) {
			return shipWedgePoint(e);
		}
		return e.followAnchor().add(slotOffset(e.stationForward(), e.slotIndex));
	}

	public static Vec3 shipWedgePoint(LoyalWingmanEntity e) {
		if (e == null) return Vec3.ZERO;
		Vec3 anchor = e.followAnchor();
		Vec3 fwd = e.loyalLeadForward();
		Vec3 vel = e.loyalLeadVelBpt();
		int slot = e.slotIndex;
		Vec3 off = slotOffset(fwd, slot);
		return anchor.add(off).add(vel.scale(8.0));
	}

	public static void assignLoyalSlots(net.minecraft.server.level.ServerLevel sl, net.minecraft.core.BlockPos station, long shipId) {
		if (sl == null || station == null || shipId == 0L) return;
		java.util.List<LoyalWingmanEntity> pack = new java.util.ArrayList<>();
		for (LoyalWingmanEntity w : DroneStationIndex.findAll(sl, station)) {
			if (w == null || !w.isAlive()) continue;
			if (w.podProfile() != WingmanPodProfile.LOYAL) continue;
			if (w.lockShipId != shipId) continue;
			pack.add(w);
		}
		pack.sort(java.util.Comparator.comparing(e -> e.getUUID()));
		for (int i = 0; i < pack.size(); i++) {
			pack.get(i).slotIndex = i;
		}
	}
}
