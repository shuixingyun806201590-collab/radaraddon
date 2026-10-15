package com.yourname.radaraddon.deadlystrike;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 机载 AGM 自动锁定：机头锥角内读秒，捕获后跟踪，超跟踪角脱锁重来。
 * 顶层类，禁止做成内部类型。
 */
public final class DsAgmLock {

	public static final int REASON_NONE = 0;
	public static final int REASON_NO_SIGNAL = 1;
	public static final int REASON_ACQUIRING = 2;
	public static final int REASON_HELD = 3;

	/** Past this range the pilot must release; leaving the old held flag freezes a lock. */
	public static final double LOCK_RANGE = 1200.0;

	private static final ConcurrentHashMap<Long, Long> TARGET = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Integer> TICKS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Boolean> LOCKED = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Integer> REASON = new ConcurrentHashMap<>();

	private DsAgmLock() {
	}

	public static void tick(long shipId, long targetId, double noseDeg, boolean hasRing, float detectPct, float echoQ,
			float acquireCone, float baseSec, float trackCone) {
		if (shipId <= 0L) {
			return;
		}
		if (targetId <= 0L) {
			clear(shipId);
			return;
		}
		long prev = TARGET.getOrDefault(shipId, 0L);
		if (prev != targetId) {
			TARGET.put(shipId, targetId);
			TICKS.put(shipId, 0);
			LOCKED.put(shipId, Boolean.FALSE);
			REASON.put(shipId, REASON_ACQUIRING);
		}
		double cone = acquireCone > 1.0 ? acquireCone : 45.0;
		double track = trackCone > 1.0 ? trackCone : 75.0;
		boolean locked = Boolean.TRUE.equals(LOCKED.get(shipId));
		if (locked) {
			if (noseDeg > track) {
				LOCKED.put(shipId, Boolean.FALSE);
				TICKS.put(shipId, 0);
				REASON.put(shipId, REASON_ACQUIRING);
			} else {
				REASON.put(shipId, REASON_HELD);
			}
			return;
		}
		double detect = Float.isFinite(detectPct) ? Math.max(0.0, detectPct / 100.0) : 0.0;
		double echo = Float.isFinite(echoQ) ? Math.max(0.0, echoQ) : 0.0;
		double q;
		if (!hasRing) {
			q = 1.0;
		} else if (detect <= 0.0 && echo <= 0.0) {
			REASON.put(shipId, REASON_NO_SIGNAL);
			return;
		} else {
			q = detect * Math.max(0.15, echo);
		}
		double sec = baseSec > 0.2 ? baseSec : 3.0;
		double qClamped = Math.max(sec / 22.0, Math.min(1.0, q));
		int need = Math.max(20, (int) Math.round((sec / qClamped) * 20.0));
		if (noseDeg <= cone) {
			int n = TICKS.getOrDefault(shipId, 0) + 1;
			TICKS.put(shipId, n);
			if (n >= need) {
				LOCKED.put(shipId, Boolean.TRUE);
				REASON.put(shipId, REASON_HELD);
			} else {
				REASON.put(shipId, REASON_ACQUIRING);
			}
		} else {
			TICKS.put(shipId, 0);
			REASON.put(shipId, REASON_ACQUIRING);
		}
	}

	public static int reason(long shipId) {
		return shipId > 0L ? REASON.getOrDefault(shipId, REASON_NONE) : REASON_NONE;
	}

	public static boolean releaseOutOfRange(long targetId, double range) {
		if (targetId <= 0L) {
			return false;
		}
		return !Double.isFinite(range) || range > LOCK_RANGE;
	}

	public static boolean held(long shipId) {
		return shipId > 0L && Boolean.TRUE.equals(LOCKED.get(shipId));
	}

	public static void clear(long shipId) {
		if (shipId <= 0L) {
			return;
		}
		TARGET.remove(shipId);
		TICKS.remove(shipId);
		LOCKED.remove(shipId);
		REASON.remove(shipId);
	}
}
