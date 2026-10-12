package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.entity.Entity;

public class TargetpointerlockedworkProcedure {
	public static void execute(Entity entity) {
		if (entity == null)
			return;
		entity.getPersistentData().putString("channel", "");
	}
}
