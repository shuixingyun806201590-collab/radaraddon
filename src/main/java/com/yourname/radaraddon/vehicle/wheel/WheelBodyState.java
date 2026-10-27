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
 */
public record WheelBodyState(WheelVec com, WheelVec comShip, WheelFrame rot, WheelVec vel, WheelVec omega, double mass) {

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
