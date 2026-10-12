package com.yourname.radaraddon.fire;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.entity.FireballtansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

/**
 * 燃烧弹落点：复用喷火器 {@link FireSpreadHandler}（本模组弱火烧透拆块 + VS 船坞）。
 */
public final class FireBombIgnite {

	private FireBombIgnite() {}

	public static void splash(LevelAccessor world, double x, double y, double z, Entity source) {
		splash(world, x, y, z, source, 8, true);
	}

	public static void splash(LevelAccessor world, double x, double y, double z, Entity source, int radius, boolean scatterBalls) {
		if (!(world instanceof ServerLevel sl)) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		long skip = BreadMissileVsSafety.launchShipId(source);
		Vec3 center = new Vec3(x, y, z);
		FireSpreadHandler.igniteBurst(sl, center, radius, skip);
		if (scatterBalls) {
			spawnBalls(sl, center, source);
		}
	}

	private static void spawnBalls(ServerLevel sl, Vec3 center, Entity source) {
		BlockPos tag = BlockPos.containing(center);
		long skip = BreadMissileVsSafety.launchShipId(source);
		for (int i = 0; i < 9; i++) {
			double yaw = sl.random.nextDouble() * Math.PI * 2.0;
			double pitch = -0.05 - sl.random.nextDouble() * 0.55;
			double dx = Math.cos(yaw) * Math.cos(pitch);
			double dy = Math.sin(pitch);
			double dz = Math.sin(yaw) * Math.cos(pitch);
			AbstractArrow ball = new FireballtansheEntity(MianbaosModernwarfareModEntities.FIREBALLTANSHE.get(), sl);
			ball.setBaseDamage(5);
			ball.setKnockback(1);
			ball.setSilent(true);
			ball.setSecondsOnFire(100);
			ball.setPos(center.x, center.y + 0.4, center.z);
			ball.shoot(dx, dy, dz, 1.35F, 6.0F);
			AamDropSafe.setLaunchDir(ball, new Vec3(dx, dy, dz));
			if (skip != 0L) {
				ball.getPersistentData().putLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP, skip);
			}
			BreadMissileVsSafety.rememberLaunchContextAt(ball, tag);
			BreadMissileVsSafety.applyLaunchInertiaNow(ball);
			BreadMissileVsSafety.markLaunchNoclip(ball);
			sl.addFreshEntity(ball);
		}
	}
}
