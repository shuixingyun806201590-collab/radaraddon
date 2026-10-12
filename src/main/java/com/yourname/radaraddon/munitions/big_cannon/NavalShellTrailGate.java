package com.yourname.radaraddon.munitions.big_cannon;

import net.minecraft.world.level.Level;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

import java.lang.reflect.Method;

/**
 * 巨炮尾烟入口。实体 tick 禁止硬引用 {@link NavalShellTrail}：
 * Forge {@code ModuleClassLoader} 会在服务端 tick 路径上对它 {@code ClassNotFoundException}（jar 里有 class 也会）。
 */
public final class NavalShellTrailGate {

	private static final String TRAIL = "com.yourname.radaraddon.munitions.big_cannon.NavalShellTrail";
	private static volatile Method densify;

	private NavalShellTrailGate() {}

	public static void tickClient(AbstractBigCannonProjectile self) {
		if (self == null) {
			return;
		}
		Level level = self.level();
		if (level == null || !level.isClientSide()) {
			return;
		}
		try {
			Method m = densify;
			if (m == null) {
				Class<?> c = Class.forName(TRAIL, true, NavalShellTrailGate.class.getClassLoader());
				m = c.getMethod("densify", AbstractBigCannonProjectile.class);
				densify = m;
			}
			m.invoke(null, self);
		} catch (Throwable ignored) {
		}
	}
}
