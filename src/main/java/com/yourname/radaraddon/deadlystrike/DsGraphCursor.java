package com.yourname.radaraddon.deadlystrike;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 顺序游标：有 WAIT / COOLDOWN / GOTO 的图按船记住当前砖和到期 tick。
 * 顶层类，禁止做成内部 record。
 */
public final class DsGraphCursor {

	private static final ConcurrentHashMap<Long, Integer> NODE = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> WAIT_UNTIL = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Integer> WAIT_NODE = new ConcurrentHashMap<>();

	private DsGraphCursor() {
	}

	public static int nodeOf(long shipId) {
		return nodeOf(shipId, 0);
	}

	public static int nodeOf(long shipId, int chain) {
		if (shipId <= 0L) {
			return -1;
		}
		Integer id = NODE.get(key(shipId, chain));
		return id == null ? -1 : id;
	}

	public static void setNode(long shipId, int nodeId) {
		setNode(shipId, 0, nodeId);
	}

	public static void setNode(long shipId, int chain, int nodeId) {
		if (shipId <= 0L) {
			return;
		}
		NODE.put(key(shipId, chain), nodeId);
	}

	/**
	 * @return true 仍在等待（含刚开始的这一拍）
	 */
	public static boolean waiting(long shipId, int nodeId, long now, int ticks) {
		return waiting(shipId, 0, nodeId, now, ticks);
	}

	public static boolean waiting(long shipId, int chain, int nodeId, long now, int ticks) {
		if (shipId <= 0L) {
			return false;
		}
		long k = key(shipId, chain);
		int waitTicks = Math.max(1, ticks);
		Integer held = WAIT_NODE.get(k);
		if (held == null || held != nodeId) {
			WAIT_NODE.put(k, nodeId);
			WAIT_UNTIL.put(k, now + waitTicks);
			return true;
		}
		Long until = WAIT_UNTIL.get(k);
		if (until == null || now >= until) {
			WAIT_NODE.remove(k);
			WAIT_UNTIL.remove(k);
			return false;
		}
		return true;
	}

	public static void clear(long shipId) {
		if (shipId <= 0L) {
			return;
		}
		for (int c = 0; c < DsGraphNode.MAX_FAN; c++) {
			long k = key(shipId, c);
			NODE.remove(k);
			WAIT_UNTIL.remove(k);
			WAIT_NODE.remove(k);
		}
		DsVarStore.clear(shipId);
	}

	private static long key(long shipId, int chain) {
		if (chain <= 0) {
			return shipId;
		}
		return shipId ^ ((long) (chain + 1) << 44);
	}
}
