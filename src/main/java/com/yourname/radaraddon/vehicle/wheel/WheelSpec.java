package com.yourname.radaraddon.vehicle.wheel;

/**
 * 一只轮子的安装数据（船体系 = 船坞坐标）。顶层类，不可变；由方块实体每 tick 刷新。
 *
 * @param key          方块坐标 long，一只轮子一个
 * @param anchorShip   减振器挂点（方块中心，船坞坐标）
 * @param forwardShip  车头方向（船体系单位向量，水平）
 * @param radius       轮半径（m）
 * @param travel       悬挂行程（m）
 * @param driven       是否驱动轮
 * @param ground       脚下地形条带（可为 null = 尚未采样）
 * @param parked       该轮红石驻车
 * @param refreshNanos 最近一次刷新时间
 */
public record WheelSpec(long key, WheelVec anchorShip, WheelVec forwardShip, double radius, double travel,
		boolean driven, WheelGround ground, boolean parked, long refreshNanos) {
}
