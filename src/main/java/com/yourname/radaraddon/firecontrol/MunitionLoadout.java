package com.yourname.radaraddon.firecontrol;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * 炮膛装药/弹种探测结果。必须独立顶层类，禁止 {@code MunitionProbe$Loadout}。
 */
public record MunitionLoadout(
		double charge,
		double gravity,
		double cd,
		boolean quadraticDrag,
		String label,
		boolean fromCbc,
		BlockPos mountPos,
		Vec3 muzzleHint,
		int lifetimeTicks
) {
	public MunitionLoadout(double charge, double gravity, double cd, boolean quadraticDrag,
			String label, boolean fromCbc, BlockPos mountPos, Vec3 muzzleHint) {
		this(charge, gravity, cd, quadraticDrag, label, fromCbc, mountPos, muzzleHint, 0);
	}

	public static MunitionLoadout manual(double charge) {
		double c = Math.max(0.5, Math.min(16.0, charge));
		return new MunitionLoadout(c, FireControlSolver.DEFAULT_GRAVITY, FireControlSolver.DEFAULT_DRAG,
				FireControlSolver.DEFAULT_QUADRATIC,
				String.format("手动装药%.1f(=初速)", c), false, null, null, 0);
	}

	public int flightTicks() {
		return lifetimeTicks > 0 ? Math.max(8, lifetimeTicks) : FireControlSolver.MAX_FLIGHT_TICKS;
	}

	/** 巨炮（炮身或弹为巨炮）的探测结果，标签由 MunitionProbe 以 NAVAL 开头。 */
	public boolean isNaval() {
		return label != null && label.startsWith("NAVAL");
	}

	/**
	 * 交给 FireControlSolver 的 quadratic 参数。CBC 非二次阻力 = drag×|v|（与速度成正比，CBC 5.8.2
	 * {@code AbstractCannonProjectile.getDragForce}），而解算器 quadratic=false 是恒定减速、true 才是 drag×|v|。
	 * 巨炮（NG-N5）按 CBC 实际模型映射；其他 CBC 调用方不在本卡范围，保持原样（见 E2 卡 B1 后续卡）。
	 */
	public boolean solverQuadratic() {
		return isNaval() && !quadraticDrag ? true : quadraticDrag;
	}

	public int flightTicksNavalFc() {
		int t = flightTicks();
		if (isNaval()) {
			// 24 格/tick + 新重力：同射程飞行时间翻倍（45° 满射程约 1510 tick）。
			return Math.max(t, FireControlSolver.ABS_MAX_FLIGHT_TICKS);
		}
		if (label != null && label.startsWith("CBCMS")) {
			return Math.max(t, FireControlPrediction.FC_DUAL_LIFE_TICKS);
		}
		return t;
	}
}
