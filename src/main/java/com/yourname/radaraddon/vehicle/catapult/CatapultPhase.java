package com.yourname.radaraddon.vehicle.catapult;

/** 弹射器状态（顶层枚举；只用 if 比较，不 switch，避免合成类）。 */
public enum CatapultPhase {
	/** 梭车在起点，等前轮挂上。 */
	READY,
	/** 前轮已挂上，牵制杆锁住，等发令。 */
	HOOKED,
	/** 发令：推力斜升，牵制杆仍锁。 */
	TENSION,
	/** 行程中：闭环恒拖曳力。 */
	STROKE,
	/** 行程末端已脱钩，梭车制动后回位。 */
	RETRACT
}
