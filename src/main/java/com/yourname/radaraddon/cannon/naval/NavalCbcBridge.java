package com.yourname.radaraddon.cannon.naval;

import com.yourname.radaraddon.cannon.CannonStackPenalty;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * 织进 CBC 的三个巨炮 Mixin（开火 / 装填 / 接面）只反射这一个类。顶层类，禁止内部类型。
 * <p>
 * Mixin 侧只认类名字符串 {@value #NAME}，解析失败 5 秒后重试，期间按 CBC 原逻辑。
 * 这里的方法签名就是协议：改名/改参数要同步改三个 Mixin 的 {@code getMethod}。
 */
public final class NavalCbcBridge {

	public static final String NAME = "com.yourname.radaraddon.cannon.naval.NavalCbcBridge";

	private NavalCbcBridge() {}

	// ---- MixinMountedBigCannonFire

	public static void pushPoce(@Nullable PitchOrientedContraptionEntity poce) {
		CannonStackPenalty.pushPoce(poce);
	}

	public static void popPoce() {
		CannonStackPenalty.popPoce();
	}

	public static float extraSpreadFromPoce(@Nullable PitchOrientedContraptionEntity poce) {
		return CannonStackPenalty.extraSpreadFromPoce(poce);
	}

	/** 只有整门炮身全是巨炮方块才给巨炮安全药量；混装保持 CBC 原值。 */
	public static boolean isAllNavalCannon(@Nullable MountedBigCannonContraption cannon) {
		return NavalCannonIds.isAllNavalCannon(cannon);
	}

	public static int maxSafeStress() {
		return NavalCannonStrength.MAX_SAFE_STRESS;
	}

	/** 出膛前：巨炮弹钳速，CBC 自身炮弹原样返回。 */
	public static float muzzleVelocity(@Nullable Entity projectile, float requested) {
		return NavalMuzzle.clamp(projectile, requested);
	}

	/** 炮弹真正 shoot 之后：特效 / 声音 / 后坐。{@code requested} 是钳速前的装药速度（后坐按它算）。 */
	public static void onProjectileShot(ServerLevel level, PitchOrientedContraptionEntity poce,
			MountedBigCannonContraption cannon, @Nullable Entity projectile, float requested) {
		com.yourname.radaraddon.crew.backend.CrewAutoloaderBlockEntity.onProjectileShot(poce);
		// TC-2 rule 1: remember which ship fired our shell, so its own hull is transparent to it.
		com.yourname.radaraddon.munitions.OwnShipCbcBridge.stampLaunch(level, poce, projectile);
		// GRP-1: a grapple hook is bound to its cannon here, before it enters the world (bind never throws)
		if (projectile instanceof com.yourname.radaraddon.grapple.GrappleHookProjectile hook) {
			com.yourname.radaraddon.grapple.GrappleCannons.bind(level, poce, cannon, hook);
		}
		NavalCannonFireFx.onProjectileShot(level, poce, cannon, projectile, requested);
		if (poce != null && NavalCannonIds.isNavalContraption(cannon)) {
			NavalHullOps.checkLegacy(level, cannon, poce.blockPosition());
		}
	}

	/** CBC {@code assemble} 成功返回后：把巨炮炮段的 3×3 占位补进 contraption（NG-P0/N4）。 */
	public static void addHulls(MountedBigCannonContraption cannon, Level level, BlockPos anchor) {
		NavalHullOps.addHulls(cannon, level, anchor);
	}

	// ---- MixinPitchOrientedRecoilAnim（客户端渲染）

	/** 炮管后坐复进量（格，沿炮口反方向）；不是巨炮或没开火为 0。 */
	public static double barrelRecoil(@Nullable Entity cannonEntity, float partialTicks) {
		return NavalRecoilAnimState.offset(cannonEntity, partialTicks);
	}

	// ---- MixinBigCannonNavalMunition

	public static boolean isNavalMunition(@Nullable Block block) {
		return NavalCannonIds.isNavalMunition(block);
	}

	public static boolean isNavalBlock(@Nullable Block block) {
		return NavalCannonIds.isNavalBlock(block);
	}

	/**
	 * GRP-1: the grapple hook goes into a grapple barrel or breech only - no CBC cannon, no naval tube. Its own rule:
	 * riding on isNavalMunition let naval tubes take it, since isNavalBlock answers for the host without knowing which
	 * munition asks (GRP-1 B-a review r2, item 4).
	 */
	public static boolean refusesHook(@Nullable Block munition, @Nullable Block host) {
		return com.yourname.radaraddon.grapple.GrappleCannons.isHook(munition)
				&& !com.yourname.radaraddon.grapple.GrappleCannons.isGrappleBlock(host);
	}

	// ---- MixinCannonBehaviorNavalJoin

	public static boolean allowsJoin(@Nullable Block here, @Nullable Block other) {
		return NavalCannonJoin.allows(here, other);
	}

	public static boolean isLiveLevel(@Nullable Level level) {
		return level != null && VS2ReflectionHelper.isLiveMinecraftLevel(level);
	}
}
