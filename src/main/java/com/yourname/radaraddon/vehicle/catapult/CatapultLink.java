package com.yourname.radaraddon.vehicle.catapult;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelFrame;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 一条弹射器的跨线程外壳（顶层类，纯 Java）。{@link CatapultShot} 不是线程安全的，全部调用经本类加锁：
 * <ul>
 *   <li>主线程（控制台方块实体）：挂钩 {@link #tryHook}、发令 {@link #fire}、READY / RETRACT 时推进梭车 {@link #stepMain}；</li>
 *   <li>物理线程（飞机的车轮 inducer）：挂钩后 {@link #stepPhysics} 每个物理步算弹射力，事件（RELEASE / ABORT_* / HOLDBACK_SLIP）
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
	/** 飞行员 HUD 弹射键（任意线程置位，控制台主线程取走）。 */
	private volatile boolean fireRequested;
	private final ConcurrentLinkedQueue<String> events = new ConcurrentLinkedQueue<>();

	public CatapultLink(CatapultShot shot, long deckId) {
		this.shot = shot;
		this.deckId = Math.max(0, deckId);
	}

	public long deckId() { return deckId; }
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

	/** 主线程：READY 时尝试挂钩。 */
	public boolean tryHook(long aircraft, long nose, WheelBodyState air, WheelBodyState deck, WheelVec hookShip, long nanos) {
		synchronized (shot) {
			if (!shot.tryHook(air, deck, hookShip)) return false;
			aircraftId = aircraft;
			noseKey = nose;
			lastPhysNanos = nanos;
			events.clear();
			return true;
		}
	}

	/** 主线程：发令（预检不过时状态不变）。 */
	public CatapultPreflight fire(double vEnd, double energyJ) {
		synchronized (shot) {
			return shot.fire(vEnd, energyJ);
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
		synchronized (shot) {
			CatapultPhase p = shot.phase();
			if (p == CatapultPhase.READY || p == CatapultPhase.RETRACT) return null;
			lastPhysNanos = nanos;
			CatapultOutput o = shot.step(air, deck, noseOnDeck, dt);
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

	/** 取走 HUD 发令请求（取一次就清）。 */
	public boolean consumeFireRequest() {
		boolean r = fireRequested;
		fireRequested = false;
		return r;
	}

	/** 主线程取一个事件；没有返回 null。 */
	public String pollEvent() { return events.poll(); }
}
