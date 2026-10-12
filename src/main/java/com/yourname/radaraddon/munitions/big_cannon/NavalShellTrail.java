package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.effects.particles.smoke.TrailSmokeParticleData;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/**
 * 巨炮药包 ×3 后速度远高于 CBC 原版，原版每 tick 只插 10 个尾烟点会空一截。
 * 按位移加密。顶层类，禁止内部类型。
 */
public final class NavalShellTrail {

	private static final double SPACING = 0.26;
	private static final int MAX_STEPS = 96;

	private NavalShellTrail() {}

	public static void densify(AbstractBigCannonProjectile self) {
		if (self == null || self.isInGround()) {
			return;
		}
		Level level = self.level();
		if (level == null || !level.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		Object trailType = CBCConfigs.SERVER.munitions.bigCannonTrailType.get();
		if (trailType == null) {
			return;
		}
		String trailName = trailType instanceof Enum<?> e ? e.name() : String.valueOf(trailType);
		if ("NONE".equals(trailName)) {
			return;
		}
		double x0 = self.xo;
		double y0 = self.yo;
		double z0 = self.zo;
		double x1 = self.getX();
		double y1 = self.getY();
		double z1 = self.getZ();
		double len = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
		if (len < 1.2) {
			return;
		}
		int lifetime = "SHORT".equals(trailName)
				? 100
				: 280 + level.random.nextInt(50);
		TrailSmokeParticleData options = new TrailSmokeParticleData(lifetime);
		int steps = Mth.clamp((int) Math.ceil(len / SPACING), 12, MAX_STEPS);
		for (int i = 0; i < steps; i++) {
			double t = (i + 0.5) / (double) steps;
			double dx = Mth.lerp(t, x0, x1);
			double dy = Mth.lerp(t, y0, y1);
			double dz = Mth.lerp(t, z0, z1);
			double sx = level.random.nextDouble() * 0.004 - 0.002;
			double sy = level.random.nextDouble() * 0.004 - 0.002;
			double sz = level.random.nextDouble() * 0.004 - 0.002;
			level.addParticle(options, true, dx, dy, dz, sx, sy, sz);
		}
	}
}
