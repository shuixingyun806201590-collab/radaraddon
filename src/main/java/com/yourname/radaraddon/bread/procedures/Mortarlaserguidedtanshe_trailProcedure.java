package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import net.minecraft.core.particles.SimpleParticleType;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.entity.Laserpoint4Entity;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;

import java.util.List;
import java.util.Comparator;

public class Mortarlaserguidedtanshe_trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		double velocity = 0;
		double dis_x = 0;
		double angle = 0;
		double dis_y = 0;
		double dis_z = 0;
		double dis = 0;
		double Vx = 0;
		double Vy = 0;
		double Vz = 0;
		world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.MORTARTRAIL.get()), x, y, z, 0, 0, 0);
		immediatesourceentity.getPersistentData().putDouble("shijian", (immediatesourceentity.getPersistentData().getDouble("shijian") + 1));
		immediatesourceentity.setNoGravity(true);
		if (immediatesourceentity.getPersistentData().getDouble("shijian") == 1) {
			immediatesourceentity.getPersistentData().putDouble("Vx", (immediatesourceentity.getDeltaMovement().x()));
			immediatesourceentity.getPersistentData().putDouble("Vy", (immediatesourceentity.getDeltaMovement().y()));
			immediatesourceentity.getPersistentData().putDouble("Vz", (immediatesourceentity.getDeltaMovement().z()));
		}
		if (immediatesourceentity.getPersistentData().getDouble("shijian") > 1) {
			immediatesourceentity.getPersistentData().putDouble("Vy", (immediatesourceentity.getPersistentData().getDouble("Vy") - 0.05));
		}
		Vx = immediatesourceentity.getPersistentData().getDouble("Vx");
		Vy = immediatesourceentity.getPersistentData().getDouble("Vy");
		Vz = immediatesourceentity.getPersistentData().getDouble("Vz");
		com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity, new Vec3(Vx, Vy, Vz));
		Vec3 laser = LaserSpotGuidance.resolveLaserPoint(world, immediatesourceentity);
		if (laser != null) {
			steerMortar(immediatesourceentity, laser.x, laser.y, laser.z);
			return;
		}
		if (!world.getEntitiesOfClass(Laserpoint4Entity.class, AABB.ofSize(new Vec3(x, y, z), 300, 300, 300), e -> true).isEmpty()) {
			{
				final Vec3 _center = new Vec3(x, y, z);
				List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(300 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
				for (Entity entityiterator : _entfound) {
					if (entityiterator instanceof Laserpoint4Entity) {
						steerMortar(immediatesourceentity, entityiterator.getX(), entityiterator.getY(), entityiterator.getZ());
						break;
					}
				}
			}
		}
	}

	private static void steerMortar(Entity mortar, double tx, double ty, double tz) {
		if (mortar == null) return;
		double Vx = mortar.getPersistentData().getDouble("Vx");
		double Vy = mortar.getPersistentData().getDouble("Vy");
		double Vz = mortar.getPersistentData().getDouble("Vz");
		double velocity = Math.sqrt(Vx * Vx + Vy * Vy + Vz * Vz);
		if (velocity < 1.0e-4) return;
		double dis_x = tx - mortar.getX();
		double dis_y = ty - mortar.getY();
		double dis_z = tz - mortar.getZ();
		double dis = Math.sqrt(dis_x * dis_x + dis_y * dis_y + dis_z * dis_z);
		if (dis < 1.0e-4) return;
		double angle = Math.toDegrees(Math.acos(Mth.clamp(
				(dis_x * mortar.getDeltaMovement().x() + dis_y * mortar.getDeltaMovement().y() + dis_z * mortar.getDeltaMovement().z())
						/ (dis * velocity), -1.0, 1.0)));
		if (angle < 1.0e-3) angle = 1.0e-3;
		double k = Math.min(1800 / angle, 10);
		mortar.getPersistentData().putDouble("Vx", Vx + (velocity * (dis_x / dis) - Vx) / k);
		mortar.getPersistentData().putDouble("Vy", Vy + (velocity * (dis_y / dis) - Vy) / k);
		mortar.getPersistentData().putDouble("Vz", Vz + (velocity * (dis_z / dis) - Vz) / k);
		com.yourname.radaraddon.munition.ServerVel.set(mortar, new Vec3(
				mortar.getPersistentData().getDouble("Vx"),
				mortar.getPersistentData().getDouble("Vy"),
				mortar.getPersistentData().getDouble("Vz")));
	}
}
