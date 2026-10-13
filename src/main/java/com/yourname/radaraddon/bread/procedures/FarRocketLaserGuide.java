package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.guidance.LaserIlluminationIndex;
import com.yourname.radaraddon.guidance.LaserIlluminationSnap;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;
import com.yourname.radaraddon.item.LaserPointerOps;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

/**
 * 激光制导远程火箭：进光斑/指示员 600m 后跟点，末段加强机动。不跑 /forceload、不搜光斑生物。
 */
public final class FarRocketLaserGuide {

	private FarRocketLaserGuide() {}

	public static void execute(LevelAccessor world, double x, double y, double z, Entity rocket) {
		if (rocket == null) {
			return;
		}
        boolean optical = com.yourname.radaraddon.eo.OpticalWeaponService.owns(rocket);
        LaserIlluminationSnap illum = optical ? null : LaserIlluminationIndex.pick(world, rocket, true);
        Vec3 opticalAim = optical ? com.yourname.radaraddon.eo.OpticalSeekerAdapter.observedAim(rocket) : null;
        Vec3 aim = optical ? opticalAim : illum == null ? null : illum.aim;
        boolean locked = aim != null;
		FarRocketOps.tickBallistic(rocket, locked);
		FarRocketOps.trailFx(world, rocket, x, y, z);
		Vec3 vel = rocket.getDeltaMovement();
		double speed = vel.length();
		if (speed < 1.0E-6) {
			FarRocketOps.consumeIfSpent(rocket);
			return;
		}
		if (locked && rocket.tickCount >= 5) {
            steerTowardLaser(rocket, vel, speed, aim);
            maybeWire(rocket, aim);
		} else if (!locked) {
			LaserSpotGuidance.clearIllum(rocket);
		}
		FarRocketOps.consumeIfSpent(rocket);
	}

	private static void steerTowardLaser(Entity rocket, Vec3 vel, double speed, Vec3 aim) {
		CompoundTag data = rocket.getPersistentData();
		Vec3 pos = rocket.position();
		Vec3 lead = aim;
		if (data.contains(LaserPointerOps.NBT_AIM_X)) {
			Vec3 last = new Vec3(
					data.getDouble(LaserPointerOps.NBT_AIM_X),
					data.getDouble(LaserPointerOps.NBT_AIM_Y),
					data.getDouble(LaserPointerOps.NBT_AIM_Z));
			Vec3 spotVel = aim.subtract(last);
			if (spotVel.lengthSqr() < 400.0) {
				double distNow = pos.distanceTo(aim);
				double eta = Math.min(distNow / speed, 40.0);
				lead = aim.add(spotVel.scale(eta));
			}
		}
		Vec3 to = lead.subtract(pos);
		double dist = to.length();
		if (dist < 1.0E-4) {
			storeAim(data, aim);
			return;
		}
		Vec3 los = to.scale(1.0 / dist);
		Vec3 velN = vel.scale(1.0 / speed);
		double cos = Mth.clamp(velN.dot(los), -1.0, 1.0);
		double angleDeg = Math.toDegrees(Math.acos(cos));
		double maxTurn = maxTurnDeg(dist);
		double t = angleDeg < 0.05 ? 1.0 : Math.min(1.0, maxTurn / angleDeg);
		Vec3 dir = velN.scale(1.0 - t).add(los.scale(t));
		double nl = dir.length();
		if (nl < 1.0E-8) {
			storeAim(data, aim);
			return;
		}
		Vec3 nv = dir.scale(speed / nl);
		data.putDouble("Vx", nv.x);
		data.putDouble("Vy", nv.y);
		data.putDouble("Vz", nv.z);
		storeAim(data, aim);
		rocket.setDeltaMovement(nv);
	}

	private static void storeAim(CompoundTag data, Vec3 aim) {
		data.putDouble(LaserPointerOps.NBT_AIM_X, aim.x);
		data.putDouble(LaserPointerOps.NBT_AIM_Y, aim.y);
		data.putDouble(LaserPointerOps.NBT_AIM_Z, aim.z);
	}

	/** 600m 内开始跟点后加强机动，80m 内几乎对准 LOS。 */
	private static double maxTurnDeg(double dist) {
		if (dist <= 80.0) {
			return 22.0;
		}
		if (dist <= 400.0) {
			return 16.0;
		}
		if (dist <= LaserPointerOps.FAR_GATE) {
			return 12.0;
		}
		return 8.0;
	}

	private static void maybeWire(Entity rocket, Vec3 aim) {
		CompoundTag data = rocket.getPersistentData();
		if (!data.getBoolean(LaserPointerOps.NBT_WIRED) || (rocket.tickCount & 7) == 0) {
			LaserSpotGuidance.applyIllum(rocket, aim);
		}
	}
}
