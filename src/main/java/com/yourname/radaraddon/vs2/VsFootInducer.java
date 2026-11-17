package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.limb.LimbFootContact;
import com.yourname.radaraddon.limb.LimbFootSpec;
import java.util.Arrays;
import java.util.HashMap;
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
 * LIMB-3 walker feet: one per ship, on the VS physics thread, every physics step the force of every foot of a limb leg on
 * the ground ({@link LimbFootContact}, the offline walker's model, {@code tools/ai/test_limb_walk.py}). Only through
 * {@link VsPhysics#footController}; attached with {@code setAttachment} (not saved: gone with the ship's unload, the leg
 * block entities put their feet back the next tick).
 * <p>
 * Threads: the main thread puts an immutable {@link LimbFootSpec} per foot every server tick (foot in the shipyard at the
 * last two ticks, the ground under it); the physics thread only reads them, moves each foot from its last to its new
 * place over the next tick of physics steps (counted in physics time, not wall time: VS runs a game tick's steps in a
 * burst), keeps the friction anchors (its own) and writes {@link #load} (normal force, slip speed) for logs and tests.
 * A foot not refreshed for {@link LimbFootSpec#STALE_NANOS} is dropped. A static (frozen) ship gets no force.
 * <p>
 * Effective masses at each foot from the ship's mass and world inverse inertia (VS's tensor, read as the wheels do,
 * {@link VsWheelInducer#invInertia}); the feet hang metres below the centre of mass, the whole mass there made the
 * offline walker's roll mode reverse every step. Top-level class.
 */
public final class VsFootInducer implements ShipForcesInducer {
	private static final AtomicLong ERRORS = new AtomicLong();

	private final transient ConcurrentHashMap<Long, LimbFootSpec> feet = new ConcurrentHashMap<>();
	/** Physics thread only: the spec each foot is moving along, physics seconds since it came, friction anchor {x, z, set}. */
	private final transient HashMap<Long, LimbFootSpec> seen = new HashMap<>();
	private final transient HashMap<Long, double[]> since = new HashMap<>();
	private final transient HashMap<Long, double[]> anchors = new HashMap<>();
	/** Physics thread writes, main thread reads: foot → {normal force N, slip m/s, System.nanoTime}. */
	private final transient ConcurrentHashMap<Long, double[]> loads = new ConcurrentHashMap<>();

	public VsFootInducer() {}

	@Nullable
	static VsFootInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) {
			return null;
		}
		try {
			VsFootInducer existing = s.getAttachment(VsFootInducer.class);
			if (existing != null) {
				return existing;
			}
			VsFootInducer created = new VsFootInducer();
			s.setAttachment(VsFootInducer.class, created);
			return created;
		} catch (Throwable t) {
			logOnce("attach", t);
			return null;
		}
	}

	@Nullable
	static VsFootInducer peek(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) {
			return null;
		}
		try {
			return s.getAttachment(VsFootInducer.class);
		} catch (Throwable t) {
			logOnce("peek", t);
			return null;
		}
	}

	// ---- main thread ----

	public void putFoot(LimbFootSpec spec) {
		if (spec != null) {
			feet.put(spec.key, spec);
		}
	}

	public void removeFoot(long key) {
		feet.remove(key);
		loads.remove(key);
	}

	public int footCount() {
		return feet.size();
	}

	/**
	 * R2 (main thread): the ground (world y) each of the ship's legs stands on / will land on and its hip's place along the
	 * walk, {along[], ground[]} from their last fresh specs ({@link LimbFootSpec#groundRef}, {@link LimbFootSpec#along});
	 * LimbAdapt#plane fits the slope the body follows to them. Legs without either are left out.
	 */
	public double[][] groundAlong() {
		long now = System.nanoTime();
		double[] along = new double[feet.size() + 4], ground = new double[along.length];
		int n = 0;
		for (LimbFootSpec s : feet.values()) {
			if (n < along.length && now - s.nanos <= LimbFootSpec.STALE_NANOS && Double.isFinite(s.groundRef) && Double.isFinite(s.along)) {
				along[n] = s.along;
				ground[n] = s.groundRef;
				n++;
			}
		}
		return new double[][] {Arrays.copyOf(along, n), Arrays.copyOf(ground, n)};
	}

	/** The foot's last physics step: {normal force N, slip m/s, System.nanoTime}; null = none yet. */
	@Nullable
	public double[] load(long key) {
		double[] l = loads.get(key);
		return l == null ? null : l.clone();
	}

	// ---- physics thread ----

	@Override
	public void applyForces(PhysShip physShip) {
		if (physShip == null || feet.isEmpty()) {
			return;
		}
		try {
			if (physShip.isStatic()) {
				return;
			}
			step(physShip);
		} catch (Throwable t) {
			logOnce("applyForces", t);
		}
	}

	private void step(PhysShip physShip) {
		long now = System.nanoTime();
		LimbFootSpec[] live = feet.values().toArray(new LimbFootSpec[0]);
		Arrays.sort(live, (a, b) -> Long.compare(a.key, b.key));
		int n = 0;
		for (int i = 0; i < live.length; i++) {
			if (now - live[i].nanos > LimbFootSpec.STALE_NANOS) {
				feet.remove(live[i].key, live[i]);
				loads.remove(live[i].key);
				continue;
			}
			live[n++] = live[i];
		}
		forget(live, n);
		if (n == 0) {
			return;
		}
		ShipTransform tf = physShip.getTransform();
		Vector3dc com = tf == null ? null : tf.getPositionInWorld(), comShip = tf == null ? null : tf.getPositionInShip();
		Quaterniondc q = tf == null ? null : tf.getShipToWorldRotation();
		Vector3dc[] vw = VsWheelInducer.kinematics(physShip);
		double mass = VsWheelInducer.massOf(physShip, 0.0);
		if (com == null || comShip == null || q == null || vw == null || !(mass > 0.0)) {
			// no velocity / mass: the contact cannot be damped - no force rather than a wrong one, said once
			logOnce("state", new IllegalStateException("ship state unreadable: transform " + (tf != null) + ", velocity " + (vw != null)
					+ ", mass " + mass));
			return;
		}
		double dt = VsWheelInducer.physicsDt(now);
		double[] invI = worldInvInertia(VsWheelInducer.invInertia(physShip), q);
		double[] gains = LimbFootContact.gains(mass, Math.max(1, n - 1));
		double share = LimbFootContact.frictionShare(n);   // R3d: n feet's friction together (four legs: 1)
		Vector3d tmp = new Vector3d();
		double fx = 0, fy = 0, fz = 0, tx = 0, ty = 0, tz = 0;
		for (int i = 0; i < n; i++) {
			LimbFootSpec s = live[i];
			double[] t = since.computeIfAbsent(s.key, k -> new double[1]);
			if (seen.get(s.key) != s) {
				seen.put(s.key, s);
				t[0] = 0.0;
			}
			t[0] += dt;
			double[] ps = s.at(t[0]), vs = s.velocity(t[0]);
			q.transform(tmp.set(ps[0] - comShip.x(), ps[1] - comShip.y(), ps[2] - comShip.z()));
			double[] r = {tmp.x, tmp.y, tmp.z};
			double[] p = {com.x() + r[0], com.y() + r[1], com.z() + r[2]};
			q.transform(tmp.set(vs[0], vs[1], vs[2]));
			Vector3dc v = vw[0], w = vw[1];
			double[] v3 = {v.x() + w.y() * r[2] - w.z() * r[1] + tmp.x, v.y() + w.z() * r[0] - w.x() * r[2] + tmp.y,
					v.z() + w.x() * r[1] - w.y() * r[0] + tmp.z};
			double mN = LimbFootContact.effMass(mass, invI, r, 0, 1, 0);
			double mT = Math.min(LimbFootContact.effMass(mass, invI, r, 1, 0, 0), LimbFootContact.effMass(mass, invI, r, 0, 0, 1)) / share;
			double[] a = anchors.computeIfAbsent(s.key, k -> new double[3]);
			// R3b: the physics sees the ship further on than the server did: a fast foot off its grid's centre 3 x 3 takes the
			// 3 x 3 around its own column (LimbFootSpec#reach)
			int[] col = LimbFootSpec.windowAt(s.cx, s.cz, p[0], p[2]);
			double[] f = LimbFootContact.step(p, v3, col[0], col[1], s.window(col[0], col[1]), s.radius, gains, mN, mT, dt, a);
			if (!(Double.isFinite(f[0]) && Double.isFinite(f[1]) && Double.isFinite(f[2]))) {
				logOnce("force", new IllegalStateException("foot " + s.key + " force not finite"));
				continue;
			}
			fx += f[0];
			fy += f[1];
			fz += f[2];
			tx += r[1] * f[2] - r[2] * f[1];
			ty += r[2] * f[0] - r[0] * f[2];
			tz += r[0] * f[1] - r[1] * f[0];
			loads.put(s.key, new double[] {f[1], f[1] > 0 ? Math.hypot(v3[0], v3[2]) : 0.0, now});
		}
		if (fx != 0 || fy != 0 || fz != 0) {
			physShip.applyInvariantForce(new Vector3d(fx, fy, fz));
		}
		if (tx != 0 || ty != 0 || tz != 0) {
			physShip.applyInvariantTorque(new Vector3d(tx, ty, tz));
		}
	}

	/** Physics-thread state of feet that are gone. */
	private void forget(LimbFootSpec[] live, int n) {
		if (seen.size() <= n) {
			return;
		}
		java.util.Set<Long> keep = new java.util.HashSet<>();
		for (int i = 0; i < n; i++) {
			keep.add(live[i].key);
		}
		for (Map<Long, ?> m : java.util.List.<Map<Long, ?>>of(seen, since, anchors)) {
			m.keySet().retainAll(keep);
		}
	}

	/** R · I⁻¹(ship) · Rᵀ (row major); null in → null (translation only). */
	@Nullable
	static double[] worldInvInertia(@Nullable double[] shipInv, Quaterniondc q) {
		if (shipInv == null) {
			return null;
		}
		Vector3d c = new Vector3d();
		double[][] rm = new double[3][];
		for (int k = 0; k < 3; k++) {
			q.transform(c.set(k == 0 ? 1 : 0, k == 1 ? 1 : 0, k == 2 ? 1 : 0));
			rm[k] = new double[] {c.x, c.y, c.z};   // column k of R
		}
		double[] out = new double[9];
		for (int a = 0; a < 3; a++) {
			for (int b = 0; b < 3; b++) {
				double sum = 0;
				for (int i = 0; i < 3; i++) {
					for (int j = 0; j < 3; j++) {
						sum += rm[i][a] * shipInv[3 * i + j] * rm[j][b];
					}
				}
				out[3 * a + b] = sum;
			}
		}
		return out;
	}

	private static void logOnce(String where, Throwable t) {
		if (ERRORS.getAndIncrement() < 5) {
			System.err.println("[RadarLimb] feet " + where + " failed: " + t);
		}
	}
}
