package com.yourname.radaraddon.vehicle.catapult;

/**
 * 弹射前预检（不做"冷弹射"）：加速度 / 推力都在限值内、行程够才放行；不行时给出能达到的末速。顶层类，不可变。
 * EM-1 R1（用户 10-27）去掉了储能方块：电源不设上限，所需电能只作记录（控制台 / 护目镜显示）。
 *
 * @param ok            能否弹射
 * @param reason        "OK" / "ACCEL"（轨道太短，过载超限）/ "FORCE"（推力不够）/ "STROKE"（轨道太短）/ "MASS"
 * @param requiredJ     按 ½m(v末² − v0²)/η 估的电能 J（不计发动机推力，偏保守）
 * @param accel         恒拖曳力对应的加速度 m/s²
 * @param force         m·a N
 * @param feasibleSpeed 当前行程与推力 / 过载限值下能给出的末速 m/s
 */
public record CatapultPreflight(boolean ok, String reason, double requiredJ, double accel, double force, double feasibleSpeed) {

	public static CatapultPreflight check(double mass, double v0, double vEnd, double stroke) {
		if (!(mass > 0) || !Double.isFinite(mass)) return new CatapultPreflight(false, "MASS", 0, 0, 0, 0);
		if (!(stroke >= CatapultTuning.MIN_TRACK - CatapultTuning.BRAKE_ZONE)) return new CatapultPreflight(false, "STROKE", 0, 0, 0, 0);
		v0 = Math.max(0.0, v0);
		double dv2 = Math.max(0.0, vEnd * vEnd - v0 * v0);
		double a = dv2 / (2.0 * stroke);
		double f = mass * a;
		double need = 0.5 * mass * dv2 / CatapultTuning.EFFICIENCY;
		double aMax = Math.min(CatapultTuning.MAX_ACCEL_G * CatapultTuning.G, CatapultTuning.FORCE_MARGIN * CatapultTuning.MAX_FORCE / mass);
		double feasible = Math.sqrt(v0 * v0 + 2.0 * aMax * stroke);
		String reason = "OK";
		if (a > CatapultTuning.MAX_ACCEL_G * CatapultTuning.G) reason = "ACCEL";
		else if (f > CatapultTuning.FORCE_MARGIN * CatapultTuning.MAX_FORCE) reason = "FORCE";
		return new CatapultPreflight("OK".equals(reason), reason, need, a, f, feasible);
	}
}
