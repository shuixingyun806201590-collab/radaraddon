package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.catapult.CatapultLink;
import com.yourname.radaraddon.vehicle.catapult.CatapultOutput;
import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelControlBus;
import com.yourname.radaraddon.vehicle.wheel.WheelControls;
import com.yourname.radaraddon.vehicle.wheel.WheelFrame;
import com.yourname.radaraddon.vehicle.wheel.WheelSpec;
import com.yourname.radaraddon.vehicle.wheel.WheelStepResult;
import com.yourname.radaraddon.vehicle.wheel.WheelTuning;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vehicle.wheel.WheelVehicleSolver;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

/**
 * 车轮/起落架物理（VW-0/VW-1）：一船一个，挂在 VS 物理线程，每个物理子步按当时位姿算全部车轮的力。顶层类。
 * <p>
 * 只经 {@link VsPhysics#wheelController} 取得。用 {@code setAttachment}（不进存档）挂载：
 * VS 2.3 {@code ShipObjectServer.setAttachment} 放进非持久 attachedData 并加入 forceInducers；
 * 船卸载后消失，方块实体下一 tick 重新挂。
 * <p>
 * 线程：主线程写 {@link #putWheel}（不可变快照，含刹车/转向/收放/Create 驱动）；物理线程只读快照，
 * 只写 {@link #lastState}/{@link #lastResult}/{@link #lastKeys}（volatile，供主线程采样地形、动画与诊断）。
 * 红石汇总 {@link #bus()} 只在主线程用。我们不做驾驶：没有座椅/油门输入。
 * 船被 QoS / 手动冻结（static）时不施力（VS 也会丢弃 static 船上的力）。
 */
public final class VsWheelInducer implements ShipForcesInducer {
	private static final Map<Class<?>, Method[]> KINEMATICS = new ConcurrentHashMap<>();
	private static final AtomicLong ERRORS = new AtomicLong();

	private final transient ConcurrentHashMap<Long, WheelSpec> wheels = new ConcurrentHashMap<>();
	private final transient WheelVehicleSolver solver = new WheelVehicleSolver();
	private final transient WheelControlBus bus = new WheelControlBus();
	private transient volatile double massHint;
	private transient volatile long controlTick = Long.MIN_VALUE;
	private transient volatile WheelControls controls = WheelControls.NONE;
	/** 机载雷达 HUD 的起落架手柄（true = 收起）；与红石"收起"取或。附件不存盘，重进世界回到放下。 */
	private transient volatile boolean hudGearUp;
	/** HUD 刹车：按住期间客户端每 10 tick 续一次，到期（{@link #HUD_BRAKE_HOLD_TICKS} 没续）自动松开；停机刹车是锁存。 */
	public static final long HUD_BRAKE_HOLD_TICKS = 20;
	private transient volatile long hudBrakeUntil = Long.MIN_VALUE;
	private transient volatile boolean hudPark;
	private transient volatile WheelBodyState lastState;
	private transient volatile WheelStepResult lastResult;
	/** 与 {@link #lastResult} 各数组同序的轮子 key。 */
	private transient volatile long[] lastKeys = new long[0];
	private transient Vector3d prevPos;
	private transient long prevNanos;
	/** 本船 id（EM-1：反作用力 / QoS 关联要知道"谁站在谁上面"）。 */
	private transient volatile long shipId;

	public VsWheelInducer() {}

	@Nullable
	static VsWheelInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			VsWheelInducer existing = s.getAttachment(VsWheelInducer.class);
			if (existing != null) return existing;
			VsWheelInducer created = new VsWheelInducer();
			created.shipId = VsPhysics.shipId(ship);
			s.setAttachment(VsWheelInducer.class, created);
			return created;
		} catch (Throwable t) {
			logOnce("attach", t);
			return null;
		}
	}

	@Nullable
	static VsWheelInducer peek(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			return s.getAttachment(VsWheelInducer.class);
		} catch (Throwable t) {
			return null;
		}
	}

	// ---- 主线程 ----

	public void putWheel(WheelSpec spec) { if (spec != null) wheels.put(spec.key(), spec); }

	public void removeWheel(long key) {
		wheels.remove(key);
		bus.remove(key);
	}

	public int wheelCount() { return wheels.size(); }

	public WheelControlBus bus() { return bus; }

	/** 本 tick 全船红石汇总（每 tick 只算一次，所有轮子读同一份）。 */
	public WheelControls controls(long gameTime) {
		if (controlTick != gameTime) {
			controlTick = gameTime;
			WheelControls c = bus.resolve(gameTime);
			boolean hudBrake = hudPark || gameTime <= hudBrakeUntil;
			controls = (hudGearUp && !c.retract()) || (hudBrake && c.brake() < 1.0)
					? new WheelControls(c.retract() || hudGearUp, hudBrake ? 1.0 : c.brake(), c.steer()) : c;
		}
		return controls;
	}

	/** HUD 手柄切换（主线程），返回切换后是否为"收起"；下一 tick 生效。 */
	public boolean toggleHudGearUp() {
		hudGearUp = !hudGearUp;
		controlTick = Long.MIN_VALUE;
		return hudGearUp;
	}

	public boolean hudGearUp() { return hudGearUp; }

	/** HUD 刹车按住（续期）/ 松开（主线程）。 */
	public void hudBrake(boolean on, long gameTime) {
		hudBrakeUntil = on ? gameTime + HUD_BRAKE_HOLD_TICKS : Long.MIN_VALUE;
		controlTick = Long.MIN_VALUE;
	}

	/** HUD 停机刹车切换，返回切换后是否锁上。 */
	public boolean toggleHudPark() {
		hudPark = !hudPark;
		controlTick = Long.MIN_VALUE;
		return hudPark;
	}

	public void setMassHint(double mass) { if (mass > 0 && Double.isFinite(mass)) massHint = mass; }

	public double massHint() { return massHint; }

	/** 地面防收锁：上一物理步有轮子承重。 */
	public boolean weightOnWheels() {
		WheelStepResult r = lastResult;
		return r != null && r.contacts() > 0;
	}

	/** 上一物理步里这只轮子在结果数组中的下标；没有返回 −1。 */
	public int indexOf(long key) {
		long[] keys = lastKeys;
		for (int i = 0; i < keys.length; i++) if (keys[i] == key) return i;
		return -1;
	}

	@Nullable
	public WheelBodyState lastState() { return lastState; }

	@Nullable
	public WheelStepResult lastResult() { return lastResult; }

	// ---- 物理线程 ----

	@Override
	public void applyForces(PhysShip physShip) {
		if (physShip == null || wheels.isEmpty()) return;
		try {
			if (physShip.isStatic()) return;
			long now = System.nanoTime();
			WheelBodyState state = readState(physShip, now);
			if (state == null) return;
			lastState = state;
			WheelSpec[] specs = wheels.values().toArray(new WheelSpec[0]);
			java.util.Arrays.sort(specs, (a, b) -> Long.compare(a.key(), b.key()));
			// EM-1：站在别的船甲板上的轮子取该船本物理步的快照（没有 / 过期 → 该轮本步不接地）
			WheelBodyState[] decks = null;
			for (int i = 0; i < specs.length; i++) {
				if (specs[i].deckId() <= 0) continue;
				if (decks == null) decks = new WheelBodyState[specs.length];
				decks[i] = DeckRegistry.snapshot(specs[i].deckId(), now);
			}
			WheelStepResult r = solver.step(state, specs, decks, WheelTuning.PHYS_DT, now);
			if (decks != null) {
				// 反作用力：甲板船受 −轮力（作用在接地点），由它自己的 VsDeckInducer 施加
				for (int i = 0; i < specs.length; i++) {
					WheelVec wf = r.wheelForce()[i];
					if (decks[i] == null || (wf.x == 0 && wf.y == 0 && wf.z == 0)) continue;
					DeckRegistry.addReaction(specs[i].deckId(), wf.mul(-1), r.wheelPoint()[i]);
					DeckRegistry.link(shipId, specs[i].deckId(), now);
				}
			}
			long[] keys = new long[specs.length];
			for (int i = 0; i < specs.length; i++) keys[i] = specs[i].key();
			lastKeys = keys;
			lastResult = r;
			WheelVec f = r.force(), t = r.torque();
			// EM-1 P2：挂在弹射器上 → 弹射杆力（加在前轮挂点），等大反向给轨道所在船
			CatapultLink cat = CatapultLinks.get(shipId);
			if (cat != null) {
				WheelVec[] ct = catapult(cat, state, specs, r, now);
				if (ct != null) {
					f = f.add(ct[0]);
					t = t.add(ct[1]);
				}
			}
			if (f.x != 0 || f.y != 0 || f.z != 0) physShip.applyInvariantForce(new Vector3d(f.x, f.y, f.z));
			if (t.x != 0 || t.y != 0 || t.z != 0) physShip.applyInvariantTorque(new Vector3d(t.x, t.y, t.z));
		} catch (Throwable t) {
			logOnce("applyForces", t);
		}
	}

	/**
	 * 弹射器一步：前轮是否压在甲板上取本步求解结果；轨道在船上就用该船本步快照（过期 → 传 null，行程中中止），
	 * 在陆上用世界恒等快照。返回 {力, 对本船质心的力矩}（世界系）；没有力返回 null。
	 */
	@Nullable
	private WheelVec[] catapult(CatapultLink cat, WheelBodyState state, WheelSpec[] specs, WheelStepResult r, long now) {
		boolean nose = false;
		for (int i = 0; i < specs.length && i < r.compression().length; i++) {
			if (specs[i].key() == cat.noseKey()) {
				nose = r.compression()[i] > 0;
				break;
			}
		}
		long deckId = cat.deckId();
		WheelBodyState deck = deckId > 0 ? DeckRegistry.snapshot(deckId, now) : CatapultLink.WORLD_DECK;
		CatapultOutput o = cat.stepPhysics(state, deck, nose, WheelTuning.PHYS_DT, now);
		if (o == null) return null;
		if (deckId > 0) DeckRegistry.link(shipId, deckId, now);  // 挂着就算接触：QoS 不单独冻住任一边
		WheelVec force = o.force();
		if (!force.finite() || (force.x == 0 && force.y == 0 && force.z == 0)) return null;
		if (deckId > 0) DeckRegistry.addReaction(deckId, force.mul(-1), o.point());
		return new WheelVec[]{force, o.point().sub(state.com()).cross(force)};
	}

	@Nullable
	private WheelBodyState readState(PhysShip physShip, long now) {
		ShipTransform tf = physShip.getTransform();
		if (tf == null) return null;
		Vector3dc p = tf.getPositionInWorld(), ps = tf.getPositionInShip();
		Quaterniondc q = tf.getShipToWorldRotation();
		if (p == null || ps == null || q == null) return null;
		Vector3dc[] vw = kinematics(physShip);
		WheelVec vel, omega;
		if (vw != null) {
			vel = new WheelVec(vw[0].x(), vw[0].y(), vw[0].z());
			omega = new WheelVec(vw[1].x(), vw[1].y(), vw[1].z());
		} else {
			// 读不到 PoseVel：线速度用差分，角速度置零（阻尼偏弱，但不会发散）
			double dt = prevPos == null ? 0 : (now - prevNanos) * 1e-9;
			vel = dt > 1e-4 && dt < 0.25
					? new WheelVec((p.x() - prevPos.x) / dt, (p.y() - prevPos.y) / dt, (p.z() - prevPos.z) / dt)
					: WheelVec.ZERO;
			omega = WheelVec.ZERO;
		}
		prevPos = new Vector3d(p);
		prevNanos = now;
		double mass = mass(physShip);
		if (!(mass > 0)) return null;
		return new WheelBodyState(new WheelVec(p.x(), p.y(), p.z()), new WheelVec(ps.x(), ps.y(), ps.z()),
				WheelFrame.fromQuaternion(q.x(), q.y(), q.z(), q.w()), vel, omega, mass);
	}

	/** VS 2.3 {@code PhysShipImpl.getPoseVel()} → {@code getVel()/getOmega()}；接口未导出，反射并缓存。 */
	@Nullable
	static Vector3dc[] kinematics(PhysShip physShip) {
		Method[] m = KINEMATICS.computeIfAbsent(physShip.getClass(), VsWheelInducer::resolveKinematics);
		if (m.length < 3) return null;
		try {
			Object pv = m[0].invoke(physShip);
			if (pv == null) return null;
			Object v = m[1].invoke(pv), w = m[2].invoke(pv);
			return v instanceof Vector3dc a && w instanceof Vector3dc b ? new Vector3dc[]{a, b} : null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	private static Method[] resolveKinematics(Class<?> type) {
		try {
			Method pose = type.getMethod("getPoseVel");
			Class<?> pv = pose.getReturnType();
			return new Method[]{pose, pv.getMethod("getVel"), pv.getMethod("getOmega")};
		} catch (ReflectiveOperationException | RuntimeException e) {
			logOnce("PoseVel", e);
			return new Method[0];
		}
	}

	private double mass(PhysShip physShip) {
		return massOf(physShip, massHint);
	}

	/** VS 2.3 {@code PhysShipImpl.getInertia().getShipMass()}（反射）；读不到用 fallback。 */
	static double massOf(PhysShip physShip, double fallback) {
		try {
			Method inertia = ReflectCache.publicMethod(physShip.getClass(), "getInertia");
			Object in = inertia == null ? null : inertia.invoke(physShip);
			Method shipMass = in == null ? null : ReflectCache.publicMethod(in.getClass(), "getShipMass");
			Object m = shipMass == null ? null : shipMass.invoke(in);
			if (m instanceof Number n && n.doubleValue() > 0) return n.doubleValue();
		} catch (ReflectiveOperationException | RuntimeException ignored) {
		}
		return fallback;
	}

	private static void logOnce(String where, Throwable t) {
		if (ERRORS.getAndIncrement() < 5) {
			System.err.println("[RadarWheel] " + where + " failed: " + t);
		}
	}
}
