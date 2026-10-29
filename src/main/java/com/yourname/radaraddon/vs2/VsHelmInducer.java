package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.ai.ship.ShipBuoyancyLaw;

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
 * TAOV's ExpirableForceInducer. Attached with {@code setAttachment} (not saved: the AI attaches again after a reload).
 * <p>
 * SH-4 buoyancy ({@link #buoyancy}): what TAOV's ai_manager / floater blocks do with VS's {@code buoyantFactor}, closed loop
 * (ShipBuoyancyLaw: the factor is integrated until the hull sits at the wanted draft, a heave-velocity feed and heave damping settle it),
 * plus the righting torque and rotation damping of the helm law so the hull comes back upright even while the drive is idle. Nothing of
 * this while the hull carries TAOV's own buoyancy or helm ({@code yield}: a floater attachment, an ai_manager inducer, an ai_helm: TAOV's
 * blocks float and right it, the core applies no force twice); the factor goes back to 1 when the buoyancy command expires or stops.
 * Top-level class.
 */
public final class VsHelmInducer implements ShipForcesInducer {
	public static final double TS = 1.0 / 60.0;
	static final long EXPIRE_NS = 2_000_000_000L;
	private static final AtomicLong ERRORS = new AtomicLong();
	private static volatile Method inertiaGetter, tensorGetter, fluidDrag, buoyantFactor;

	/** HelmControlProperty defaults; the smoothing limits come with each command (the blueprint's). */
	static final double ROT_DAMP = -10, ROT_PIVOT = 40, ROT_STAB = 150, FWD_DRIVE = 40, FWD_DAMP = -6, COUPLE = 20;

	private transient volatile double thrust, pivot, fx, fy = 0, fz = 1, accRate = 0.22, maxAcc = 12, angRate = 5, maxAngAcc = 2.8;
	private transient volatile long stamp;
	private transient volatile double lerpedThrust, lerpedPivot;
	private transient boolean dragOff;
	/** SH-4 buoyancy command (server thread) and state (physics thread). */
	private transient volatile double submersion, draftTarget = ShipBuoyancyLaw.DRAFT_DEFAULT;
	private transient volatile boolean buoyYield;
	private transient volatile long buoyStamp;
	private transient double factor = ShipBuoyancyLaw.FACTOR_START;
	private transient boolean factorWritten;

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

	/**
	 * SH-4: keep the hull afloat at {@code target} (fraction of its height under water) given its measured {@code submersion} this tick;
	 * {@code yield} = the hull carries TAOV's own buoyancy, so only the righting and damping are applied. Expires like the drive.
	 */
	public void buoyancy(double submersion, double target, boolean yield) {
		this.submersion = Double.isFinite(submersion) ? Math.max(0, Math.min(1, submersion)) : 0;
		this.draftTarget = ShipBuoyancyLaw.clampDraft(target);
		this.buoyYield = yield;
		this.buoyStamp = System.nanoTime();
	}

	/** Stop driving and the buoyancy now (the next physics step applies nothing and puts the factor back). */
	public void stop() {
		stamp = 0;
		buoyStamp = 0;
	}

	/** The buoyancy factor the law has integrated (for /radar_ai ship show and the tests). */
	public double buoyantFactor() {
		return factor;
	}

	/** True while the buoyancy command is live (for the tests). */
	public boolean buoyancyActive() {
		long st = buoyStamp;
		return st != 0 && System.nanoTime() - st <= EXPIRE_NS;
	}

	/** {smoothed thrust, smoothed pivot} of the last physics step. */
	public double[] smoothed() {
		return new double[]{lerpedThrust, lerpedPivot};
	}

	@Override
	public void applyForces(PhysShip ship) {
		if (ship == null) return;
		try {
			long now = System.nanoTime();
			long st = stamp, bs = buoyStamp;
			boolean drive = st != 0 && now - st <= EXPIRE_NS && !ship.isStatic();
			boolean buoy = bs != 0 && now - bs <= EXPIRE_NS && !ship.isStatic();
			if (!drive) {
				lerpedThrust = 0;
				lerpedPivot = 0;
				if (dragOff) setFluidDrag(ship, true);
				dragOff = false;
			}
			if (!buoy && factorWritten) {
				setBuoyantFactor(ship, ShipBuoyancyLaw.FACTOR_START);
				factorWritten = false;
				factor = ShipBuoyancyLaw.FACTOR_START;
			}
			if (buoy && buoyYield && !drive) return;
			if (!drive && !buoy) return;
			if (drive && !dragOff) setFluidDrag(ship, false);
			if (drive) dragOff = true;
			ShipTransform tf = ship.getTransform();
			Quaterniondc q = tf == null ? null : tf.getShipToWorldRotation();
			Vector3dc[] vw = VsWheelInducer.kinematics(ship);
			if (q == null || vw == null) return;
			double mass = VsWheelInducer.massOf(ship, 0);
			if (!(mass > 0)) return;
			double inertia = inertia(ship, mass);
			Vector3dc vel = vw[0], omg = vw[1];
			Vector3d upW = q.transform(new Vector3d(0, 1, 0));
			Vector3d rot = upW.cross(new Vector3d(0, 1, 0), new Vector3d());
			if (rot.lengthSquared() > 1.0e-12) rot.normalize();
			else rot.zero();
			double tilt = new Vector3d(0, 1, 0).angle(upW);
			// righting and rotation damping: with the drive, and with the buoyancy alone (SH-4: the hull comes back upright)
			Vector3d torque = new Vector3d(omg).mul(ROT_DAMP * inertia).add(rot.mul(ROT_STAB * inertia * tilt));
			Vector3d force = new Vector3d();
			if (drive) {
				Vector3d fwdW = q.transform(new Vector3d(fx, fy, fz));
				Vector3d omgS = q.transformInverse(new Vector3d(omg));
				double vFwd = vel.dot(fwdW);
				double lt = lerpedThrust, lp = lerpedPivot;
				double coupled = lp * Math.min(1.0, Math.abs(vFwd / COUPLE));
				torque.add(q.transform(new Vector3d(0, ROT_PIVOT * (coupled - omgS.y) * inertia, 0)));
				Vector3d off = new Vector3d(vel).sub(new Vector3d(fwdW).mul(vFwd));
				force.add(new Vector3d(fwdW).mul(FWD_DRIVE * (lt - vFwd) * mass).add(off.mul(FWD_DAMP * mass)));
				lerpedThrust = lt + clamp(accRate * (thrust - lt), maxAcc) * TS;
				lerpedPivot = lp + clamp(angRate * (pivot - lp), maxAngAcc) * TS;
			}
			if (buoy && !buoyYield) {
				double vy = vel.y();
				factor = ShipBuoyancyLaw.step(factor, submersion, draftTarget, TS);
				setBuoyantFactor(ship, ShipBuoyancyLaw.command(factor, vy));
				factorWritten = true;
				force.add(new Vector3d(0, ShipBuoyancyLaw.heaveDamp(vy) * mass, 0));
			}
			if (finite(force) && force.lengthSquared() > 0) ship.applyInvariantForce(force);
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

	/** VS {@code PhysShip.setBuoyantFactor(double)} (what TAOV's floater / ai_manager inducers write), by reflection as the drag switch. */
	private static void setBuoyantFactor(PhysShip ship, double f) {
		try {
			if (buoyantFactor == null) buoyantFactor = ship.getClass().getMethod("setBuoyantFactor", double.class);
			buoyantFactor.invoke(ship, f);
		} catch (ReflectiveOperationException | RuntimeException ignored) {
		}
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
