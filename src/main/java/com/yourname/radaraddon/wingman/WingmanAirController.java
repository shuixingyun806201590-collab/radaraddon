package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.carrier.CarrierSteer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 航点 + 协调转弯。高度/水平拆开；盘旋定坡；待命小跑道；下滑道复飞。
 */
public final class WingmanAirController {

	private static final double GPS_CARROT = 12.0;
	private static final double GPS_CAP_HORIZ = 16.0;
	private static final double RTB_CRUISE_H = 16.0;
	private static final double GLIDE_RATIO = 19.0;
	private static final float GS_HDG_GATE = 35f;
	private static final double GS_XTRACK_GATE = 10.0;
	private static final double GOAROUND_ALT = 14.0;

	private WingmanAirController() {}

	public static void tick(LoyalWingmanEntity entity) {
		if (entity == null || entity.level().isClientSide) return;
		if (entity.isCrashing()) return;
		WingmanBehaviors.tick(entity);
		if ((entity.tickCount % 20) == 0 && entity.level() instanceof net.minecraft.server.level.ServerLevel sl) {
			WingmanSensorTick.scan(sl, entity);
		}
		if (entity.landLerp > 0) {
			return;
		}
		if (!WingmanPower.canFly(entity) && entity.launchTicks <= 0) {
			entity.setContraptionMotion(entity.getDeltaMovement().add(0.0, -0.05, 0.0).scale(0.94));
			return;
		}
		if (entity.launchTicks > 0) {
			entity.launchTicks--;
			WingmanFlight.climbOut(entity, entity.getInitialYaw(), WingmanFlight.LAUNCH_PITCH, WingmanFlight.LAUNCH_BPT);
			return;
		}
		Vec3 aim = aimPoint(entity);
		double cruise = speedFor(entity);
		double turnR = turnFor(entity);
		float pitchCap = entity.getMode() == WingmanMode.RTB ? WingmanFlight.RTB_PITCH_MAX : WingmanFlight.PITCH_MAX;
		if (entity.approach == WingmanApproachPhase.GLIDE || entity.approach == WingmanApproachPhase.LAND) {
			pitchCap = WingmanFlight.RTB_PITCH_MAX;
		}
		float lead = Float.NaN;
		boolean lockOrbit = false;
		boolean loyalChase = entity.podProfile() == WingmanPodProfile.LOYAL && entity.lockShipId != 0L
				&& entity.getMode() == WingmanMode.FOLLOW;
		if (loyalChase) {
			entity.orbitOnCircle = false;
			Vec3 slot = WingmanFormation.wedgePoint(entity);
			double hx = slot.x - entity.getX();
			double hz = slot.z - entity.getZ();
			double horiz = Math.hypot(hx, hz);
			if (horiz < 5.0) {
				Vec3 fwd = entity.loyalLeadForward();
				lead = CarrierSteer.yawFromDir(fwd.x, fwd.z);
			}
		} else if (entity.getMode() == WingmanMode.FOLLOW && entity.behavior != WingmanBehaviorKind.ISR
				&& entity.behavior != WingmanBehaviorKind.SHOOTER) {
			Vec3 slot = WingmanFormation.wedgePoint(entity);
			double hx = slot.x - entity.getX();
			double hz = slot.z - entity.getZ();
			double horiz = Math.hypot(hx, hz);
			if (horiz < 5.0) {
				Vec3 fwd = entity.stationForward();
				lead = CarrierSteer.yawFromDir(fwd.x, fwd.z);
			}
		} else if (entity.getMode() == WingmanMode.ORBIT) {
			if (entity.orbitOnCircle) {
				lead = WingmanOrbit.tangentCourse(entity);
				lockOrbit = true;
			}
		}
		WingmanFlight.chase(entity, aim, cruise, turnR, pitchCap, lead, lockOrbit);
	}

	private static Vec3 aimPoint(LoyalWingmanEntity entity) {
		WingmanMode m = entity.getMode();
		if (m == WingmanMode.FOLLOW) return followPoint(entity);
		if (m == WingmanMode.ORBIT) return orbitPoint(entity);
		if (m == WingmanMode.RTB) return rtbPoint(entity);
		if (m == WingmanMode.GPS) return gpsOrIsr(entity);
		return holdRacetrack(entity);
	}

	private static Vec3 orbitPoint(LoyalWingmanEntity entity) {
		refreshLockCarrot(entity);
		Vec3 g = entity.gpsPoint();
		Vec3 c = (g != null && g.horizontalDistanceSqr() > 1.0e-4) ? g : entity.followAnchor();
		return WingmanOrbit.aim(entity, c);
	}

	private static Vec3 gpsOrIsr(LoyalWingmanEntity entity) {
		refreshLockCarrot(entity);
		if ((entity.behavior == WingmanBehaviorKind.ISR || entity.behavior == WingmanBehaviorKind.SHOOTER)
				&& entity.lockShipId != 0L) {
			if (entity.level() instanceof net.minecraft.server.level.ServerLevel sl) {
				return WingmanBehaviors.isrPoint(entity, sl);
			}
		}
		Vec3 g = entity.gpsPoint();
		if (g == null || g.lengthSqr() < 1.0e-6) return holdRacetrack(entity);
		if (Double.isFinite(entity.cruiseAlt)) {
			g = new Vec3(g.x, entity.cruiseAlt, g.z);
		}
		Vec3 here = entity.position();
		double hx = g.x - here.x;
		double hz = g.z - here.z;
		double horiz = Math.hypot(hx, hz);
		if (horiz < GPS_CAP_HORIZ && entity.behavior != WingmanBehaviorKind.ISR
				&& entity.behavior != WingmanBehaviorKind.SHOOTER) {
			entity.setMode(WingmanMode.ORBIT);
			return orbitPoint(entity);
		}
		if (horiz > 1.0e-4) {
			double s = Math.min(GPS_CARROT, horiz);
			return new Vec3(here.x + hx / horiz * s, g.y, here.z + hz / horiz * s);
		}
		return g;
	}

	private static Vec3 followPoint(LoyalWingmanEntity entity) {
		if (entity.podProfile() == WingmanPodProfile.LOYAL && entity.lockShipId != 0L) {
			Vec3 slot = WingmanFormation.wedgePoint(entity);
			Vec3 here = entity.position();
			double hx = slot.x - here.x;
			double hz = slot.z - here.z;
			double horiz = Math.hypot(hx, hz);
			double y = Mth.lerp(0.18, here.y, slot.y);
			if (horiz < 4.0) {
				return new Vec3(slot.x, y, slot.z);
			}
			double carrot = Mth.clamp(14.0 + horiz * 0.35, 14.0, 48.0);
			double s = Math.min(carrot, horiz);
			return new Vec3(here.x + hx / horiz * s, y, here.z + hz / horiz * s);
		}
		if (entity.behavior == WingmanBehaviorKind.ISR || entity.behavior == WingmanBehaviorKind.SHOOTER) {
			if (entity.level() instanceof net.minecraft.server.level.ServerLevel sl) {
				return WingmanBehaviors.isrPoint(entity, sl);
			}
		}
		return WingmanFormation.wedgePoint(entity);
	}

	public static Vec3 holdRacetrack(LoyalWingmanEntity e) {
		Vec3 c = e.holdPoint();
		Vec3 f = e.stationForward();
		if (f.horizontalDistanceSqr() < 1.0e-6) {
			f = new Vec3(0, 0, 1);
		} else {
			f = new Vec3(f.x, 0, f.z).normalize();
		}
		Vec3 right = new Vec3(-f.z, 0, f.x);
		double R = 8.0;
		double L = 10.0;
		double peri = 2.0 * L + 2.0 * Math.PI * R;
		double s = (e.tickCount * WingmanFlight.HOLD_BPT + e.slotIndex * peri * 0.25) % peri;
		if (s < 0) s += peri;
		double along;
		double lat;
		if (s < L) {
			along = -L * 0.5 + s;
			lat = R;
		} else if (s < L + Math.PI * R) {
			double a = (s - L) / R;
			along = L * 0.5 + R * Math.sin(a);
			lat = R * Math.cos(a);
		} else if (s < 2.0 * L + Math.PI * R) {
			double u = s - L - Math.PI * R;
			along = L * 0.5 - u;
			lat = -R;
		} else {
			double a = (s - 2.0 * L - Math.PI * R) / R;
			along = -L * 0.5 - R * Math.sin(a);
			lat = -R * Math.cos(a);
		}
		return c.add(f.scale(along)).add(right.scale(lat));
	}

	private static Vec3 rtbPoint(LoyalWingmanEntity entity) {
		Vec3 home = entity.homeWorld();
		Vec3 here = entity.position();
		double horiz = Math.hypot(home.x - here.x, home.z - here.z);
		Vec3 shipBpt = entity.homeLeadVelBpt();
		double shipSpd = shipBpt.horizontalDistance();
		if (shipSpd > 0.28) {
			return interceptHome(entity, home, here, horiz, shipBpt, shipSpd);
		}
		float landYaw = entity.homeLandYaw();
		Vec3 along = fromYaw(landYaw);
		double dx = here.x - home.x;
		double dz = here.z - home.z;
		double alongD = dx * along.x + dz * along.z;
		double xtrack = Math.abs(dx * along.z - dz * along.x);
		float hdgErr = Math.abs(CarrierSteer.shortestDeltaYaw(entity.yaw, landYaw));
		if (entity.approach == WingmanApproachPhase.NONE) {
			entity.approach = WingmanApproachPhase.HIGH;
		}
		if (entity.approach == WingmanApproachPhase.GOAROUND) {
			if (here.y >= home.y + GOAROUND_ALT - 0.6 && horiz > 18.0) {
				entity.approach = WingmanApproachPhase.HIGH;
			} else {
				return new Vec3(here.x + along.x * 16.0, home.y + GOAROUND_ALT, here.z + along.z * 16.0);
			}
		}
		if (entity.approach == WingmanApproachPhase.GLIDE && entity.forceLandTicks <= 0) {
			if (hdgErr > GS_HDG_GATE || xtrack > GS_XTRACK_GATE) {
				entity.approach = WingmanApproachPhase.GOAROUND;
				entity.landLerp = 0;
				WingmanOrbit.invalidate(entity);
				String why = hdgErr > GS_HDG_GATE ? "航向偏差" : "横向偏差";
				entity.tellCrew("§e复飞原因：" + why);
				return new Vec3(here.x + along.x * 16.0, home.y + GOAROUND_ALT, here.z + along.z * 16.0);
			}
		}
		if (entity.approach == WingmanApproachPhase.HIGH || (horiz > 28.0
				&& entity.approach != WingmanApproachPhase.GLIDE
				&& entity.approach != WingmanApproachPhase.LAND
				&& entity.approach != WingmanApproachPhase.GOAROUND)) {
			entity.approach = WingmanApproachPhase.HIGH;
			if (horiz < 36.0 && hdgErr < 40f) {
				entity.approach = WingmanApproachPhase.ALIGN;
			}
			return home.add(along.scale(-22.0)).add(0.0, RTB_CRUISE_H, 0.0);
		}
		if (entity.approach == WingmanApproachPhase.ALIGN) {
			double alignX = home.x - along.x * 14.0;
			double alignZ = home.z - along.z * 14.0;
			double ah = Math.hypot(here.x - alignX, here.z - alignZ);
			if (ah < 8.0 && hdgErr < 28f && xtrack < 8.0) {
				entity.approach = WingmanApproachPhase.GLIDE;
			}
			double remain = Math.hypot(alignX - home.x, alignZ - home.z);
			double y = home.y + remain / GLIDE_RATIO + 2.0;
			return new Vec3(alignX, y, alignZ);
		}
		if (entity.approach == WingmanApproachPhase.GLIDE || entity.approach == WingmanApproachPhase.LAND) {
			if (horiz < 6.0 && (here.y - home.y) < 5.0) {
				entity.approach = WingmanApproachPhase.LAND;
				return home;
			}
			double back = Math.max(0.8, -alongD);
			double y = home.y + Math.max(0.35, back / GLIDE_RATIO);
			return home.add(along.scale(-Math.max(0.6, back - 2.5))).add(0.0, y - home.y, 0.0);
		}
		if (horiz > 8.0) {
			return home.add(0.0, RTB_CRUISE_H, 0.0);
		}
		return home.add(0.0, 0.45, 0.0);
	}

	/** 母机太快时不再走固定下滑道，改拦截点 + 略快于母机追上。 */
	private static Vec3 interceptHome(LoyalWingmanEntity entity, Vec3 home, Vec3 here,
									  double horiz, Vec3 shipBpt, double shipSpd) {
		Vec3 along = entity.stationForward();
		if (along.horizontalDistanceSqr() < 1.0e-6) {
			along = new Vec3(0, 0, 1);
		} else {
			along = new Vec3(along.x, 0, along.z).normalize();
		}
		double catchRate = Math.max(0.12, shipSpd * 0.16 + 0.10);
		double ticks = horiz / catchRate;
		Vec3 pred = home.add(shipBpt.scale(Mth.clamp(ticks, 0.0, 80.0)));
		if (horiz > 18.0) {
			entity.approach = WingmanApproachPhase.HIGH;
			return pred.add(along.scale(-14.0)).add(0.0, RTB_CRUISE_H, 0.0);
		}
		if (horiz > 8.0) {
			entity.approach = WingmanApproachPhase.GLIDE;
			return pred.add(along.scale(-6.0)).add(0.0, 3.2, 0.0);
		}
		entity.approach = WingmanApproachPhase.LAND;
		return pred.add(0.0, 0.55, 0.0);
	}

	private static double speedFor(LoyalWingmanEntity e) {
		WingmanMode mode = e.getMode();
		double base;
		if (mode == WingmanMode.ORBIT) {
			base = WingmanFlight.ORBIT_BPT;
		} else if (mode == WingmanMode.RTB) {
			base = (e.approach == WingmanApproachPhase.GLIDE || e.approach == WingmanApproachPhase.LAND)
					? WingmanFlight.APPROACH_BPT : WingmanFlight.RTB_BPT;
		} else if (mode == WingmanMode.HOLD) {
			base = WingmanFlight.HOLD_BPT;
		} else {
			base = WingmanFlight.CRUISE_BPT;
		}
		if (e.getMode() == WingmanMode.HOLD) {
			return base;
		}
		if (e.getMode() == WingmanMode.RTB) {
			Vec3 home = e.homeWorld();
			double horiz = Math.hypot(home.x - e.getX(), home.z - e.getZ());
			double shipBpt = e.homeLeadVelBpt().horizontalDistance();
			if (shipBpt > 0.06) {
				double catchUp = shipBpt * 1.16 + 0.10;
				if (horiz > 16.0 || e.approach == WingmanApproachPhase.HIGH
						|| e.approach == WingmanApproachPhase.ALIGN
						|| e.approach == WingmanApproachPhase.GOAROUND) {
					return catchUp;
				}
				return Mth.lerp((float) Mth.clamp((horiz - 5.0) / 11.0, 0.0, 1.0), shipBpt, catchUp);
			}
			return base;
		}
		if (e.getMode() == WingmanMode.GPS && e.lockShipId != 0L) {
			Vec3 g = e.gpsPoint();
			double hx = g == null ? 0.0 : g.x - e.getX();
			double hz = g == null ? 0.0 : g.z - e.getZ();
			double horiz = Math.hypot(hx, hz);
			double shipBpt = e.loyalLeadVelBpt().horizontalDistance();
			if (shipBpt > 0.06) {
				double catchUp = shipBpt * 1.16 + 0.10;
				if (horiz > 16.0) return catchUp;
				return Mth.lerp((float) Mth.clamp((horiz - 5.0) / 11.0, 0.0, 1.0), shipBpt, catchUp);
			}
		}
		if (e.podProfile() == WingmanPodProfile.LOYAL && e.lockShipId != 0L) {
			Vec3 slot = WingmanFormation.wedgePoint(e);
			double horiz = Math.hypot(slot.x - e.getX(), slot.z - e.getZ());
			double shipBpt = e.loyalLeadVelBpt().horizontalDistance();
			if (horiz > 40.0) {
				return Mth.clamp(Math.max(WingmanFlight.CRUISE_BPT, shipBpt * 1.20), 0.55, 1.10);
			}
			return Mth.clamp(Math.max(0.32, shipBpt), 0.32, 1.10);
		}
		return base * e.podProfile().speedMul;
	}

	private static double turnFor(LoyalWingmanEntity e) {
		if (e.podProfile() == WingmanPodProfile.LOYAL && e.lockShipId != 0L
				&& e.getMode() == WingmanMode.FOLLOW) {
			return 22.0;
		}
		if (e.orbitOnCircle) {
			return Math.max(8.0, e.orbitRadius);
		}
		if (e.getMode() == WingmanMode.RTB) {
			return WingmanFlight.TURN_R_LAND;
		}
		if (e.getMode() == WingmanMode.HOLD) {
			return WingmanFlight.TURN_R_HOLD;
		}
		if (e.getMode() == WingmanMode.ORBIT) {
			return WingmanFlight.TURN_R_ORBIT;
		}
		if (e.podProfile() == WingmanPodProfile.STRIKE) {
			return e.podProfile().turnR;
		}
		if (e.podProfile() == WingmanPodProfile.CRUISE) {
			return e.podProfile().turnR;
		}
		if (e.podProfile() == WingmanPodProfile.LOYAL && e.lockShipId != 0L) {
			return 22.0;
		}
		return WingmanFlight.TURN_R_CRUISE;
	}

	/** 锁舰后 GPS/盘旋圆心跟着船体走。忠诚跟随仍用楔形，不改 lastLeadWorld。 */
	private static void refreshLockCarrot(LoyalWingmanEntity entity) {
		if (entity == null || entity.lockShipId == 0L) {
			if (entity != null && entity.lockEntityId != 0 && entity.level() instanceof net.minecraft.server.level.ServerLevel sl) {
				var e = sl.getEntity(entity.lockEntityId);
				if (e != null) {
					entity.setGps(new Vec3(e.getX(), entity.cruiseAltOr(e.getY() + 8.0), e.getZ()));
				}
			}
			return;
		}
		if (entity.podProfile() == WingmanPodProfile.LOYAL && entity.getMode() == WingmanMode.FOLLOW) {
			return;
		}
		if (entity.getMode() != WingmanMode.GPS && entity.getMode() != WingmanMode.ORBIT) {
			return;
		}
		if (entity.level() != null && entity.level().getGameTime() - entity.lastStickGameTime <= 40) {
			return;
		}
		if (!(entity.level() instanceof net.minecraft.server.level.ServerLevel sl)) return;
		Vec3 pos = WingmanSensorTick.navigationPosition(sl, entity, entity.lockShipId);
		if (pos == null) return;
		entity.setGps(new Vec3(pos.x, entity.cruiseAltOr(pos.y + 16.0), pos.z));
	}

	private static Vec3 fromYaw(float yawDeg) {
		float yaw = yawDeg * ((float) Math.PI / 180f);
		return new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
	}
}
