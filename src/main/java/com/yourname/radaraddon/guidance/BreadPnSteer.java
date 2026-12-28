package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.MissileDynamics;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.flight.FlightPublisher;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 面包导弹的比例导引入口。上一拍目标速度记在弹的 NBT 里，不用内部类。
 */
public final class BreadPnSteer {

	private static final String PREV_X = "radaraddon_pn_pvx";
	private static final String PREV_Y = "radaraddon_pn_pvy";
	private static final String PREV_Z = "radaraddon_pn_pvz";
	private static final String PREV_OK = "radaraddon_pn_ok";

	private BreadPnSteer() {}

	public static void toward(Entity missile, Vec3 aim, boolean terminal, double speedCap, boolean flattenHoriz) {
		toward(missile, aim, terminal, speedCap, flattenHoriz, 0.0);
	}

	public static void toward(Entity missile, Vec3 aim, boolean terminal, double speedCap,
			boolean flattenHoriz, double climb) {
		toward(missile, aim, terminal, speedCap, flattenHoriz, climb, false);
	}

	static void toward(Entity missile, Vec3 aim, boolean terminal, double speedCap,
			boolean flattenHoriz, double climb, boolean laser) {
		if (missile == null || aim == null) return;
		Vec3 pos = MunitionKinematics.worldPos(missile);
		CompoundTag tag = missile.getPersistentData();
		Vec3 truth = tag.contains("target_x")
				? new Vec3(tag.getDouble("target_x"), tag.getDouble("target_y"), tag.getDouble("target_z"))
				: aim;
		long targetId = tag.getLong("target_ship");
		if (targetId == 0L) targetId = tag.getLong("ai_target_ship");
		double horiz = Math.hypot(truth.x - pos.x, truth.z - pos.z);
		com.yourname.radaraddon.MissileFlightProfile profile = MissileFlightProfiles.forEntity(missile);
		boolean shaping = AgmSeaSkim.cruise(missile, horiz) || (profile.topAttack() && horiz > 90.0);
		if (SurfacePassGate.suppress(missile, truth, Vec3.ZERO, shaping, targetId)) {
			FlightPublisher.hold(missile);
			return;
		}
		Vec3 dir = command(missile, aim, flattenHoriz, climb);
		if (laser) dir = LaserSpotGuidance.laserCommand(missile, aim, dir);
		if (dir.lengthSqr() < 1.0e-8) return;
		double dist = pos.distanceTo(aim);
		FlightPublisher.steer(missile, dir, profile, terminal, dist, speedCap);
	}

	public static Vec3 command(Entity missile, Vec3 aim, boolean flattenHoriz, double climb) {
		Vec3 pos = MunitionKinematics.worldPos(missile);
		Vec3 vel = missile.getDeltaMovement();
		if (vel == null) vel = Vec3.ZERO;
		CompoundTag tag = missile.getPersistentData();
		long shipId = tag.getLong("target_ship");
		if (shipId == 0L) shipId = tag.getLong("ai_target_ship");
		Vec3 targetVel = Vec3.ZERO;
		boolean moving = false;
		if (shipId > 0L && missile.level() instanceof ServerLevel level) {
			Object ship = com.yourname.radaraddon.vs2.VsPhysics.loadedShipById(level, shipId);
			Vec3 ptVel = ship == null ? null : com.yourname.radaraddon.vs2.VsPhysics.pointVelocity(ship, aim);
			if (ptVel != null) {
				targetVel = ptVel;
				moving = targetVel.lengthSqr() > 1.0e-6;
			} else {
				var cached = VsShipCache.get(level, shipId);
				if (cached.isPresent() && cached.get().vel() != null) {
					targetVel = cached.get().vel();
					moving = targetVel.lengthSqr() > 1.0e-6;
				}
			}
		}
		Vec3 prev = null;
		if (tag.getBoolean(PREV_OK)) {
			prev = new Vec3(tag.getDouble(PREV_X), tag.getDouble(PREV_Y), tag.getDouble(PREV_Z));
		}
		tag.putDouble(PREV_X, targetVel.x);
		tag.putDouble(PREV_Y, targetVel.y);
		tag.putDouble(PREV_Z, targetVel.z);
		tag.putBoolean(PREV_OK, true);
		ProportionalNavCmd cmd = ProportionalNav.compute(pos, vel, aim, targetVel, prev, moving && prev != null, null, 0.10);
		double gMax = MissileDynamics.availableG(missile, MissileFlightProfiles.forEntity(missile),
				vel.length(), false, SeekerGLimit.isAi(missile));
		cmd = SeekerGLimit.clamp(cmd, vel, gMax);
		Vec3 dir = cmd.desiredDir() == null ? aim.subtract(pos) : cmd.desiredDir();
		if (flattenHoriz) {
			Vec3 losH = new Vec3(aim.x - pos.x, 0.0, aim.z - pos.z);
			Vec3 velH = new Vec3(vel.x, 0.0, vel.z);
			// Pitch-over from a vertical climb (user 10-21: VLS GPS shots turned onto a wrong heading): PN of a
			// near-vertical velocity coasts or barely bends it, and flattening that leaves the launch drift, not
			// the bearing to the aim. Only a real horizontal course toward the aim keeps the PN heading.
			boolean pitchOver = cmd.closingMps() < 0.5 || velH.lengthSqr() < 0.25 * vel.lengthSqr()
					|| velH.dot(losH) <= 0.0;
			dir = pitchOver ? losH : new Vec3(dir.x, 0.0, dir.z);
			if (dir.lengthSqr() < 1.0e-8) {
				dir = losH;
			}
		}
		if (climb != 0.0) {
			dir = new Vec3(dir.x, dir.y + climb, dir.z);
		}
		if (dir.lengthSqr() < 1.0e-8) return Vec3.ZERO;
		return dir.normalize();
	}
}
