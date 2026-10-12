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

/**
 * 巨炮在 VS 船上开火：水平后坐 + 炮位杠杆扭船体。顶层类，禁止内部类型。
 */
public final class NavalCannonRecoil {

	/** 一发下限。0.4 会被水面阻尼吃掉。 */
	public static final double DV_MIN_MPS = 1.35;
	/** 满药上限。再往 4+ 会弹飞。 */
	public static final double DV_MAX_MPS = 2.40;
	/** 炮弹格/tick → 船体 m/s。8 包约 48 → 顶到 2.40。 */
	public static final double DV_PER_BPT = 0.050;
	/** 仰角竖直分量仍钳死，避免掀船。 */
	public static final double Y_SCALE = 0.18;
	public static final double Y_MAX_MPS = 0.16;
	/**
	 * r×F 进扭矩。原先 0.35 配 4～7.5 m/s 会打转乱飞；
	 * 现在 Δv 约 2，系数 0.22，力臂再钳 48 格。
	 */
	public static final double TORQUE_FROM_LEVER = 0.22;
	public static final double LEVER_MAX = 48.0;
	/** 甲板高度对俯仰的贡献压掉，主要留偏舷偏航。 */
	public static final double LEVER_Y_SCALE = 0.35;
	/** |τ| ≤ mass×此值，COM 坐标错了也不会拧飞。 */
	public static final double TORQUE_PER_MASS = 80.0;

	private NavalCannonRecoil() {}

	public static void apply(ServerLevel level, @Nullable PitchOrientedContraptionEntity poce,
			@Nullable Entity projectile) {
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
		double speed = projectile != null ? projectile.getDeltaMovement().length() : 6.0;
		double dv = Mth.clamp(speed * DV_PER_BPT, DV_MIN_MPS, DV_MAX_MPS);
		double y = Mth.clamp(dir.y * dv * Y_SCALE, -Y_MAX_MPS, Y_MAX_MPS);
		VsPhysics.applyDeltaV(ship, new Vec3(dir.x * dv, y, dir.z * dv));
		applyYawTorque(ship, at, dir, dv);
	}

	private static void applyYawTorque(Object ship, Vec3 at, Vec3 dir, double dv) {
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
		double mass = VsPhysics.mass(ship);
		if (!Double.isFinite(mass) || mass < 1.0) {
			mass = 1000.0;
		}
		Vec3 torque = lever.cross(flat).scale(mass * dv * TORQUE_FROM_LEVER);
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
