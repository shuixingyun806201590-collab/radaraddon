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
 * @param deckId       地形条带所在的"甲板船" id（EM-1）：0 = 世界地面（条带为世界系）；&gt; 0 = 站在这艘船上，
 *                     条带在那艘船的船坞坐标里，物理线程用该船快照把接地变换到世界并按相对速度算
 * @param tune         TU-1 调校（抓地 / 刹车力 / 硬度 / 汽车胎预载）；null = {@link WheelTune#DEFAULT}
 */
public record WheelSpec(long key, WheelVec anchorShip, WheelVec forwardShip, WheelKind kind, WheelGround ground,
		WheelCommand cmd, long refreshNanos, long deckId, WheelTune tune) {

	public WheelSpec {
		if (kind == null) kind = WheelKind.STANDARD;
		if (cmd == null) cmd = WheelCommand.FREE;
		if (deckId < 0) deckId = 0;
		if (tune == null) tune = WheelTune.DEFAULT;
	}

	public WheelSpec(long key, WheelVec anchorShip, WheelVec forwardShip, WheelKind kind, WheelGround ground,
			WheelCommand cmd, long refreshNanos, long deckId) {
		this(key, anchorShip, forwardShip, kind, ground, cmd, refreshNanos, deckId, WheelTune.DEFAULT);
	}

	public WheelSpec(long key, WheelVec anchorShip, WheelVec forwardShip, WheelKind kind, WheelGround ground,
			WheelCommand cmd, long refreshNanos) {
		this(key, anchorShip, forwardShip, kind, ground, cmd, refreshNanos, 0L, WheelTune.DEFAULT);
	}

	/** 同一只轮子换一份控制量（甲板 id、地形条带、调校不变）。 */
	public WheelSpec withCmd(WheelCommand next) {
		return new WheelSpec(key, anchorShip, forwardShip, kind, ground, next, refreshNanos, deckId, tune);
	}

	/** 同一只轮子换一份调校（测试 / 台架用；游戏里方块实体每 tick 建新的）。 */
	public WheelSpec withTune(WheelTune next) {
		return new WheelSpec(key, anchorShip, forwardShip, kind, ground, cmd, refreshNanos, deckId, next);
	}

	/** 接地半径：种类半径；WD-1 爆胎（{@link WheelCommand#WHEEL_FLAT}）按瘪了的半径（× {@link WheelTuning#FLAT_RADIUS}）。 */
	public double radius() { return (cmd.track() & WheelCommand.WHEEL_FLAT) != 0 ? kind.radius * WheelTuning.FLAT_RADIUS : kind.radius; }

	public double travel() { return kind.travel; }
}
