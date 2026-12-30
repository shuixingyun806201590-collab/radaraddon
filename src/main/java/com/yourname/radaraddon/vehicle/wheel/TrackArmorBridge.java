package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * TR-4 CBC 弹丸命中方块的回调入口（TR-5 R1：排已断带 / 甩掉 → {@link #NOT_TRACK}，CBC 照常可以打掉这一格）（{@code MixinAbstractBigCannonProjectile} / {@code MixinAbstractAutocannonProjectile} 按类名字符串反射找
 * {@link #cbc}，外部 Mixin 不硬引本模组实现）。顶层类，签名只用原版类型，改签名要同时改两个 Mixin。
 * WD-1：车轮 / 汽车轮胎 / 起落架机轮格并列按 {@link WheelArmor#protects} 分流（返回码同履带）；CBC 部分伤害兜底
 * {@code MixinPartialBlockDamageManager} 按类名反射 {@link #wheelProtected}。
 * GT-1 R1：巨型履带部件格（{@link TrackArmor#isTrack} 认）没有"断带后照常拆"：穿甲 → {@link #AP_THROUGH}、别的 → {@link #IMMUNE}。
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
		if (com.yourname.radaraddon.eventplatform.EventHullGuard.blocks(projectile.level(), pos, projectile)) return IMMUNE;
		if (WheelArmor.isWheelBlock(projectile.level().getBlockState(pos))) return wheel(projectile, pos, at, big);
		if (!TrackArmor.isTrack(projectile.level().getBlockState(pos))) return NOT_TRACK;
		// TR-5 R1 这一排已经断带 / 甩掉：照 CBC 原样算（再被打中才能把这一格打掉）
		if (projectile.level().getBlockEntity(pos) instanceof TrackBlockEntity t && t.rowState() != TrackDamage.OK) return NOT_TRACK;
		int round = TrackArmor.roundOf(projectile, big);
		if (round < 0) return IMMUNE;
		// TR-6 H R1 弹丸世界速度（格 / tick → m/s）：端轮被打掉时按弹的动量打飞
		TrackArmor.hit(projectile.level(), pos, at, round, !big && TrackArmor.fast(projectile), projectile.getDeltaMovement().scale(20.0));
		return AP_THROUGH;
	}

	/**
	 * WD-1 车轮格：不受保护（不是车轮 / 轮子早已打飞、只剩支柱）→ {@link #NOT_TRACK} 照 CBC 原样算；穿甲 → 扣车轮耐久、弹丸照常穿过
	 * （{@link #AP_THROUGH}）；别的弹 → 不伤、停下（{@link #IMMUNE}）。
	 */
	private static int wheel(Entity projectile, BlockPos pos, Vec3 at, boolean big) {
		if (!WheelArmor.protects(projectile.level(), pos)) return NOT_TRACK;
		int round = TrackArmor.roundOf(projectile, big);
		if (round < 0) return IMMUNE;
		WheelArmor.hit(projectile.level(), pos, at, round, !big && TrackArmor.fast(projectile), projectile.getDeltaMovement().scale(20.0));
		return AP_THROUGH;
	}

	/** WD-1 CBC 部分伤害兜底（{@code MixinPartialBlockDamageManager} 反射调用，签名只用原版类型）：这一格按车轮保护（不攒裂纹）。 */
	public static boolean wheelProtected(Level level, BlockPos pos) {
		return WheelArmor.protects(level, pos);
	}
}
