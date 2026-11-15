package com.yourname.radaraddon.vehicle.wheel;

/**
 * GT-1 巨型履带部件种类（art/track/giant.py FOOT 同值）：沿履带 {@link #along} 格 × 高 {@link #up} 格 × 宽 {@link #WIDTH} 格。
 * 部件格号 part = (a × up + b) × WIDTH + c（a 沿 FACING、b 向上、c 沿 FACING 顺时针那侧），根格 part 0。
 */
public enum GiantKind {
	SPROCKET("sprocket", 3, 3, 1500.0),
	IDLER("idler", 3, 3, 1500.0),
	ROAD("road", 2, 2, 1500.0),
	SUSP("suspension", 2, 1, 1000.0);

	public static final int WIDTH = 4, MAX_PARTS = 36;

	public final String id;
	public final int along, up;
	/** VS 方块质量 kg（每格）：极重。 */
	public final double massPerBlock;

	GiantKind(String id, int along, int up, double massPerBlock) {
		this.id = id;
		this.along = along;
		this.up = up;
		this.massPerBlock = massPerBlock;
	}

	public int parts() {
		return along * up * WIDTH;
	}

	public int a(int part) {
		return part / (up * WIDTH);
	}

	public int b(int part) {
		return part / WIDTH % up;
	}

	public int c(int part) {
		return part % WIDTH;
	}

	public int part(int a, int b, int c) {
		return (a * up + b) * WIDTH + c;
	}

	public boolean wheel() {
		return this != SUSP;
	}

	/**
	 * GT-1 R3（用户 11-15「这个坡都上不去」）：第 part 格在 VS 物理里当空气（船体不拿它跟地形碰；原版实体碰撞 / 质量不变）。负重轮静载时
	 * 履带底 = 部件底，方块底正好贴地；端轮最下一排的底正好 1 格高。VS 船体按整格方块碰撞，1 格台阶直接顶在这些方块的竖直面上，越障斜坡
	 * （接地外形 + 台阶辅助）根本用不上 → 这几格交给车轮物理托（同普通履带：方块悬在履带底上方）；悬挂、端轮上两排照旧碰。
	 */
	public boolean noShipCollision(int part) {
		return this == ROAD || (wheel() && b(part) == 0);
	}

	/** 履带中线半径 px（art/track/giant.py SPR_R / ROAD_R）：外表面正好到部件边。 */
	public double beltR() {
		return this == ROAD ? 16.0 - GiantGeom.T / 2 : this == SUSP ? 0.0 : 24.0 - GiantGeom.T / 2;
	}

	/** 轮缘半径 px（= 履带内面，轮子按它滚）。 */
	public double rimR() {
		return this == ROAD ? beltR() - GiantGeom.T / 2 - 0.2 : beltR() - GiantGeom.T / 2 - 0.3;
	}
}
