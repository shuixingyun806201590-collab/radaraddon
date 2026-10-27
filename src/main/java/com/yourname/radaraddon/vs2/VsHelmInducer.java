package com.yourname.radaraddon.vs2;

import java.lang.reflect.Method;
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
 * SH-2 ship AI core (user 10-27 "原版的taov是依靠一堆ai块来实现的 你能不能集成成一个方块"): the helm physics of a warship with a
 * {@code radaraddon:ship_ai_core} block, on the physics thread, instead of TAOV's naval_navigator + ai_helm pair. A line-for-line port of
 * TAOV 0.7.21 {@code AIHelmForceInducer.aiHelmControl} (the same model as ai/ship/ShipHelmModel, so the ship AI's tests hold for it):
 * <ul>
 * <li>commands smoothed every step ({@code lerped += clamp(rate * (cmd - lerped), +-max) * TS}, TS = 1/60 as TAOV);</li>
 * <li>force: {@code front * fwdThrustDrive * (lerpedThrust - vFwd) * m} plus {@code fwdDamp * m} on the velocity off the bow line;</li>
 * <li>torque: {@code rotDamp * I * omega} + about the ship's +Y {@code rotPivotDrive * I * (lerpedPivot * min(1, |vFwd| / fwdCoupleRatio) -
 * omegaY)} + {@code rotStabDrive * I * tilt} back upright (I = the inertia tensor's m00, as TAOV);</li>
 * <li>the hull's VS fluid drag is off while it is driven (TAOV does the same: the drives above are the water's resistance).</li>
 * </ul>
 * The server thread sets the command ({@link #command}); a command older than EXPIRE_NS stops the drive (no forces, fluid drag back on), as
 * TAOV's ExpirableForceInducer. Attached with {@code setAttachment} (not saved: the AI attaches again after a reload). Top-level class.
 */
public final class VsHelmInducer implements ShipForcesInducer {
	public static final double TS = 1.0 / 60.0;
	static final long EXPIRE_NS = 2_000_000_000L;
	private static final AtomicLong ERRORS = new AtomicLong();
	private static volatile Method inertiaGetter, tensorGetter, fluidDrag;

	/** HelmControlProperty defaults; the smoothing limits come with each command (the blueprint's). */
	static final double ROT_DAMP = -10, ROT_PIVOT = 40, ROT_STAB = 150, FWD_DRIVE = 40, FWD_DAMP = -6, COUPLE = 20;

	private transient volatile double thrust, pivot, fx, fy = 0, fz = 1, accRate = 0.22, maxAcc = 12, angRate = 5, maxAngAcc = 2.8;
	private transient volatile long stamp;
	private transient volatile double lerpedThrust, lerpedPivot;
	private transient boolean dragOff;

	public VsHelmInducer() {
	}

	@Nullable
	public static VsHelmInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			VsHelmInducer existing = s.getAttachment(VsHelmInducer.class);
			if (existing != null) return existing;
			VsHelmInducer created = new VsHelmInducer();
			s.setAttachment(VsHelmInducer.class, created);
			return created;
		} catch (Throwable t) {
			logOnce("attach", t);
			return null;
		}
	}

	@Nullable
	public static VsHelmInducer peek(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			return s.getAttachment(VsHelmInducer.class);
		} catch (Throwable t) {
			return null;
		}
	}

	/** Thrust (target forward speed, m/s) and pivot (target yaw rate about the ship's +Y, rad/s) along the ship-local bow (fx, fy, fz). */
	public void command(double thrust, double pivot, double fx, double fy, double fz, double accRate, double maxAcc, double angRate, double maxAngAcc) {
		this.thrust = Double.isFinite(thrust) ? thrust : 0;
		this.pivot = Double.isFinite(pivot) ? pivot : 0;
		double n = Math.sqrt(fx * fx + fy * fy + fz * fz);
		if (n > 1.0e-6) {
			this.fx = fx / n;
			this.fy = fy / n;
			this.fz = fz / n;
		}
		this.accRate = accRate;
		this.maxAcc = maxAcc;
		this.angRate = angRate;
		this.maxAngAcc = maxAngAcc;
		this.stamp = System.nanoTime();
	}

	/** Stop driving now (the next physics step applies nothing). */
	public void stop() {
		stamp = 0;
	}

	/** {smoothed thrust, smoothed pivot} of the last physics step. */
	public double[] smoothed() {
		return new double[]{lerpedThrust, lerpedPivot};
	}

	@Override
	public void applyForces(PhysShip ship) {
		if (ship == null) return;
		try {
			long st = stamp;
			if (st == 0 || System.nanoTime() - st > EXPIRE_NS || ship.isStatic()) {
				lerpedThrust = 0;
				lerpedPivot = 0;
				if (dragOff) setFluidDrag(ship, true);
				dragOff = false;
				return;
			}
			if (!dragOff) setFluidDrag(ship, false);
			dragOff = true;
			ShipTransform tf = ship.getTransform();
			Quaterniondc q = tf == null ? null : tf.getShipToWorldRotation();
			Vector3dc[] vw = VsWheelInducer.kinematics(ship);
			if (q == null || vw == null) return;
			double mass = VsWheelInducer.massOf(ship, 0);
			if (!(mass > 0)) return;
			double inertia = inertia(ship, mass);
			Vector3dc vel = vw[0], omg = vw[1];
			Vector3d fwdW = q.transform(new Vector3d(fx, fy, fz));
			Vector3d omgS = q.transformInverse(new Vector3d(omg));
			double vFwd = vel.dot(fwdW);
			double lt = lerpedThrust, lp = lerpedPivot;
			double coupled = lp * Math.min(1.0, Math.abs(vFwd / COUPLE));
			Vector3d upW = q.transform(new Vector3d(0, 1, 0));
			Vector3d rot = upW.cross(new Vector3d(0, 1, 0), new Vector3d());
			if (rot.lengthSquared() > 1.0e-12) rot.normalize();
			else rot.zero();
			double tilt = new Vector3d(0, 1, 0).angle(upW);
			Vector3d torque = new Vector3d(omg).mul(ROT_DAMP * inertia)
					.add(q.transform(new Vector3d(0, ROT_PIVOT * (coupled - omgS.y) * inertia, 0)))
					.add(rot.mul(ROT_STAB * inertia * tilt));
			Vector3d off = new Vector3d(vel).sub(new Vector3d(fwdW).mul(vFwd));
			Vector3d force = new Vector3d(fwdW).mul(FWD_DRIVE * (lt - vFwd) * mass).add(off.mul(FWD_DAMP * mass));
			lerpedThrust = lt + clamp(accRate * (thrust - lt), maxAcc) * TS;
			lerpedPivot = lp + clamp(angRate * (pivot - lp), maxAngAcc) * TS;
			if (finite(force)) ship.applyInvariantForce(force);
			if (finite(torque)) ship.applyInvariantTorque(torque);
		} catch (Throwable t) {
			logOnce("applyForces", t);
		}
	}

	/** The inertia tensor's m00 (VS PhysShipImpl inertia, by reflection as VsWheelInducer.massOf); a solid-box guess from the mass if unreadable. */
	private static double inertia(PhysShip ship, double mass) {
		try {
			if (inertiaGetter == null) {
				Method m = ReflectCache.publicMethod(ship.getClass(), "getInertia");
				if (m == null) m = ReflectCache.publicMethod(ship.getClass(), "get_inertia");
				inertiaGetter = m;
			}
			Object in = inertiaGetter == null ? null : inertiaGetter.invoke(ship);
			if (in != null && tensorGetter == null) tensorGetter = ReflectCache.publicMethod(in.getClass(), "getMomentOfInertiaTensor");
			Object t = in == null || tensorGetter == null ? null : tensorGetter.invoke(in);
			if (t instanceof org.joml.Matrix3dc m && m.m00() > 0) return m.m00();
		} catch (ReflectiveOperationException | RuntimeException ignored) {
		}
		return mass * 100.0;
	}

	private static void setFluidDrag(PhysShip ship, boolean on) {
		try {
			if (fluidDrag == null) fluidDrag = ship.getClass().getMethod("setDoFluidDrag", boolean.class);
			fluidDrag.invoke(ship, on);
		} catch (ReflectiveOperationException | RuntimeException ignored) {
		}
	}

	private static double clamp(double v, double lim) {
		return v > lim ? lim : v < -lim ? -lim : v;
	}

	private static boolean finite(Vector3dc v) {
		return Double.isFinite(v.x()) && Double.isFinite(v.y()) && Double.isFinite(v.z());
	}

	private static void logOnce(String where, Throwable t) {
		if (ERRORS.getAndIncrement() < 5) System.err.println("[RadarHelm] " + where + " failed: " + t);
	}
}
