package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.BreadMissileVsSafety;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;

import javax.annotation.Nullable;

/**
 * 爆炸物理 / 远距演出 / 爆音只认本模组武器。CBC、CBCMS、TAOV 等他模弹药走它们自己的爆炸。
 * 顶层类，禁止做成内部类。
 */
public final class WeaponFxGate {

	private WeaponFxGate() {}

	private static final ThreadLocal<Integer> OUR_FX = ThreadLocal.withInitial(() -> 0);

	public static boolean isOurWeapon(@Nullable Entity entity) {
		return BreadMissileVsSafety.isRadaraddonEntity(entity);
	}

	public static boolean isOurExplosion(@Nullable Explosion explosion) {
		if (explosion == null) {
			return false;
		}
		try {
			return isOurWeapon(explosion.getExploder());
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** 实体存在且不是本模组：跳过爆炸过程/音效/丢弃。null 留给本模组方块殉爆、集束子弹。 */
	public static boolean skipForeign(@Nullable Entity entity) {
		return entity != null && !isOurWeapon(entity);
	}

	public static void enterOurFx(@Nullable Entity entity) {
		if (!isOurWeapon(entity)) {
			return;
		}
		OUR_FX.set(OUR_FX.get() + 1);
	}

	public static void leaveOurFx(@Nullable Entity entity) {
		if (!isOurWeapon(entity)) {
			return;
		}
		int n = OUR_FX.get() - 1;
		OUR_FX.set(Math.max(0, n));
	}

	/**
	 * 本模组方块武器（近防炮 hitscan）没有爆炸实体，仍要走弱火装甲表。
	 * 禁止拿来给 CBC/他模炮弹开闸。
	 */
	public static void enterBlockFx() {
		OUR_FX.set(OUR_FX.get() + 1);
	}

	public static void leaveBlockFx() {
		OUR_FX.set(Math.max(0, OUR_FX.get() - 1));
	}

	public static boolean inOurFx() {
		return OUR_FX.get() > 0;
	}
}
