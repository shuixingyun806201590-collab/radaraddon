package com.yourname.radaraddon.vehicle.catapult;

/**
 * 弹射前预检（不做"冷弹射"）：所需能量 / 加速度 / 推力都在限值内才放行；不行时给出能达到的末速。顶层类，不可变。
 *
 * @param ok            能否弹射
 * @param reason        "OK" / "ENERGY"（储能不足）/ "ACCEL"（轨道太短，过载超限）/ "FORCE"（推力不够）/ "STROKE"（轨道太短）/ "MASS"
 * @param requiredJ     按 ½m(v末² − v0²)/η 估的所需电能 J（不计发动机推力，偏保守）
 * @param accel         恒拖曳力对应的加速度 m/s²
 * @param force         m·a N
 * @param feasibleSpeed 当前储能、行程、推力限值下能给出的末速 m/s
 */
public record CatapultPreflight(boolean ok, String reason, double requiredJ, double accel, double force, double feasibleSpeed) {

	public static CatapultPreflight check(double mass, double v0, double vEnd, double stroke, double energyJ) {
		if (!(mass > 0) || !Double.isFinite(mass)) return new CatapultPreflight(false, "MASS", 0, 0, 0, 0);
		if (!(stroke >= CatapultTuning.MIN_TRACK - CatapultTuning.BRAKE_ZONE)) return new CatapultPreflight(false, "STROKE", 0, 0, 0, 0);
		v0 = Math.max(0.0, v0);
		double dv2 = Math.max(0.0, vEnd * vEnd - v0 * v0);
		double a = dv2 / (2.0 * stroke);
		double f = mass * a;
		double need = 0.5 * mass * dv2 / CatapultTuning.EFFICIENCY;
		double aMax = Math.min(CatapultTuning.MAX_ACCEL_G * CatapultTuning.G, CatapultTuning.FORCE_MARGIN * CatapultTuning.MAX_FORCE / mass);
		double vByAccel = Math.sqrt(v0 * v0 + 2.0 * aMax * stroke);
		double vByEnergy = Math.sqrt(v0 * v0 + 2.0 * Math.max(0, energyJ) * CatapultTuning.EFFICIENCY / mass);
		double feasible = Math.min(vByAccel, vByEnergy);
		String reason = "OK";
		if (a > CatapultTuning.MAX_ACCEL_G * CatapultTuning.G) reason = "ACCEL";
		else if (f > CatapultTuning.FORCE_MARGIN * CatapultTuning.MAX_FORCE) reason = "FORCE";
		else if (need > energyJ) reason = "ENERGY";
		return new CatapultPreflight("OK".equals(reason), reason, need, a, f, feasible);
	}
}
