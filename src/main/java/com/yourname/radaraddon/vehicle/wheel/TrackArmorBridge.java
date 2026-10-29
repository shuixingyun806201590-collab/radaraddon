package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * TR-4 CBC 弹丸命中方块的回调入口（{@code MixinAbstractBigCannonProjectile} / {@code MixinAbstractAutocannonProjectile} 按类名字符串反射找
 * {@link #cbc}，外部 Mixin 不硬引本模组实现）。顶层类，签名只用原版类型，改签名要同时改两个 Mixin。
 */
public final class TrackArmorBridge {
	/** 不是履带格：CBC 照原样算。 */
	public static final int NOT_TRACK = 0;
	/** 履带格 + 穿甲：已扣耐久，弹丸照常穿过去（PENETRATE），方块不拆。 */
	public static final int AP_THROUGH = 1;
	/** 履带格 + 不是穿甲（高爆 / 机枪 / 防空…）：不伤履带、弹丸停下（爆炸弹由 Mixin 照常起爆，爆炸再由 {@link TrackExplosionGuard} 挡掉）。 */
	public static final int IMMUNE = 2;

	private TrackArmorBridge() {}

	/** 服务端；{@code big} = 大口径火炮弹（否则机炮）。 */
	public static int cbc(Entity projectile, BlockPos pos, Vec3 at, boolean big) {
		if (projectile == null || pos == null || projectile.level().isClientSide) return NOT_TRACK;
		if (!TrackArmor.isTrack(projectile.level().getBlockState(pos))) return NOT_TRACK;
		int round = TrackArmor.roundOf(projectile, big);
		if (round < 0) return IMMUNE;
		TrackArmor.hit(projectile.level(), pos, at, round, !big && TrackArmor.fast(projectile));
		return AP_THROUGH;
	}
}
