package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import java.util.concurrent.ConcurrentHashMap;

/**
 * EM-1 双体接触的跨船数据（顶层类，线程安全）：
 * <ul>
 *   <li>甲板船的物理线程快照（{@link VsDeckInducer} 每个物理步发布；飞机的 {@link VsWheelInducer} 读）；</li>
 *   <li>飞机投给甲板船的反作用力 / 力矩（飞机物理步累加，甲板船物理步取走施加——最迟晚一步）；</li>
 *   <li>"有接触"的船：2 s 内有过轮子压在甲板上的两艘船，QoS 自动冻结跳过它们（冻住一边另一边照开会把飞机甩掉）。</li>
 * </ul>
 */
public final class DeckRegistry {
	/** 快照超过这个年龄不用（甲板船卸载 / 物理停了）。 */
	public static final long STALE_NANOS = 250_000_000L;
	public static final long LINK_NANOS = 2_000_000_000L;

	private static final ConcurrentHashMap<Long, DeckSnapshot> SNAPSHOTS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, double[]> REACTIONS = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> LINKED = new ConcurrentHashMap<>();

	private DeckRegistry() {}

	public static void publish(long deckId, WheelBodyState state, long nanos) {
		if (deckId > 0 && state != null) SNAPSHOTS.put(deckId, new DeckSnapshot(state, nanos));
	}

	/** 甲板船当前快照；没有或过期返回 null（该轮本步不接地，不会拿船坞坐标当世界坐标用）。 */
	public static WheelBodyState snapshot(long deckId, long nowNanos) {
		DeckSnapshot s = deckId > 0 ? SNAPSHOTS.get(deckId) : null;
		return s == null || nowNanos - s.nanos() > STALE_NANOS ? null : s.state();
	}

	/** 飞机物理步：把作用在甲板船上的力（世界系，作用点 point）累加，力矩按甲板快照质心算。 */
	public static void addReaction(long deckId, WheelVec force, WheelVec point) {
		DeckSnapshot s = SNAPSHOTS.get(deckId);
		if (s == null || force == null || point == null || !force.finite()) return;
		WheelVec torque = point.sub(s.state().com()).cross(force);
		double[] acc = REACTIONS.computeIfAbsent(deckId, k -> new double[6]);
		synchronized (acc) {
			acc[0] += force.x; acc[1] += force.y; acc[2] += force.z;
			acc[3] += torque.x; acc[4] += torque.y; acc[5] += torque.z;
		}
	}

	/** 甲板船物理步：取走累计的反作用力 {fx,fy,fz,tx,ty,tz}；没有返回 null。 */
	public static double[] drainReaction(long deckId) {
		double[] acc = REACTIONS.get(deckId);
		if (acc == null) return null;
		synchronized (acc) {
			double[] out = acc.clone();
			java.util.Arrays.fill(acc, 0.0);
			return out;
		}
	}

	public static void link(long a, long b, long nowNanos) {
		if (a > 0) LINKED.put(a, nowNanos);
		if (b > 0) LINKED.put(b, nowNanos);
	}

	/** 这艘船 2 s 内有没有和别的船通过起落架 / 弹射器接触（QoS 自动冻结跳过）。 */
	public static boolean linked(long shipId) {
		Long t = shipId > 0 ? LINKED.get(shipId) : null;
		return t != null && System.nanoTime() - t < LINK_NANOS;
	}

	public static void forget(long shipId) {
		SNAPSHOTS.remove(shipId);
		REACTIONS.remove(shipId);
		LINKED.remove(shipId);
	}

	/** 关服清空（单人换存档时船 id 会重复，残留的反作用力不能施给新船）。 */
	public static void clear() {
		SNAPSHOTS.clear();
		REACTIONS.clear();
		LINKED.clear();
	}
}
