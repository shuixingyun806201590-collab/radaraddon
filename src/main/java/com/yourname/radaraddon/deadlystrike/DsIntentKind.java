package com.yourname.radaraddon.deadlystrike;

/**
 * 编程图输出的作战意图。顶层枚举。新种类只追加在末尾。
 */
public enum DsIntentKind {
	HOLD,
	ENGAGE,
	DEFEND,
	RTB,
	TURN,
	SPEED,
	CLIMB,
	DIVE,
	FACE,
	SEPARATE,
	FIRE_CLOSE,
	FIRE_FAR,
	FIRE_GUN,
	CHAFF,
	WAIT;

	public boolean motion() {
		return this == TURN || this == SPEED || this == CLIMB || this == DIVE
				|| this == FACE || this == SEPARATE || this == WAIT || this == CHAFF;
	}

	public boolean explicitFire() {
		return this == FIRE_CLOSE || this == FIRE_FAR || this == FIRE_GUN || this == CHAFF;
	}

	public boolean skipShipFire() {
		return this == HOLD || this == RTB || motion() || this == FIRE_GUN || this == CHAFF;
	}
}
