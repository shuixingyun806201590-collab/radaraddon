package com.yourname.radaraddon.cannon.naval;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.ScreenShakePacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * 巨炮开火：自有音效 + 近处剧烈抖屏（地面与 VS 世界坐标同一套）。顶层类。
 * 只在炮弹真正 {@code shoot} 之后调用，空膛/没出弹不播。
 */
public final class NavalCannonFireFx {

	public static final double SHAKE_RANGE = 96.0;
	public static final float SHAKE_INTENSITY = 56.0F;
	public static final int SHAKE_TICKS = 48;
	public static final double BREAD_SHAKE_TIME = 100.0;
	public static final double LOUD_NOTIFY_RANGE = 32.0;

	private NavalCannonFireFx() {}

	public static void onProjectileShot(ServerLevel level, PitchOrientedContraptionEntity poce,
			MountedBigCannonContraption cannon, @Nullable Entity projectile) {
		onProjectileShot(level, poce, cannon, projectile,
				projectile != null ? (float) projectile.getDeltaMovement().length() : 6.0F);
	}

	/** @param chargeSpeed 钳速前的装药速度，后坐按它算。 */
	public static void onProjectileShot(ServerLevel level, PitchOrientedContraptionEntity poce,
			MountedBigCannonContraption cannon, @Nullable Entity projectile, float chargeSpeed) {
		if (level == null || level.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		if (!NavalCannonIds.isNavalContraption(cannon)) {
			return;
		}
		Vec3 at = worldMuzzle(poce, projectile);
		playFire(level, at);
		shakeNear(level, at);
		NavalCannonRecoil.apply(level, poce, projectile, chargeSpeed);
	}

	public static void playFire(ServerLevel level, Vec3 at) {
		if (level == null || at == null || !Double.isFinite(at.x)) {
			return;
		}
		float pitch = 0.88F + level.random.nextFloat() * 0.10F;
		level.playSound(null, at.x, at.y, at.z, ModSounds.NAVAL_CANNON_FIRE.get(),
				SoundSource.WEATHER, 48.0F, pitch);
		level.playSound(null, at.x, at.y, at.z, ModSounds.NAVAL_CANNON_FIRE_FAR.get(),
				SoundSource.WEATHER, 64.0F, pitch);
		double n2 = LOUD_NOTIFY_RANGE * LOUD_NOTIFY_RANGE;
		for (ServerPlayer player : level.players()) {
			if (player.level() != level || player.distanceToSqr(at) > n2) {
				continue;
			}
			player.playNotifySound(ModSounds.NAVAL_CANNON_FIRE.get(), SoundSource.WEATHER, 1.6F, pitch);
		}
	}

	public static void shakeNear(ServerLevel level, Vec3 at) {
		if (level == null || at == null) {
			return;
		}
		RadarAddonNetwork.sendToPlayersNear(level, at, SHAKE_RANGE,
				new ScreenShakePacket(SHAKE_INTENSITY, SHAKE_TICKS));
		double r2 = SHAKE_RANGE * SHAKE_RANGE;
		for (ServerPlayer player : level.players()) {
			if (player.level() != level || player.distanceToSqr(at) > r2) {
				continue;
			}
			player.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null)
					.ifPresent(cap -> {
						cap.camera_shake = true;
						cap.camera_shake_time = Math.max(cap.camera_shake_time, BREAD_SHAKE_TIME);
						cap.syncPlayerVariables(player);
					});
		}
	}

	private static Vec3 worldMuzzle(@Nullable PitchOrientedContraptionEntity poce, @Nullable Entity projectile) {
		if (projectile != null && Double.isFinite(projectile.getX())) {
			return projectile.position();
		}
		if (poce == null) {
			return Vec3.ZERO;
		}
		return poce.position();
	}
}
