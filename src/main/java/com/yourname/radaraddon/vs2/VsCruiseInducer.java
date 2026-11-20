package com.yourname.radaraddon.vs2;

import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;

/**
 * VS speed test (user 11-20): holds a ship at a set horizontal velocity with gravity cancelled, every physics step.
 * Force = m * (g up + GAIN * (target - v)), the vertical target being 0 - so the ship neither falls nor climbs and
 * keeps its speed whatever drags at it; spin is damped so a 300 m/s hull does not tumble. Only through
 * {@link VsPhysics#cruise}. Physics thread reads, server thread writes (volatile fields).
 */
public final class VsCruiseInducer implements ShipForcesInducer {
	/** VS 2.3 gravity, m/s^2 (down). */
	static final double G = 10.0;
	/** 1/s: velocity error closed with this rate (about 0.2 s), capped so one step never asks more than CAP * g. */
	static final double GAIN = 5.0;
	static final double CAP_G = 30.0;
	/** 1/s: angular-velocity damping rate. */
	static final double SPIN_DAMP = 4.0;
	private static final AtomicLong ERRORS = new AtomicLong();

	private transient volatile boolean active;
	/** nanoTime of the last physics steps (ring): the step rate this ship actually gets. */
	private final transient long[] steps = new long[512];
	private transient int stepAt;
	private transient volatile double vx, vz;

	public VsCruiseInducer() {
	}

	@Nullable
	static VsCruiseInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			VsCruiseInducer existing = s.getAttachment(VsCruiseInducer.class);
			if (existing != null) return existing;
			VsCruiseInducer created = new VsCruiseInducer();
			s.setAttachment(VsCruiseInducer.class, created);
			return created;
		} catch (Throwable t) {
			logOnce("attach", t);
			return null;
		}
	}

	@Nullable
	static VsCruiseInducer peek(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			return s.getAttachment(VsCruiseInducer.class);
		} catch (Throwable t) {
			return null;
		}
	}

	void set(double vx, double vz) {
		this.vx = vx;
		this.vz = vz;
		this.active = Double.isFinite(vx) && Double.isFinite(vz);
	}

	void stop() {
		active = false;
	}

	boolean active() {
		return active;
	}

	/** Physics steps this ship got in the last second (0 when cruise is off). */
	int stepsLastSecond() {
		long since = System.nanoTime() - 1_000_000_000L;
		int n = 0;
		synchronized (steps) {
			for (long t : steps) if (t != 0 && t > since) n++;
		}
		return n;
	}

	@Override
	public void applyForces(PhysShip physShip) {
		if (!active || physShip == null || physShip.isStatic()) return;
		synchronized (steps) {
			steps[stepAt] = System.nanoTime();
			stepAt = (stepAt + 1) % steps.length;
		}
		try {
			double m = VsWheelInducer.massOf(physShip, 0);
			if (!(m > 0)) return;
			Vector3dc[] kin = VsWheelInducer.kinematics(physShip);
			Vector3dc v = kin == null ? new Vector3d() : kin[0];
			double cap = CAP_G * G;
			double ax = clamp(GAIN * (vx - v.x()), cap);
			double ay = clamp(GAIN * (0.0 - v.y()), cap) + G;
			double az = clamp(GAIN * (vz - v.z()), cap);
			physShip.applyInvariantForce(new Vector3d(ax * m, ay * m, az * m));
			if (kin != null) {
				Vector3dc w = kin[1];
				double i = inertia(physShip, m);
				physShip.applyInvariantTorque(new Vector3d(-w.x() * i * SPIN_DAMP, -w.y() * i * SPIN_DAMP, -w.z() * i * SPIN_DAMP));
			}
		} catch (Throwable t) {
			logOnce("applyForces", t);
		}
	}

	/** Largest diagonal of the inertia tensor (VS PhysShipImpl.getInertia().getMomentOfInertiaTensor(), reflection as VsHelmInducer); a box guess if unreadable. */
	private static double inertia(PhysShip ship, double mass) {
		try {
			java.lang.reflect.Method gi = ReflectCache.publicMethod(ship.getClass(), "getInertia");
			Object in = gi == null ? null : gi.invoke(ship);
			java.lang.reflect.Method gt = in == null ? null : ReflectCache.publicMethod(in.getClass(), "getMomentOfInertiaTensor");
			Object t = gt == null ? null : gt.invoke(in);
			if (t instanceof org.joml.Matrix3dc mt) {
				double d = Math.max(mt.m00(), Math.max(mt.m11(), mt.m22()));
				if (d > 0) return d;
			}
		} catch (ReflectiveOperationException | RuntimeException ignored) {
		}
		return mass * 100.0;
	}

	private static double clamp(double v, double lim) {
		return v > lim ? lim : v < -lim ? -lim : v;
	}

	private static void logOnce(String where, Throwable t) {
		if (ERRORS.getAndIncrement() < 5) System.err.println("[RadarCruise] " + where + " failed: " + t);
	}
}
