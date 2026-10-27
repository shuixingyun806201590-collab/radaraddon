package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/**
 * 一只"放下且承重"的前起落架，可被弹射器挂钩（主线程，每 tick 由起落架方块实体登记）。顶层 record。
 *
 * @param aircraftId 飞机船 id
 * @param noseKey    前起落架方块在飞机船坞里的 {@code BlockPos.asLong}
 * @param hookShip   弹射杆挂点（飞机船坞坐标，前轮轮轴）
 * @param forwardShip 机头方向（飞机船坞坐标，前起落架朝向；量偏航、找弹射杆挂头用）
 * @param inducer    飞机的车轮 inducer（取物理线程最近一步的刚体状态）
 * @param gameTime   登记时的游戏刻
 */
public record CatapultHookCandidate(long aircraftId, long noseKey, WheelVec hookShip, WheelVec forwardShip, VsWheelInducer inducer,
		long gameTime) {
}
