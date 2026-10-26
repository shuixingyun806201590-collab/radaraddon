package com.yourname.radaraddon.vehicle.wheel;

/**
 * 一只轮子的安装数据 + 本 tick 控制量（船体系 = 船坞坐标）。顶层类，不可变；由方块实体每 tick 刷新。
 *
 * @param key          方块坐标 long，一只轮子一个
 * @param anchorShip   减振器挂点（方块中心，船坞坐标）
 * @param forwardShip  车头方向（船体系单位向量，水平）
 * @param kind         轮子种类（半径、行程、阻尼比、能否转向/刹车/收放）
 * @param ground       脚下地形条带（可为 null = 尚未采样）
 * @param cmd          刹车/转向/收放/Create 驱动
 * @param refreshNanos 最近一次刷新时间
 */
public record WheelSpec(long key, WheelVec anchorShip, WheelVec forwardShip, WheelKind kind, WheelGround ground,
		WheelCommand cmd, long refreshNanos) {

	public WheelSpec {
		if (kind == null) kind = WheelKind.STANDARD;
		if (cmd == null) cmd = WheelCommand.FREE;
	}

	public double radius() { return kind.radius; }

	public double travel() { return kind.travel; }
}
