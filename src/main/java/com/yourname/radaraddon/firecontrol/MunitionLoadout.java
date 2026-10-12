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

	public int flightTicksNavalFc() {
		int t = flightTicks();
		if (label != null && label.startsWith("CBCMS")) {
			return Math.max(t, FireControlPrediction.FC_DUAL_LIFE_TICKS);
		}
		return t;
	}
}
