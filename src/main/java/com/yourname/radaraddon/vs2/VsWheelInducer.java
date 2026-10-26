package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelFrame;
import com.yourname.radaraddon.vehicle.wheel.WheelInput;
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
 * 车轮物理（VW-0）：一船一个，挂在 VS 物理线程，每个物理子步按当时位姿算全部车轮的力。顶层类。
 * <p>
 * 只经 {@link VsPhysics#wheelController} 取得。用 {@code setAttachment}（不进存档）挂载：
 * VS 2.3 {@code ShipObjectServer.setAttachment} 放进非持久 attachedData 并加入 forceInducers；
 * 船卸载后消失，方块实体下一 tick 重新挂。
 * <p>
 * 线程：主线程写 {@link #putWheel}/{@link #setInput}（不可变快照）；物理线程只读快照，
 * 只写 {@link #lastState}/{@link #lastResult}（volatile，供主线程采样地形与诊断）。
 * 船被 QoS / 手动冻结（static）时不施力（VS 也会丢弃 static 船上的力）。
 */
public final class VsWheelInducer implements ShipForcesInducer {
	private static final Map<Class<?>, Method[]> KINEMATICS = new ConcurrentHashMap<>();
	private static final AtomicLong ERRORS = new AtomicLong();

	private final transient ConcurrentHashMap<Long, WheelSpec> wheels = new ConcurrentHashMap<>();
	private final transient WheelVehicleSolver solver = new WheelVehicleSolver();
	private transient volatile WheelInput input = WheelInput.NEUTRAL;
	private transient volatile double massHint;
	private transient volatile long inputTick = Long.MIN_VALUE;
	private transient volatile WheelBodyState lastState;
	private transient volatile WheelStepResult lastResult;
	private transient Vector3d prevPos;
	private transient long prevNanos;

	public VsWheelInducer() {}

	@Nullable
	static VsWheelInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			VsWheelInducer existing = s.getAttachment(VsWheelInducer.class);
			if (existing != null) return existing;
			VsWheelInducer created = new VsWheelInducer();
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

	public void removeWheel(long key) { wheels.remove(key); }

	public int wheelCount() { return wheels.size(); }

	public void setInput(WheelInput in) { input = in == null ? WheelInput.NEUTRAL : in; }

	public WheelInput input() { return input; }

	public void setMassHint(double mass) { if (mass > 0 && Double.isFinite(mass)) massHint = mass; }

	/** 每个游戏 tick 只让一只轮子收集驾驶输入。 */
	public boolean claimInputTick(long gameTime) {
		if (inputTick == gameTime) return false;
		inputTick = gameTime;
		return true;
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
			WheelStepResult r = solver.step(state, specs, input, WheelTuning.PHYS_DT, now);
			lastResult = r;
			WheelVec f = r.force(), t = r.torque();
			if (f.x != 0 || f.y != 0 || f.z != 0) physShip.applyInvariantForce(new Vector3d(f.x, f.y, f.z));
			if (t.x != 0 || t.y != 0 || t.z != 0) physShip.applyInvariantTorque(new Vector3d(t.x, t.y, t.z));
		} catch (Throwable t) {
			logOnce("applyForces", t);
		}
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
	private static Vector3dc[] kinematics(PhysShip physShip) {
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
		try {
			Method inertia = ReflectCache.publicMethod(physShip.getClass(), "getInertia");
			Object in = inertia == null ? null : inertia.invoke(physShip);
			Method shipMass = in == null ? null : ReflectCache.publicMethod(in.getClass(), "getShipMass");
			Object m = shipMass == null ? null : shipMass.invoke(in);
			if (m instanceof Number n && n.doubleValue() > 0) return n.doubleValue();
		} catch (ReflectiveOperationException | RuntimeException ignored) {
		}
		return massHint;
	}

	private static void logOnce(String where, Throwable t) {
		if (ERRORS.getAndIncrement() < 5) {
			System.err.println("[RadarWheel] " + where + " failed: " + t);
		}
	}
}
