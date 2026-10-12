package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 空战脑近距弹：只扣生物血，不炸方块。画面走和普通近距弹同一套火球。
 * 玩家自己打出的近距弹不带标记。
 */
public final class BvrBioBurst {

	public static final String TAG = "bvr_bio";
	public static final double RADIUS = 8.0;
	private static final double SHAKE_RANGE = 18.0;

	private BvrBioBurst() {}

	public static boolean tagged(Entity missile) {
		return missile != null && missile.getPersistentData().getBoolean(TAG);
	}

	public static boolean tryBurst(Entity missile, ServerLevel level, double x, double y, double z) {
		if (!tagged(missile) || level == null) return false;
		Vec3 at = new Vec3(x, y, z);
		AABB box = new AABB(x - RADIUS, y - RADIUS, z - RADIUS, x + RADIUS, y + RADIUS, z + RADIUS);
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, box)) {
			if (living == null || !living.isAlive()) continue;
			double d = living.position().distanceTo(at);
			if (d > RADIUS) continue;
			float dmg = (float) (36.0 * (1.0 - d / RADIUS));
			if (dmg < 4.0f) dmg = 4.0f;
			living.hurt(level.damageSources().explosion(missile, null), dmg);
		}
		WeaponSpectacle.from(level, x, y, z, missile);
		RandomSource rng = level.getRandom();
		level.playSound(null, BlockPos.containing(x, y, z),
				ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_explode")),
				SoundSource.NEUTRAL, 12.0f, (float) Mth.nextDouble(rng, 0.8, 1.0));
		level.playSound(null, BlockPos.containing(x, y, z),
				ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound3")),
				SoundSource.NEUTRAL, 32.0f, (float) Mth.nextDouble(rng, 0.7, 1.0));
		shake(level, at);
		if (missile.isAlive()) missile.discard();
		return true;
	}

	private static void shake(ServerLevel level, Vec3 at) {
		AABB box = new AABB(at, at).inflate(SHAKE_RANGE);
		for (Player player : level.getEntitiesOfClass(Player.class, box)) {
			if (!(player instanceof ServerPlayer)) continue;
			player.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
				capability.camera_shake = true;
				capability.camera_shake_time = 60;
				capability.syncPlayerVariables(player);
			});
		}
	}
}
