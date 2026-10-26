package com.yourname.radaraddon.cannon.naval;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

/**
 * 巨炮在 VS 船上开火：水平后坐 + 炮位杠杆扭船体。顶层类，禁止内部类型。
 */
public final class NavalCannonRecoil {

	/**
	 * 后坐 = 冲量 / 船质量。冲量 J = {@link #IMPULSE_K} × 弹重系数 × 装药速度（格/tick，钳速前）。
	 * 标定：6 t 小船、基准弹重、满药 48 格/tick 时 Δv = 2.40 m/s（与旧版封顶一致）；船越重越稳。
	 */
	public static final double REF_SHIP_MASS = 6000.0;
	public static final double REF_MUZZLE_BPT = 48.0;
	public static final double REF_DV_MPS = 2.40;
	/** 弹重系数 = CBC durability_mass / 4，钳 0.5–2（HE 2→0.5，AP 弹 6→1.5，实心 8→2，登陆舱 20→2）。 */
	public static final double REF_SHELL_MASS = 4.0;
	public static final double SHELL_FACTOR_MIN = 0.5;
	public static final double SHELL_FACTOR_MAX = 2.0;
	/** N·s 每（弹重系数×格/tick）：2.40×6000/48 = 300。 */
	public static final double IMPULSE_K = REF_DV_MPS * REF_SHIP_MASS / REF_MUZZLE_BPT;
	/** 极轻的船也不超过它，再往上会弹飞。 */
	public static final double DV_CAP_MPS = 4.0;
	/** 读不到质量时按这么重算（旧版扭矩同口径的兜底）。 */
	public static final double FALLBACK_MASS = 1000.0;
	/** 仰角竖直分量仍钳死，避免掀船。 */
	public static final double Y_SCALE = 0.18;
	public static final double Y_MAX_MPS = 0.16;
	/** r×J 进扭矩（与平动同一冲量），系数 0.22，力臂再钳 48 格。 */
	public static final double TORQUE_FROM_LEVER = 0.22;
	public static final double LEVER_MAX = 48.0;
	/** 甲板高度对俯仰的贡献压掉，主要留偏舷偏航。 */
	public static final double LEVER_Y_SCALE = 0.35;
	/** |τ| ≤ mass×此值，COM 坐标错了也不会拧飞。 */
	public static final double TORQUE_PER_MASS = 80.0;

	private NavalCannonRecoil() {}

	public static void apply(ServerLevel level, @Nullable PitchOrientedContraptionEntity poce,
			@Nullable Entity projectile) {
		apply(level, poce, projectile, projectile != null ? (float) projectile.getDeltaMovement().length() : 6.0F);
	}

	/** @param chargeSpeed 装药给的出膛速度（格/tick，巨炮钳速之前），后坐按它算。 */
	public static void apply(ServerLevel level, @Nullable PitchOrientedContraptionEntity poce,
			@Nullable Entity projectile, float chargeSpeed) {
		if (level == null || level.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		Vec3 at = worldAt(poce, projectile);
		if (at == null || !Double.isFinite(at.x)) {
			return;
		}
		Object ship = VsPhysics.shipAt(level, BlockPos.containing(at.x, at.y, at.z));
		if (ship == null && projectile != null) {
			Vec3 vel = projectile.getDeltaMovement();
			double len = vel.length();
			if (len > 1.0e-4) {
				Vec3 back = projectile.position().subtract(vel.scale(4.0 / len));
				ship = VsPhysics.shipAt(level, BlockPos.containing(back.x, back.y, back.z));
			}
		}
		if (ship == null) {
			return;
		}
		Vec3 dir = recoilDir(poce, projectile);
		if (dir.lengthSqr() < 1.0e-8) {
			return;
		}
		dir = dir.normalize();
		double mass = VsPhysics.mass(ship);
		if (!Double.isFinite(mass) || mass < 1.0) {
			mass = FALLBACK_MASS;
		}
		double impulse = impulse(shellMass(projectile), chargeSpeed);
		double dv = deltaV(impulse, mass);
		if (dv <= 0.0) {
			return;
		}
		double y = Mth.clamp(dir.y * dv * Y_SCALE, -Y_MAX_MPS, Y_MAX_MPS);
		VsPhysics.applyDeltaV(ship, new Vec3(dir.x * dv, y, dir.z * dv));
		applyYawTorque(ship, at, dir, impulse, mass);
	}

	/** 冲量（N·s）。纯函数，测试锁定。 */
	public static double impulse(double shellMass, double chargeSpeed) {
		if (!Double.isFinite(shellMass) || !Double.isFinite(chargeSpeed) || chargeSpeed <= 0.0) {
			return 0.0;
		}
		double factor = Mth.clamp(shellMass / REF_SHELL_MASS, SHELL_FACTOR_MIN, SHELL_FACTOR_MAX);
		return IMPULSE_K * factor * chargeSpeed;
	}

	/** Δv = J / M，封顶 {@link #DV_CAP_MPS}。 */
	public static double deltaV(double impulse, double shipMass) {
		if (!(impulse > 0.0) || !(shipMass > 0.0)) {
			return 0.0;
		}
		return Math.min(impulse / shipMass, DV_CAP_MPS);
	}

	private static double shellMass(@Nullable Entity projectile) {
		if (projectile instanceof AbstractCannonProjectile shell) {
			float m = shell.getProjectileMass();
			if (Float.isFinite(m) && m > 0.0F) {
				return m;
			}
		}
		return REF_SHELL_MASS;
	}

	private static void applyYawTorque(Object ship, Vec3 at, Vec3 dir, double impulse, double mass) {
		Vec3 com = VS2ReflectionHelper.getShipPos(ship);
		if (com == null || !Double.isFinite(com.x)) {
			return;
		}
		Vec3 lever = new Vec3(at.x - com.x, (at.y - com.y) * LEVER_Y_SCALE, at.z - com.z);
		double leverLen = lever.length();
		if (leverLen < 1.5) {
			return;
		}
		if (leverLen > LEVER_MAX) {
			lever = lever.scale(LEVER_MAX / leverLen);
		}
		Vec3 flat = new Vec3(dir.x, 0.0, dir.z);
		if (flat.lengthSqr() < 1.0e-8) {
			flat = dir;
		} else {
			flat = flat.normalize();
		}
		Vec3 torque = lever.cross(flat).scale(impulse * TORQUE_FROM_LEVER);
		double cap = mass * TORQUE_PER_MASS;
		double tlen = torque.length();
		if (!Double.isFinite(tlen) || tlen < 1.0) {
			return;
		}
		if (tlen > cap) {
			torque = torque.scale(cap / tlen);
		}
		VsPhysics.applyTorque(ship, torque);
	}

	private static Vec3 recoilDir(@Nullable PitchOrientedContraptionEntity poce, @Nullable Entity projectile) {
		if (projectile != null) {
			Vec3 vel = projectile.getDeltaMovement();
			if (vel.lengthSqr() > 1.0e-6) {
				return vel.scale(-1.0);
			}
		}
		if (poce != null) {
			Vec3 look = poce.getLookAngle();
			if (look.lengthSqr() > 1.0e-8) {
				return look.scale(-1.0);
			}
		}
		return Vec3.ZERO;
	}

	@Nullable
	private static Vec3 worldAt(@Nullable PitchOrientedContraptionEntity poce, @Nullable Entity projectile) {
		if (poce != null && Double.isFinite(poce.getX())) {
			return poce.position();
		}
		if (projectile != null && Double.isFinite(projectile.getX())) {
			return projectile.position();
		}
		return null;
	}
}
