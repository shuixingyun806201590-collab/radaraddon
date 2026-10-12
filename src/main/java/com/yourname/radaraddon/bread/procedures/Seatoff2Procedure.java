package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

public class Seatoff2Procedure {
	public static void execute(Entity entity) {
		if (entity == null)
			return;
		if (entity.isVehicle()) {
			entity.getPersistentData().putDouble("shijian", 0);
			return;
		}
		double max = 3;
		AABB box = entity.getBoundingBox().inflate(3.0);
		if (!entity.level().getEntitiesOfClass(Player.class, box, Player::isAlive).isEmpty()) {
			// 出膛/爆炸把人短暂打离座位时，给 2 秒再坐回去，避免座位被删导致卡死
			max = 40;
		}
		entity.getPersistentData().putDouble("shijian", (entity.getPersistentData().getDouble("shijian") + 1));
		if (entity.getPersistentData().getDouble("shijian") >= max) {
			if (!entity.level().isClientSide())
				entity.discard();
		}
	}
}
