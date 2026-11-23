package com.yourname.radaraddon.vs2;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import kotlin.jvm.functions.Function1;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

/**
 * LIMB-PHYS path B (card 2026-11-23-limb-phys-vs-grab §10; Fable's design): on a ship whose tentacles hold other ships.
 * Each physics substep, for each hold the main thread published ({@link VsGrabSpec}, 2 s without renewal: gone): the held
 * ship looked up in the same substep (applyForcesAndLookupPhysShips), both points in the world from the two ships' poses
 * now (the claw carried on by its published speed against this hull), a spring-damper between them - effective mass
 * m* = mA·mB/(mA+mB) (a static end: the other's mass), k = {@link #K_GAIN} · m* / dt^2, c = 2 sqrt(k · m*), the damping on the two
 * points' relative speed - pulling only past the rope's length, capped, and put on both ships equal and opposite at their
 * points. Nothing on another thread's state but the immutable specs; the last step's numbers kept for the main thread's
 * checks ({@link #last}). Attached with setAttachment (not saved). Top-level class; entry {@code VsPhysics.grabController}.
 */
public final class VsGrabInducer implements ShipForcesInducer {
	public static final double K_GAIN = 0.1;
	private static final AtomicLong ERRORS = new AtomicLong();

	private final transient Map<Long, VsGrabSpec> specs = new ConcurrentHashMap<>();
	/** Per hold, the last substep's {distance, force (N), target speed (m/s), target spin (rad/s), holder speed, holder spin}. */
	private final transient Map<Long, double[]> last = new ConcurrentHashMap<>();

	public VsGrabInducer() {}

	@Nullable
	public static VsGrabInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			VsGrabInducer existing = s.getAttachment(VsGrabInducer.class);
			if (existing != null) return existing;
			VsGrabInducer created = new VsGrabInducer();
			s.setAttachment(VsGrabInducer.class, created);
			return created;
		} catch (Throwable t) {
			logOnce("attach", t);
			return null;
		}
	}

	/** Main thread: hold {@code key} as {@code spec} (null: let go). */
	public void put(long key, @Nullable VsGrabSpec spec) {
		if (spec == null) {
			specs.remove(key);
			last.remove(key);
		} else {
			specs.put(key, spec);
		}
	}

	/** Main thread: hold {@code key}'s last substep {distance, force, target v, target w, holder v, holder w}, or null. */
	@Nullable
	public double[] last(long key) {
		return last.get(key);
	}

	@Override
	public void applyForces(PhysShip physShip) {
		// the holds need the other ship: applyForcesAndLookupPhysShips
	}

	@Override
	public void applyForcesAndLookupPhysShips(PhysShip self, Function1<? super Long, ? extends PhysShip> lookup) {
		if (self == null || specs.isEmpty()) {
			return;
		}
		try {
			long now = System.nanoTime();
			for (Map.Entry<Long, VsGrabSpec> e : specs.entrySet()) {
				VsGrabSpec s = e.getValue();
				if (now - s.nanos > VsGrabSpec.STALE_NANOS) {
					specs.remove(e.getKey(), s);
					last.remove(e.getKey());
					continue;
				}
				PhysShip other = s.target == self.getId() ? null : lookup.invoke(s.target);
				if (other != null) {
					hold(e.getKey(), s, self, other, now);
				}
			}
		} catch (Throwable t) {
			logOnce("step", t);
		}
	}

	private void hold(long key, VsGrabSpec s, PhysShip a, PhysShip b, long now) {
		ShipTransform ta = a.getTransform(), tb = b.getTransform();
		Vector3dc[] ka = VsWheelInducer.kinematics(a), kb = VsWheelInducer.kinematics(b);
		if (ta == null || tb == null || ka == null || kb == null) {
			return;
		}
		boolean sa = a.isStatic(), sb = b.isStatic();
		double ma = sa ? Double.POSITIVE_INFINITY : VsWheelInducer.massOf(a, 0.0), mb = sb ? Double.POSITIVE_INFINITY : VsWheelInducer.massOf(b, 0.0);
		if (!(ma > 0.0) || !(mb > 0.0) || sa && sb) {
			return;
		}
		double age = Math.min(0.05, Math.max(0.0, (now - s.nanos) * 1.0e-9));
		// the claw on this hull: its published point carried on by its speed against the hull
		double[] pa = point(ta, s.cx + s.cvx * age, s.cy + s.cvy * age, s.cz + s.cvz * age);
		double[] pb = point(tb, s.hx, s.hy, s.hz);
		Vector3d cv = ta.getShipToWorldRotation().transform(new Vector3d(s.cvx, s.cvy, s.cvz));
		double[] va = velocity(ta, ka, pa, cv.x, cv.y, cv.z), vb = velocity(tb, kb, pb, 0, 0, 0);
		double dx = pb[0] - pa[0], dy = pb[1] - pa[1], dz = pb[2] - pa[2], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double[] rec = {d, 0.0, len(kb[0]), len(kb[1]), len(ka[0]), len(ka[1])};
		last.put(key, rec);
		if (!(d > s.length) || d < 1.0e-6) {
			return;   // slack: only a pull
		}
		double ux = dx / d, uy = dy / d, uz = dz / d;
		double mStar = sa ? mb : sb ? ma : ma * mb / (ma + mb);
		double dt = VsWheelInducer.physicsDt(now);
		double k = K_GAIN * mStar / (dt * dt), c = 2.0 * Math.sqrt(k * mStar);
		double vrel = (vb[0] - va[0]) * ux + (vb[1] - va[1]) * uy + (vb[2] - va[2]) * uz;   // > 0: drawing apart
		double f = k * (d - s.length) + c * vrel;
		if (!(f > 0.0)) {
			return;
		}
		f = Math.min(f, s.capN);
		rec[1] = f;
		// on A toward B, on B toward A - the same force, each at its own point
		if (!sa) {
			push(a, ta, pa, f * ux, f * uy, f * uz);
		}
		if (!sb) {
			push(b, tb, pb, -f * ux, -f * uy, -f * uz);
		}
	}

	private static void push(PhysShip ship, ShipTransform t, double[] p, double fx, double fy, double fz) {
		Vector3dc com = t.getPositionInWorld();
		double rx = p[0] - com.x(), ry = p[1] - com.y(), rz = p[2] - com.z();
		ship.applyInvariantForce(new Vector3d(fx, fy, fz));
		ship.applyInvariantTorque(new Vector3d(ry * fz - rz * fy, rz * fx - rx * fz, rx * fy - ry * fx));
	}

	private static double[] point(ShipTransform t, double x, double y, double z) {
		Vector3dc cs = t.getPositionInShip(), cw = t.getPositionInWorld();
		Quaterniondc q = t.getShipToWorldRotation();
		Vector3d r = q.transform(new Vector3d(x - cs.x(), y - cs.y(), z - cs.z()));
		return new double[] {cw.x() + r.x, cw.y() + r.y, cw.z() + r.z};
	}

	private static double[] velocity(ShipTransform t, Vector3dc[] k, double[] p, double ex, double ey, double ez) {
		Vector3dc cw = t.getPositionInWorld(), v = k[0], w = k[1];
		double rx = p[0] - cw.x(), ry = p[1] - cw.y(), rz = p[2] - cw.z();
		return new double[] {v.x() + w.y() * rz - w.z() * ry + ex, v.y() + w.z() * rx - w.x() * rz + ey, v.z() + w.x() * ry - w.y() * rx + ez};
	}

	private static double len(Vector3dc v) {
		return Math.sqrt(v.x() * v.x() + v.y() * v.y() + v.z() * v.z());
	}

	private static void logOnce(String what, Throwable t) {
		if (ERRORS.getAndIncrement() < 3) {
			com.mojang.logging.LogUtils.getLogger().warn("[LIMB-PHYS] grab inducer {} failed: {}", what, t.toString());
		}
	}
}
