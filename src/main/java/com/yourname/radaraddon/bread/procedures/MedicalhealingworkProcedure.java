package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;

public class MedicalhealingworkProcedure {
	public static void execute(Entity entity) {
		if (entity == null)
			return;
		entity.getPersistentData().putDouble("\u6CBB\u7597", (entity.getPersistentData().getDouble("\u6CBB\u7597") + 1));
		if (entity.getPersistentData().getDouble("\u6CBB\u7597") == 20) {
			entity.getPersistentData().putDouble("\u6CBB\u7597", 0);
			if (entity instanceof LivingEntity _entity)
				_entity.setHealth((float) ((entity instanceof LivingEntity _livEnt ? _livEnt.getHealth() : -1) + 2));
		}
	}
}
