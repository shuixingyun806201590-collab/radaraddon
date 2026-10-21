package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;

public class HighresistancebombtrailProcedure {
	public static void execute(Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		double angle = 0;
		double velocity = 0;
		double anglex = 0;
		double angley = 0;
		double anglez = 0;
		com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity, new Vec3(
				immediatesourceentity.getDeltaMovement().x() * 0.95,
				immediatesourceentity.getDeltaMovement().y(),
				immediatesourceentity.getDeltaMovement().z() * 0.95));
	}
}
