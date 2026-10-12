package com.yourname.radaraddon.deadlystrike;

/**
 * 编程图一帧输出。targetShipId=0 表示交给核自己选。
 */
public final class DsIntent {

	public final DsIntentKind kind;
	public final long targetShipId;
	public final int arg0;
	public final float argVal;
	public final int arg1;

	public DsIntent(DsIntentKind kind, long targetShipId) {
		this(kind, targetShipId, 0, 0.0f, 0);
	}

	public DsIntent(DsIntentKind kind, long targetShipId, int arg0, float argVal) {
		this(kind, targetShipId, arg0, argVal, 0);
	}

	public DsIntent(DsIntentKind kind, long targetShipId, int arg0, float argVal, int arg1) {
		this.kind = kind == null ? DsIntentKind.HOLD : kind;
		this.targetShipId = targetShipId;
		this.arg0 = arg0;
		this.argVal = Float.isFinite(argVal) ? argVal : 0.0f;
		this.arg1 = arg1;
	}

	public static DsIntent hold() {
		return new DsIntent(DsIntentKind.HOLD, 0L);
	}

	public static DsIntent engage(long targetShipId) {
		return new DsIntent(DsIntentKind.ENGAGE, targetShipId);
	}

	public static DsIntent defend() {
		return new DsIntent(DsIntentKind.DEFEND, 0L);
	}

	public static DsIntent rtb() {
		return new DsIntent(DsIntentKind.RTB, 0L);
	}
}
