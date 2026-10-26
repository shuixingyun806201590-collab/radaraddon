package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.effects.particles.smoke.TrailSmokeParticleData;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/**
 * 巨炮弹客户端尾迹 + 曳光（NG-N5/D2）。只在客户端经 {@link NavalShellTrailGate} 反射进来。顶层类，禁止内部类型。
 * <p>
 * 尾烟：每 tick ≤ {@link #MAX_STEPS} 个、寿命 ≤ {@link #LIFE_LONG} tick，离镜头 {@link #FAR} 格外减半。
 * 曳光：弹头一个全亮点（END_ROD）+ 身后 {@link #STREAK} 个橙黄小点拖影，速度 24 格/tick 时肉眼看得到弹在飞。
 */
public final class NavalShellTrail {

	public static final int MAX_STEPS = 12;
	public static final int LIFE_SHORT = 60;
	public static final int LIFE_LONG = 120;
	public static final double FAR = 96.0;
	public static final int STREAK = 4;
	public static final double STREAK_LEN = 3.0;
	private static final DustParticleOptions TRACER =
			new DustParticleOptions(new Vector3f(1.0F, 0.78F, 0.32F), 1.6F);

	private NavalShellTrail() {}

	public static void densify(AbstractBigCannonProjectile self) {
		if (self == null || self.isInGround()) {
			return;
		}
		Level level = self.level();
		if (level == null || !level.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		double x0 = self.xo;
		double y0 = self.yo;
		double z0 = self.zo;
		double x1 = self.getX();
		double y1 = self.getY();
		double z1 = self.getZ();
		double len = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
		if (len < 0.5) {
			return;
		}
		tracer(level, x0, y0, z0, x1, y1, z1, len);
		Object trailType = CBCConfigs.SERVER.munitions.bigCannonTrailType.get();
		String trailName = trailType instanceof Enum<?> e ? e.name() : String.valueOf(trailType);
		if (trailType == null || "NONE".equals(trailName) || len < 1.2) {
			return;
		}
		boolean far = cameraDistanceSqr(x1, y1, z1) > FAR * FAR;
		int steps = smokeSteps(len, far);
		int lifetime = lifetime("SHORT".equals(trailName), far, level.random.nextInt(20));
		TrailSmokeParticleData options = new TrailSmokeParticleData(lifetime);
		for (int i = 0; i < steps; i++) {
			double t = (i + 0.5) / (double) steps;
			double sx = level.random.nextDouble() * 0.004 - 0.002;
			double sy = level.random.nextDouble() * 0.004 - 0.002;
			double sz = level.random.nextDouble() * 0.004 - 0.002;
			level.addParticle(options, true, Mth.lerp(t, x0, x1), Mth.lerp(t, y0, y1), Mth.lerp(t, z0, z1), sx, sy, sz);
		}
	}

	private static void tracer(Level level, double x0, double y0, double z0, double x1, double y1, double z1, double len) {
		level.addParticle(ParticleTypes.END_ROD, true, x1, y1, z1, 0.0, 0.0, 0.0);
		double span = Math.min(STREAK_LEN, len) / len;
		for (int i = 1; i <= STREAK; i++) {
			double t = 1.0 - span * i / (double) STREAK;
			level.addParticle(TRACER, true, Mth.lerp(t, x0, x1), Mth.lerp(t, y0, y1), Mth.lerp(t, z0, z1), 0.0, 0.0, 0.0);
		}
	}

	/** 每 tick 尾烟个数：按 0.26 格间距，钳 [2, 12]；远处减半。 */
	public static int smokeSteps(double len, boolean far) {
		int steps = Mth.clamp((int) Math.ceil(len / 0.26), 2, MAX_STEPS);
		return far ? Math.max(1, steps / 2) : steps;
	}

	/** 尾烟寿命：SHORT 60、默认 100–119，远处减半；上限 120。 */
	public static int lifetime(boolean shortTrail, boolean far, int jitter) {
		int life = shortTrail ? LIFE_SHORT : Math.min(LIFE_LONG, 100 + Math.max(0, jitter));
		return far ? Math.max(20, life / 2) : life;
	}

	private static double cameraDistanceSqr(double x, double y, double z) {
		Entity cam = Minecraft.getInstance().getCameraEntity();
		return cam == null ? 0.0 : cam.distanceToSqr(x, y, z);
	}
}
