package com.yourname.radaraddon.vehicle.wheel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * TR-6 G 每艘船一个碾压候选队列 + 主线程的冷却 / 待补速度。顶层类，纯 Java。
 * <p>
 * 线程：物理线程只调 {@link #forShip} 与 {@link #offer}（并发表，按方块坐标去重：同一格在一 tick 内多个物理步只留朝墙最快的那次；
 * 满 {@link TrackCrush#QUEUE_MAX} 条后新格丢掉）。其余方法只在服务端主线程（{@link TrackCrushService}）调：每 tick 取空队列、记冷却、
 * 存"下一 tick 补的速度"。船卸载 / 停服由主线程 {@link #forget} / {@link #clearAll} 整个清掉。
 */
public final class TrackCrushQueue {
	private static final ConcurrentHashMap<Long, TrackCrushQueue> QUEUES = new ConcurrentHashMap<>();

	public final long shipId;
	/** 物理线程写、主线程取：方块坐标键 → 候选。 */
	private final ConcurrentHashMap<Long, TrackCrushCandidate> pending = new ConcurrentHashMap<>();
	private final AtomicLong dropped = new AtomicLong();
	// ---- 以下只在主线程 ----
	/** 方块坐标键 → 冷却到哪个服务端 tick（不含）。 */
	private final HashMap<Long, Long> cooldown = new HashMap<>();
	/** 待补速度 {dx, dz, 接触点 x, y, z, 目标朝墙速度, 撞墙时朝墙速度}；null = 没有。 */
	private double[] impulse;
	private long impulseTick;
	private long checkedTick = Long.MIN_VALUE;

	private TrackCrushQueue(long shipId) {
		this.shipId = shipId;
	}

	// ---- 物理线程 ----

	/** 这艘船的队列（没有就建）。 */
	public static TrackCrushQueue forShip(long shipId) {
		return QUEUES.computeIfAbsent(shipId, TrackCrushQueue::new);
	}

	/** 入队；同一格已有就留朝墙更快的那条。满了（新格）返回 false。 */
	public boolean offer(TrackCrushCandidate c) {
		if (c == null) return false;
		long key = c.key();
		if (pending.size() >= TrackCrush.QUEUE_MAX && !pending.containsKey(key)) {
			dropped.incrementAndGet();
			return false;
		}
		pending.merge(key, c, TrackCrushQueue::faster);
		return true;
	}

	private static TrackCrushCandidate faster(TrackCrushCandidate a, TrackCrushCandidate b) {
		return b.vn() > a.vn() ? b : a;
	}

	// ---- 主线程 ----

	/** 当前所有船的队列（快照）。 */
	public static List<TrackCrushQueue> all() {
		return new ArrayList<>(QUEUES.values());
	}

	/** 船卸载 / 没了：整个丢掉（候选、冷却、待补速度）。 */
	public static void forget(long shipId) {
		QUEUES.remove(shipId);
	}

	/** 停服：全部清掉。 */
	public static void clearAll() {
		QUEUES.clear();
	}

	public static int shipCount() { return QUEUES.size(); }

	/** 取走本 tick 攒下的全部候选。 */
	public List<TrackCrushCandidate> drain() {
		List<TrackCrushCandidate> out = new ArrayList<>(pending.size());
		for (Long k : pending.keySet()) {
			TrackCrushCandidate c = pending.remove(k);
			if (c != null) out.add(c);
		}
		return out;
	}

	public int pendingCount() { return pending.size(); }

	public long dropped() { return dropped.get(); }

	/** 有候选或待补速度要处理。 */
	public boolean hasWork() { return !pending.isEmpty() || impulse != null; }

	public boolean cooling(long key, long tick) {
		Long until = cooldown.get(key);
		return until != null && tick < until;
	}

	public void cool(long key, long tick) {
		cooldown.put(key, tick + TrackCrush.COOLDOWN_TICKS);
	}

	/** 去掉到期的冷却；离现在超过一个冷却期的也去掉（服务端 tick 计数重来过，例如单人换存档）。 */
	public void prune(long tick) {
		cooldown.values().removeIf(until -> until <= tick || until - tick > TrackCrush.COOLDOWN_TICKS);
		if (impulse != null && impulseTick > tick) impulse = null;
	}

	public int coolingCount() { return cooldown.size(); }

	public double[] impulse() { return impulse; }

	public long impulseTick() { return impulseTick; }

	public void setImpulse(double[] value, long tick) {
		impulse = value;
		impulseTick = tick;
	}

	public void clearImpulse() { impulse = null; }

	/** 没活干时隔 every tick 才查一次船还在不在：到点（或从没查过 / tick 计数重来过）返回 true 并记下这次。 */
	public boolean dueCheck(long tick, int every) {
		if (checkedTick != Long.MIN_VALUE && tick >= checkedTick && tick - checkedTick < every) return false;
		checkedTick = tick;
		return true;
	}
}
