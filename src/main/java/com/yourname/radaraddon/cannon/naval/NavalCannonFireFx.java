package com.yourname.radaraddon.cannon.naval;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * 巨炮开火：一个表现包（炮口焰/烟环/贴水尘/分层炮声/距离抖屏，见 {@link NavalGunFx}）+ 后坐。顶层类。
 * 只在炮弹真正 {@code shoot} 之后调用，空膛/没出弹不播。
 */
public final class NavalCannonFireFx {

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
		Vec3 dir = projectile != null ? projectile.getDeltaMovement()
				: poce != null ? poce.getLookAngle() : null;
		NavalGunFx.send(level, NavalGunFxKinds.FIRE, poce != null ? poce.getId() : 0, at, dir, chargeSpeed);
		NavalCannonRecoil.apply(level, poce, projectile, chargeSpeed);
	}

	@Nullable
	private static Vec3 worldMuzzle(@Nullable PitchOrientedContraptionEntity poce, @Nullable Entity projectile) {
		if (projectile != null && Double.isFinite(projectile.getX())) {
			return projectile.position();
		}
		return poce == null ? null : poce.position();
	}
}
