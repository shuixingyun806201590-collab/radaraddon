package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 燃烧火箭弹着：高爆当量 + 点燃附近实体/方块。
 */
public final class FarRocketFireExplode {

	private FarRocketFireExplode() {}

	public static void execute(LevelAccessor world, double x, double y, double z, Entity rocket) {
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(rocket)) {
			return;
		}
		FarRocketexplodeProcedure.execute(world, x, y, z, rocket);
		if (!(world instanceof ServerLevel sl)) {
			return;
		}
		AABB box = AABB.ofSize(new Vec3(x, y, z), 10, 10, 10);
		for (LivingEntity living : sl.getEntitiesOfClass(LivingEntity.class, box, Entity::isAlive)) {
			living.setSecondsOnFire(10);
		}
		BlockPos origin = BlockPos.containing(x, y, z);
		for (int i = 0; i < 24; i++) {
			BlockPos p = origin.offset(sl.random.nextInt(11) - 5, sl.random.nextInt(4), sl.random.nextInt(11) - 5);
			if (sl.getBlockState(p).isAir() && sl.getBlockState(p.below()).isSolidRender(sl, p.below())) {
				sl.setBlock(p, Blocks.FIRE.defaultBlockState(), 3);
			}
		}
	}
}
