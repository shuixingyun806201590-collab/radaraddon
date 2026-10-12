package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.carrier.CarrierOrbitTransfer;
import com.yourname.radaraddon.carrier.CarrierSteer;
import net.minecraft.world.phys.Vec3;

/**
 * 切线入盘。入圆后定坡圆周，不再追切点前胡萝卜。
 */
public final class WingmanOrbit {

	public static final double RADIUS = 28.0;
	public static final double HEIGHT = 12.0;
	public static final double ISR_RADIUS = 40.0;
	public static final double ISR_HEIGHT = 14.0;
	public static final boolean CCW = true;

	private WingmanOrbit() {}

	public static Vec3 aim(LoyalWingmanEntity e, Vec3 center) {
		double h = HEIGHT + (e != null ? e.slotIndex * 2.0 : 0.0);
		return aim(e, center, RADIUS, h);
	}

	public static Vec3 aim(LoyalWingmanEntity e, Vec3 center, double radius, double height) {
		if (e == null) return Vec3.ZERO;
		double r = Math.max(6.0, radius);
		Vec3 c0 = center == null ? e.position() : center;
		Vec3 c = new Vec3(c0.x, c0.y + height, c0.z);
		if (e.orbitPlanValid && Math.hypot(c.x - e.orbitCx, c.z - e.orbitCz) > 8.0) {
			e.orbitPlanValid = false;
			e.orbitOnCircle = false;
		}
		e.orbitRadius = r;
		e.orbitHeight = height;
		e.orbitCx = c.x;
		e.orbitCy = c.y;
		e.orbitCz = c.z;
		Vec3 here = e.position();
		double dx = here.x - c.x;
		double dz = here.z - c.z;
		double dist = Math.hypot(dx, dz);
		if (!e.orbitPlanValid) {
			CarrierOrbitTransfer.Plan plan = CarrierOrbitTransfer.entryOnly(
					c.x, c.z, r, here.x, here.z, e.course, CCW);
			if (plan != null && plan.valid) {
				e.orbitPhase = plan.entryPhase + e.slotIndex * (float) (Math.PI * 0.5);
			} else {
				e.orbitPhase = (float) Math.atan2(dz, dx) + e.slotIndex * (float) (Math.PI * 0.5);
			}
			e.orbitEntryX = c.x + Math.cos(e.orbitPhase) * r;
			e.orbitEntryZ = c.z + Math.sin(e.orbitPhase) * r;
			e.orbitPlanValid = true;
		}
		double entryDist = Math.hypot(here.x - e.orbitEntryX, here.z - e.orbitEntryZ);
		boolean onCircle = Math.abs(dist - r) < 4.5;
		if (!onCircle && entryDist > 3.5) {
			e.orbitOnCircle = false;
			return new Vec3(e.orbitEntryX, c.y, e.orbitEntryZ);
		}
		e.orbitOnCircle = true;
		double omega = Math.max(0.012, e.getDeltaMovement().horizontalDistance() / Math.max(8.0, r));
		e.orbitPhase += (float) (CCW ? omega : -omega);
		double px = c.x + Math.cos(e.orbitPhase) * r;
		double pz = c.z + Math.sin(e.orbitPhase) * r;
		e.orbitEntryX = px;
		e.orbitEntryZ = pz;
		return new Vec3(px, c.y, pz);
	}

	public static void invalidate(LoyalWingmanEntity e) {
		if (e != null) {
			e.orbitPlanValid = false;
			e.orbitOnCircle = false;
		}
	}

	public static float tangentCourse(LoyalWingmanEntity e) {
		if (e == null) return 0f;
		double psi = e.orbitPhase;
		double tx = CCW ? -Math.sin(psi) : Math.sin(psi);
		double tz = CCW ? Math.cos(psi) : -Math.cos(psi);
		return CarrierSteer.yawFromDir(tx, tz);
	}

	public static float tangentCourse(LoyalWingmanEntity e, Vec3 center) {
		return tangentCourse(e);
	}
}
