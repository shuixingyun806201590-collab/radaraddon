package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.munitions.AiCombatMass;
import net.minecraft.world.entity.Entity;

public class Fireball_tanshe_explode2Procedure {
	public static void execute(Entity entity, Entity immediatesourceentity) {
		if (entity == null || immediatesourceentity == null) {
			return;
		}
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) {
			return;
		}
		if (!immediatesourceentity.level().isClientSide()) {
			immediatesourceentity.discard();
		}
		entity.setSecondsOnFire(8);
		AiCombatMass.onSustainedHeat(entity.level(), entity.getX(), entity.getY(), entity.getZ(), immediatesourceentity);
	}
}
