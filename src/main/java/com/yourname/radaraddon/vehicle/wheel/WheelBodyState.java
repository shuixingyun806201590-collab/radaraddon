package com.yourname.radaraddon.vehicle.wheel;

/**
 * 物理线程读到的船体刚体状态（世界系）。顶层类，不可变。也用作"甲板船"快照（EM-1：飞机站在另一艘船上时，
 * 接地在甲板本地求、速度按相对甲板算，见 {@link WheelVehicleSolver#step(WheelBodyState, WheelSpec[], WheelBodyState[], double, long)}）。
 *
 * @param com     质心世界坐标
 * @param comShip 质心船坞坐标（VS positionInShip）
 * @param rot     船体系 → 世界系
 * @param vel     质心线速度 m/s
 * @param omega   角速度 rad/s（世界系）
 * @param mass    质量 kg
 * @param invInertiaShip 船体系、绕质心的逆转动惯量（3×3 行优先，1/(kg·m²)；VW-4 取 VS 的转动惯量）；null = 不知道（只按平动算有效质量，原式）
 */
public record WheelBodyState(WheelVec com, WheelVec comShip, WheelFrame rot, WheelVec vel, WheelVec omega, double mass,
		double[] invInertiaShip) {

	public WheelBodyState(WheelVec com, WheelVec comShip, WheelFrame rot, WheelVec vel, WheelVec omega, double mass) {
		this(com, comShip, rot, vel, omega, mass, null);
	}

	/** 船体系力臂 r × dir（r = 质心 → 世界点）。 */
	public WheelVec armShip(WheelVec worldPoint, WheelVec dir) {
		return rot.unapply(worldPoint.sub(com).cross(dir));
	}

	/** I⁻¹ · v（船体系）；不知道转动惯量 → 零（只算平动）。 */
	public WheelVec applyInvInertia(WheelVec v) {
		double[] m = invInertiaShip;
		if (m == null || m.length < 9) return WheelVec.ZERO;
		return new WheelVec(m[0] * v.x + m[1] * v.y + m[2] * v.z, m[3] * v.x + m[4] * v.y + m[5] * v.z, m[6] * v.x + m[7] * v.y + m[8] * v.z);
	}

	public WheelVec toWorld(WheelVec shipPoint) {
		return com.add(rot.apply(shipPoint.sub(comShip)));
	}

	public WheelVec pointVelocity(WheelVec worldPoint) {
		return vel.add(omega.cross(worldPoint.sub(com)));
	}

	/** 世界点 → 船体系（船坞坐标）。 */
	public WheelVec toShip(WheelVec worldPoint) {
		return rot.unapply(worldPoint.sub(com)).add(comShip);
	}

	/** 世界方向 → 船体系方向。 */
	public WheelVec dirToShip(WheelVec worldDir) {
		return rot.unapply(worldDir);
	}

	/** 船体系方向 → 世界方向。 */
	public WheelVec dirToWorld(WheelVec shipDir) {
		return rot.apply(shipDir);
	}
}
