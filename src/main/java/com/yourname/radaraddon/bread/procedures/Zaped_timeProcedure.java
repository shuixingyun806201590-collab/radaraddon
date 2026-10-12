package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;

public class Zaped_timeProcedure {
	public static void execute(Entity entity) {
		if (entity == null)
			return;
		entity.setSprinting(false);
		entity.setDeltaMovement(new Vec3((entity.getDeltaMovement().x() * 0.8), (entity.getDeltaMovement().y()), (entity.getDeltaMovement().z() * 0.8)));
	}
}
