package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.particles.SimpleParticleType;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;

public class Mortar_tanshe_trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		double Vx = 0;
		double Vy = 0;
		double Vz = 0;
		immediatesourceentity.setNoGravity(true);
		immediatesourceentity.getPersistentData().putDouble("shijian", (immediatesourceentity.getPersistentData().getDouble("shijian") + 1));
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
		world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.MORTARTRAIL.get()), x, y, z, 0, 0, 0);
	}
}
