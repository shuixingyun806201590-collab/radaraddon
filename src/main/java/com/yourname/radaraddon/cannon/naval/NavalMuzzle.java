package com.yourname.radaraddon.cannon.naval;

import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/**
 * 巨炮弹出膛速度上限（NG-N5，用户 2026-10-26："可以比 CBC 快，但要看得到弹体在飞"）。顶层类。
 * <p>
 * 只钳巨炮自有弹（{@link NavalCannonIds#isNavalProjectile}），CBC 自己的弹原样。重力/阻力在
 * {@code munition_properties/projectiles/naval_*.json} 里按 (24/48)² 与 1/2 缩放（再数值标定），
 * 15°/30°/45° 最大射程与旧 48 格/tick 一致；火控读同一份 json，初速上限读这里。
 */
public final class NavalMuzzle {

	/** 出膛上限，格/tick（= 480 m/s）。 */
	public static final double MAX_BPT = 24.0;
	/** 旧上限：8 包 × strength 6。后坐、AP 穿甲预算按它折算。 */
	public static final double LEGACY_MAX_BPT = 48.0;

	private NavalMuzzle() {}

	public static float clamp(@Nullable Entity projectile, float requested) {
		if (!Float.isFinite(requested) || !NavalCannonIds.isNavalProjectile(projectile)) {
			return requested;
		}
		return Math.min(requested, (float) MAX_BPT);
	}
}
