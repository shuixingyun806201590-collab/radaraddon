package com.yourname.radaraddon.vehicle.arrest;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/**
 * 阻拦索一个物理步的输出（世界系）。顶层类，不可变。飞机受 {@code force}（作用在钩尖 {@code point}）；
 * 甲板船在两个滑轮座受 {@code reactA}（作用在 {@code pointA}）与 {@code reactB}（{@code pointB}），三者之和为零。
 *
 * @param event 本步事件："" / "TRAP"（停住）/ "PARTED"（拉到底崩断）/ "RELEASE"（松脱）/ "ABORT_DECK"
 */
public record ArrestOutput(WheelVec force, WheelVec point, WheelVec reactA, WheelVec pointA, WheelVec reactB, WheelVec pointB,
		ArrestPhase phase, String event) {

	public boolean hasForce() {
		return force.x != 0 || force.y != 0 || force.z != 0;
	}
}
