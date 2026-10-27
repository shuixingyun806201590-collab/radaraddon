package com.yourname.radaraddon.vehicle.arrest;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelFrame;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 一根阻拦索的跨线程外壳（顶层类，纯 Java）。{@link ArrestShot} 不是线程安全的，全部调用经本类加锁：
 * <ul>
 *   <li>主线程（主滑轮座方块实体 = 阻拦机）：{@link #stepMain}（收回 / 换索 / 看门狗）、设置拉出长度与启用；</li>
 *   <li>物理线程（飞机的车轮 inducer 里的 {@link TailhookRuntime}）：{@link #tryCatch} 判钩、钩住后 {@link #stepPhysics} 每步算力；
 *       事件（CATCH / TRAP / PARTED / RELEASE / ABORT_*）进队列，主线程 {@link #pollEvent} 取走提示。</li>
 * </ul>
 * 钩住后物理线程超过 {@code staleSeconds} 没推进（飞机卸载 / 被冻结 / 尾钩拆了）→ 主线程松脱。
 */
public final class ArrestLink {
	/** 陆上阻拦索（不在船上）：甲板 = 世界，恒等变换、静止。 */
	public static final WheelBodyState WORLD_DECK = new WheelBodyState(WheelVec.ZERO, WheelVec.ZERO, WheelFrame.IDENTITY,
			WheelVec.ZERO, WheelVec.ZERO, 1.0e30);

	private final ArrestShot shot;
	/** 钢索所在船（0 = 世界，看 {@link #worldKey}）。 */
	private final long deckId, worldKey;
	private volatile long aircraftId, hookKey;
	private volatile long lastPhysNanos;
	private volatile boolean alive = true;
	private volatile int wireNo = 1;
	private final ConcurrentLinkedQueue<String> events = new ConcurrentLinkedQueue<>();

	public ArrestLink(ArrestShot shot, long deckId, long worldKey) {
		this.shot = shot;
		this.deckId = Math.max(0, deckId);
		this.worldKey = worldKey;
	}

	public long deckId() { return deckId; }
	public long worldKey() { return worldKey; }
	public long aircraftId() { return aircraftId; }
	public long hookKey() { return hookKey; }
	public int wireNo() { return wireNo; }
	public void setWireNo(int n) { wireNo = Math.max(1, n); }
	/** 主滑轮座注销后为 false（物理线程手里的旧引用不再判钩）。 */
	public boolean alive() { return alive; }
	public void kill() {
		alive = false;
		abort();
	}

	public ArrestPhase phase() {
		synchronized (shot) {
			return shot.phase();
		}
	}

	public boolean engaged() {
		synchronized (shot) {
			return shot.engaged();
		}
	}

	/** 甲板本地的不可变几何（建好后不变，不加锁）。 */
	public WheelVec a() { return shot.a(); }
	public WheelVec b() { return shot.b(); }
	public double deckY() { return shot.deckY(); }
	public double span() { return shot.span(); }

	public boolean inArea(WheelVec local) {
		synchronized (shot) {
			return shot.inArea(local);
		}
	}

	public ArrestStatus status() {
		synchronized (shot) {
			return new ArrestStatus(shot.phase(), shot.armed(), shot.runout(), shot.runoutNow(), shot.speedNow(), shot.tension(),
					shot.lastV0(), shot.lastRunout(), shot.lastPeakG(), shot.lastPeakLoad(), shot.lastOffset(), shot.lastTime(), shot.lastReason(),
					shot.vertex(), shot.retractLeft(), shot.partLeft());
		}
	}

	public void setRunout(double m) {
		synchronized (shot) {
			shot.setRunout(m);
		}
	}

	public void setArmed(boolean on) {
		synchronized (shot) {
			shot.setArmed(on);
		}
	}

	/** 物理线程：判钩（READY 才会钩住）。返回同 {@link ArrestShot#tryCatch}。 */
	public String tryCatch(long aircraft, long hook, WheelBodyState air, WheelBodyState deck, WheelVec tipShip, WheelVec prevLocal,
			WheelVec nowLocal, long nanos) {
		if (!alive) return "NONE";
		synchronized (shot) {
			String r = shot.tryCatch(air, deck, tipShip, prevLocal, nowLocal);
			if (r.isEmpty()) {
				aircraftId = aircraft;
				hookKey = hook;
				lastPhysNanos = nanos;
				events.add("CATCH");
			} else {
				shot.noteMiss(r);
			}
			return r;
		}
	}

	/** 物理线程：钩住后每步；没钩住返回 null。 */
	public ArrestOutput stepPhysics(WheelBodyState air, WheelBodyState deck, WheelVec tipShip, double dt, long nanos) {
		synchronized (shot) {
			if (!shot.engaged()) return null;
			lastPhysNanos = nanos;
			ArrestOutput o = shot.step(air, deck, tipShip, dt);
			if (!o.event().isEmpty()) events.add(o.event());
			return o;
		}
	}

	/** 物理线程：这架飞机收起尾钩（停住后才松得开）。 */
	public void hookRaised() {
		synchronized (shot) {
			if (shot.hookRaised()) events.add("RELEASE");
		}
	}

	/** 主线程每 tick：收回 / 换索；钩住后物理线程停了 {@code staleSeconds} 以上 → 松脱（ABORT_STALE）。 */
	public void stepMain(double dt, long nanos, double staleSeconds) {
		synchronized (shot) {
			if (!shot.engaged()) {
				shot.stepMain(dt);
				return;
			}
			if ((nanos - lastPhysNanos) * 1e-9 > staleSeconds) {
				shot.abort();
				events.add("ABORT_STALE");
			}
		}
	}

	/** 主线程：滑轮座拆了 / 配对变了 → 钩住中立即零力松脱。 */
	public void abort() {
		synchronized (shot) {
			if (shot.engaged()) {
				shot.abort();
				events.add("ABORT_DECK");
			}
		}
	}

	/** 主线程取一个事件；没有返回 null。 */
	public String pollEvent() { return events.poll(); }
}
