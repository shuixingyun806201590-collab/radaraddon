package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 一拍战术感知快照：只含本机航迹环与合法接触已给出的量，不读不可见真值。
 * 顶层类，勿写内部类型。
 */
public final class AcmTacticSense {

	public final long tick;
	public final long trackAge;
	public final double enemyHeadingDelta20;
	public final double ownSpeedBleed20;
	public final double enemyHorizSpeed;
	public final boolean inbound;
	public final boolean secondThreat;
	public final double leftClear2s;
	public final double rightClear2s;
	public final long shipId;

	public AcmTacticSense(long tick, long trackAge, double enemyHeadingDelta20, double ownSpeedBleed20,
						  double enemyHorizSpeed, boolean inbound, boolean secondThreat, double leftClear2s,
						  double rightClear2s, long shipId) {
		this.tick = tick;
		this.trackAge = trackAge;
		this.enemyHeadingDelta20 = enemyHeadingDelta20;
		this.ownSpeedBleed20 = ownSpeedBleed20;
		this.enemyHorizSpeed = enemyHorizSpeed;
		this.inbound = inbound;
		this.secondThreat = secondThreat;
		this.leftClear2s = leftClear2s;
		this.rightClear2s = rightClear2s;
		this.shipId = shipId;
	}

	/** 单测默认：航迹新鲜、敌平速足够、两侧空间相同、无紧急。 */
	public static AcmTacticSense idle(long tick) {
		return new AcmTacticSense(tick, 0L, 0.0, 0.0, 40.0, false, false, 1000.0, 1000.0, 1L);
	}

	public static AcmTacticSense idle() {
		return idle(0L);
	}

	public AcmTacticSense withHeadingDelta(double deg) {
		return new AcmTacticSense(tick, trackAge, deg, ownSpeedBleed20, enemyHorizSpeed, inbound, secondThreat,
				leftClear2s, rightClear2s, shipId);
	}

	public AcmTacticSense withBleed(double bleed) {
		return new AcmTacticSense(tick, trackAge, enemyHeadingDelta20, bleed, enemyHorizSpeed, inbound, secondThreat,
				leftClear2s, rightClear2s, shipId);
	}

	public AcmTacticSense withTrackAge(long age) {
		return new AcmTacticSense(tick, age, enemyHeadingDelta20, ownSpeedBleed20, enemyHorizSpeed, inbound,
				secondThreat, leftClear2s, rightClear2s, shipId);
	}

	public AcmTacticSense withInbound(boolean on) {
		return new AcmTacticSense(tick, trackAge, enemyHeadingDelta20, ownSpeedBleed20, enemyHorizSpeed, on,
				secondThreat, leftClear2s, rightClear2s, shipId);
	}

	public AcmTacticSense withSecond(boolean on) {
		return new AcmTacticSense(tick, trackAge, enemyHeadingDelta20, ownSpeedBleed20, enemyHorizSpeed, inbound, on,
				leftClear2s, rightClear2s, shipId);
	}

	public AcmTacticSense withClear(double left, double right) {
		return new AcmTacticSense(tick, trackAge, enemyHeadingDelta20, ownSpeedBleed20, enemyHorizSpeed, inbound,
				secondThreat, left, right, shipId);
	}

	public AcmTacticSense withShip(long id) {
		return new AcmTacticSense(tick, trackAge, enemyHeadingDelta20, ownSpeedBleed20, enemyHorizSpeed, inbound,
				secondThreat, leftClear2s, rightClear2s, id);
	}

	public AcmTacticSense withTick(long t) {
		return new AcmTacticSense(t, trackAge, enemyHeadingDelta20, ownSpeedBleed20, enemyHorizSpeed, inbound,
				secondThreat, leftClear2s, rightClear2s, shipId);
	}

	public AcmTacticSense withEnemyHoriz(double s) {
		return new AcmTacticSense(tick, trackAge, enemyHeadingDelta20, ownSpeedBleed20, s, inbound, secondThreat,
				leftClear2s, rightClear2s, shipId);
	}
}
