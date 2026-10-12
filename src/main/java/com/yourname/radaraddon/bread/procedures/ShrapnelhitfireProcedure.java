package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.entity.Entity;

public class ShrapnelhitfireProcedure {
	public static void execute(Entity entity, Entity immediatesourceentity) {
		if (entity == null || immediatesourceentity == null)
			return;
		entity.setSecondsOnFire(10);
		if (!immediatesourceentity.level().isClientSide())
			immediatesourceentity.discard();
	}
}
