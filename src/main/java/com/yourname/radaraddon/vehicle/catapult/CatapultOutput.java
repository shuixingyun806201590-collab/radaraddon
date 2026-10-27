package com.yourname.radaraddon.vehicle.catapult;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/**
 * 弹射器一个物理步的输出（世界系）。顶层类，不可变。飞机受 {@code force}（作用在 {@code point}），甲板船受 −force（同一点）。
 *
 * @param force  作用在飞机弹射杆挂点上的力 N（拖曳 + 牵制 + 横向导向）
 * @param point  挂点（世界）
 * @param phase  本步结束后的状态
 * @param event  本步发生的事件："" / "RELEASE"（行程末端脱钩）/ "HOLDBACK_SLIP"（牵制杆超额定提前脱开）/
 *               "ABORT_LATERAL" / "ABORT_AIRBORNE" / "ABORT_DECK"
 */
public record CatapultOutput(WheelVec force, WheelVec point, CatapultPhase phase, String event) {
	public static final CatapultOutput NONE = new CatapultOutput(WheelVec.ZERO, WheelVec.ZERO, CatapultPhase.READY, "");
}
