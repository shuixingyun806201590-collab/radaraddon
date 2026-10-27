package com.yourname.radaraddon.vehicle.catapult;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelFrame;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 一条弹射器的跨线程外壳（顶层类，纯 Java）。{@link CatapultShot} 不是线程安全的，全部调用经本类加锁：
 * <ul>
 *   <li>主线程（轨道起点段方块实体 = 弹射器本体）：挂钩 {@link #tryHook}、发令 {@link #fire}、READY / RETRACT 时推进梭车 {@link #stepMain}；
 *       机载雷达 HUD 与弹射控制台的操作只置请求位（{@link #requestHook} / {@link #requestFire} / {@link #requestUnhook} /
 *       {@link #requestSpeedStep}），由弹射器本体下一 tick 取走执行；</li>
 *   <li>物理线程（飞机的车轮 inducer）：挂钩后 {@link #stepPhysics} 每个物理步算弹射力，事件（RELEASE / FLYOFF / ABORT_* / HOLDBACK_SLIP / UNHOOK_LIFT）
 *       进队列，主线程 {@link #pollEvent} 取走提示玩家、扣储能。</li>
 * </ul>
 * 挂钩后物理线程超过 {@code staleSeconds} 没推进（飞机卸载 / 被冻结 / 前起落架拆了）→ 主线程脱钩或中止，梭车回位。
 */
public final class CatapultLink {
	/** 陆上弹射器（轨道不在船上）：甲板 = 世界，恒等变换、静止。 */
	public static final WheelBodyState WORLD_DECK = new WheelBodyState(WheelVec.ZERO, WheelVec.ZERO, WheelFrame.IDENTITY,
			WheelVec.ZERO, WheelVec.ZERO, 1.0e30);

	private final CatapultShot shot;
	/** 轨道所在船（0 = 世界）。 */
	private final long deckId;
	private volatile long aircraftId, noseKey;
	private volatile long lastPhysNanos;
	/** HOOKED 时前起落架连续没登记多久 s（主线程）。 */
	private double missing;
	/** 操作请求（HUD / 控制台置位，弹射器本体主线程取走）。hookFor：要挂的飞机（0 = 挂钩区里任意一架，−1 = 没有请求）。 */
	private volatile boolean fireRequested, unhookRequested;
	private volatile long hookFor = -1;
	private final java.util.concurrent.atomic.AtomicInteger speedSteps = new java.util.concurrent.atomic.AtomicInteger();
	/** 设定末速 m/s（弹射器本体写，HUD 同步读）。 */
	private volatile double endSpeed = CatapultTuning.END_SPEEDS[CatapultTuning.DEFAULT_SPEED_INDEX];
	private final ConcurrentLinkedQueue<String> events = new ConcurrentLinkedQueue<>();

	public CatapultLink(CatapultShot shot, long deckId) {
		this.shot = shot;
		this.deckId = Math.max(0, deckId);
	}

	public long deckId() { return deckId; }
	public double endSpeed() { return endSpeed; }
	public void setEndSpeed(double v) { if (Double.isFinite(v) && v > 0) endSpeed = v; }
	public long aircraftId() { return aircraftId; }
	public long noseKey() { return noseKey; }
	public double stroke() { return shot.stroke(); }

	public CatapultPhase phase() {
		synchronized (shot) {
			return shot.phase();
		}
	}

	/** 挂钩后（含张紧、行程）返回 true。 */
	public boolean engaged() {
		CatapultPhase p = phase();
		return p == CatapultPhase.HOOKED || p == CatapultPhase.TENSION || p == CatapultPhase.STROKE;
	}

	/** 弹射杆挂头已对正、坐进梭车（HOOKED 时弹射杆这才放下；张紧 / 行程中恒为 true）。 */
	public boolean seated() {
		synchronized (shot) {
			return shot.seated();
		}
	}

	/** 已连续对正够久，可以发令。 */
	public boolean seatReady() {
		synchronized (shot) {
			return shot.seatReady();
		}
	}

	/** 最近一步挂头离中线 m 与机头偏航 °（提示玩家"未对正"用）。 */
	public double lateral() {
		synchronized (shot) {
			return shot.lastLateral();
		}
	}

	public double yawDeg() {
		synchronized (shot) {
			return shot.lastYawDeg();
		}
	}

	public CatapultStatus status() {
		synchronized (shot) {
			return new CatapultStatus(shot.phase(), shot.shuttleS(), shot.shuttleV(), shot.accel(), shot.energyUsedJ(),
					shot.peakForce(), shot.meanForce(), shot.releaseSpeed(), shot.mass());
		}
	}

	/** 挂点（甲板本地）离起点多远 / 离中线多远（主线程粗筛候选用）。 */
	public double alongOf(WheelVec hookLocal) { return shot.alongOf(hookLocal); }
	public double lateralOf(WheelVec hookLocal) { return shot.lateralOf(hookLocal); }

	/** 主线程：挂点是否在挂钩区里（不改状态，给"停稳 1 s 再挂"计时用）。 */
	public boolean inHookZone(WheelBodyState air, WheelBodyState deck, WheelVec hookShip) {
		synchronized (shot) {
			return shot.phase() == CatapultPhase.READY && shot.inHookZone(air, deck, hookShip);
		}
	}

	/** 主线程：READY 时尝试挂钩（forwardShip = 飞机船体系机头方向，量偏航用）。 */
	public boolean tryHook(long aircraft, long nose, WheelBodyState air, WheelBodyState deck, WheelVec hookShip, WheelVec forwardShip,
			long nanos) {
		synchronized (shot) {
			if (!shot.tryHook(air, deck, hookShip, forwardShip)) return false;
			aircraftId = aircraft;
			noseKey = nose;
			lastPhysNanos = nanos;
			missing = 0;
			events.clear();
			return true;
		}
	}

	/** 主线程：发令（预检不过时状态不变）。 */
	public CatapultPreflight fire(double vEnd) {
		synchronized (shot) {
			return shot.fire(vEnd);
		}
	}

	/** 主线程：HOOKED 时脱钩（滑走 / 取消）。 */
	public void unhook() {
		synchronized (shot) {
			shot.unhook();
		}
	}

	/**
	 * 物理线程：挂钩后每个物理步推进一次；READY / RETRACT 返回 null（那时梭车由主线程推进）。
	 *
	 * @param deck 甲板快照；甲板船快照过期时传 null → 行程中立即中止
	 */
	public CatapultOutput stepPhysics(WheelBodyState air, WheelBodyState deck, boolean noseOnDeck, double dt, long nanos) {
		return stepPhysics(air, deck, noseOnDeck, true, dt, nanos);
	}

	/** 物理线程每步；{@code mainsOnDeck} = 前轮以外还有起落架压在甲板上（全离开 = 飞机已飞起 → 提前脱钩 FLYOFF）。 */
	public CatapultOutput stepPhysics(WheelBodyState air, WheelBodyState deck, boolean noseOnDeck, boolean mainsOnDeck, double dt,
			long nanos) {
		synchronized (shot) {
			CatapultPhase p = shot.phase();
			if (p == CatapultPhase.READY || p == CatapultPhase.RETRACT) return null;
			lastPhysNanos = nanos;
			CatapultOutput o = shot.step(air, deck, noseOnDeck, mainsOnDeck, dt);
			if (!o.event().isEmpty()) events.add(o.event());
			return o;
		}
	}

	/**
	 * 主线程每 tick：READY / RETRACT 推进梭车（制动 → 回位）；挂钩后物理线程停了 {@code staleSeconds} 以上 →
	 * HOOKED 脱钩，张紧 / 行程中止（事件 ABORT_DECK）。
	 */
	public void stepMain(double dt, long nanos, double staleSeconds) {
		synchronized (shot) {
			CatapultPhase p = shot.phase();
			if (p == CatapultPhase.READY || p == CatapultPhase.RETRACT) {
				shot.step(null, null, false, dt);
				return;
			}
			if ((nanos - lastPhysNanos) * 1e-9 <= staleSeconds) return;
			if (p == CatapultPhase.HOOKED) {
				shot.unhook();
				events.add("UNHOOK_STALE");
				return;
			}
			CatapultOutput o = shot.step(null, null, false, dt);
			if (!o.event().isEmpty()) events.add(o.event());
		}
	}

	/**
	 * 主线程每 tick：HOOKED 时被挂的前起落架这 tick 还登记着吗（收了 / 拆了 / 飞机滑走 / 甲板采样闪断）。
	 * 连续 {@link CatapultTuning#HOOK_LOST_SECONDS} 没登记才脱钩（R4：原来 2 tick 就脱，有人驾驶时一颠就掉），返回 true。
	 */
	public boolean notePresence(boolean present, double dt) {
		synchronized (shot) {
			if (shot.phase() != CatapultPhase.HOOKED || present) {
				missing = 0;
				return false;
			}
			missing += dt;
			if (missing < CatapultTuning.HOOK_LOST_SECONDS) return false;
			missing = 0;
			shot.unhook();
			return true;
		}
	}

	/** 主线程：轨道断了 / 控制台拆了 → HOOKED 脱钩，张紧 / 行程中止（事件 ABORT_DECK）。 */
	public void abort() {
		synchronized (shot) {
			CatapultPhase p = shot.phase();
			if (p == CatapultPhase.HOOKED) {
				shot.unhook();
			} else if (p == CatapultPhase.TENSION || p == CatapultPhase.STROKE) {
				CatapultOutput o = shot.step(null, null, false, 0.05);
				if (!o.event().isEmpty()) events.add(o.event());
			}
		}
	}

	public void requestFire() { fireRequested = true; }

	/** 取走发令请求（取一次就清）。 */
	public boolean consumeFireRequest() {
		boolean r = fireRequested;
		fireRequested = false;
		return r;
	}

	/** 请求立即挂钩（不等停稳计时）：aircraft = 指定飞机船 id，0 = 挂钩区里任意一架。 */
	public void requestHook(long aircraft) { hookFor = Math.max(0, aircraft); }

	/** 取走挂钩请求；没有返回 −1。 */
	public long consumeHookRequest() {
		long r = hookFor;
		hookFor = -1;
		return r;
	}

	public void requestUnhook() { unhookRequested = true; }

	public boolean consumeUnhookRequest() {
		boolean r = unhookRequested;
		unhookRequested = false;
		return r;
	}

	/** 末速换档请求（+1 / −1，可累加）。 */
	public void requestSpeedStep(int step) { speedSteps.addAndGet(step); }

	public int consumeSpeedSteps() { return speedSteps.getAndSet(0); }

	/** 主线程取一个事件；没有返回 null。 */
	public String pollEvent() { return events.poll(); }
}
