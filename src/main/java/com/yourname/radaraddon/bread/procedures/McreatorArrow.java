package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * MCreator 出膛箭矢装配。必须独立顶层类：挂架 Procedure 里 {@code new Object(){ getArrow }} 会生成 {@code $1} 崩端。
 */
public final class McreatorArrow {
	private McreatorArrow() {}

	public static Projectile of(AbstractArrow entity, float damage, int knockback) {
		entity.setBaseDamage(damage);
		entity.setKnockback(knockback);
		entity.setSilent(true);
		return entity;
	}
}
