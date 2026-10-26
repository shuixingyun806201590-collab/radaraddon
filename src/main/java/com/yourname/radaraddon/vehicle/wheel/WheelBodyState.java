package com.yourname.radaraddon.vehicle.wheel;

/**
 * 物理线程读到的船体刚体状态（世界系）。顶层类，不可变。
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
}
