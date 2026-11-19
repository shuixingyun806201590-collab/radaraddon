package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.limb.LimbCoreSnapshot;
import com.yourname.radaraddon.limb.LimbFootContact;
import com.yourname.radaraddon.limb.LimbFootSpec;
import com.yourname.radaraddon.limb.LimbTentacleAnchor;
import com.yourname.radaraddon.limb.core.CoreHull;
import com.yourname.radaraddon.limb.core.CoreState;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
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
 * offline walker's roll mode reverse every step.
 * <p>
 * LIMB-7b (PL-026): a ship on the new core gets a {@link LimbCoreSnapshot} each server tick instead
 * ({@link #putCore}): while one is fresh, every physics step runs the hull controller ({@link CoreHull}) on the ship's
 * state now and puts its foot forces and righting torque on the ship; the old feet are not run (the legs stop publishing
 * them). The controller is made on the main thread (published through a volatile), stepped only here; what the planner
 * reads back from it ({@link CoreHull#landedAt}) it publishes thread-safely. Top-level class.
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

	/** LIMB-10 C: each tentacle's hold (brace / hang) by its base (main thread writes each tick; stale ones are dropped here). */
	private final transient ConcurrentHashMap<Long, LimbTentacleAnchor> holds = new ConcurrentHashMap<>();

	/** LIMB-7b: the new core's last targets (main thread writes) and its hull controller (made on the main thread, stepped here). */
	private final AtomicReference<LimbCoreSnapshot> core = new AtomicReference<>();
	private volatile CoreHull hull;
	/** Physics thread only: the snapshot being run and physics seconds since it came. */
	private transient LimbCoreSnapshot coreSeen;
	private transient double coreSince;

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

	/** LIMB-10 C (main thread): tentacle {@code base}'s hold this tick (null: none). */
	public void putAnchor(long base, @Nullable LimbTentacleAnchor a) {
		if (a == null) {
			holds.remove(base);
		} else {
			holds.put(base, a);
		}
	}

	/** LIMB-10 C: tentacles holding the ship up / hanging it now (tests, logs). */
	public int anchorCount() {
		return holds.size();
	}

	/**
	 * LIMB-14 (user 11-19 「如果有其他机械触手是稳定的就不会出现本体vs因为自身过轻而被反作用力了」): tentacles holding this hull on
	 * the world now - a brace, a hang from a world block, a crawling grip - but the one keyed {@code except}; another ship's
	 * rope (LimbTentacleAnchor#pairHang: a share of the mass or a cap) is not one. Fresh holds only.
	 */
	public int worldHolds(long except) {
		long now = System.nanoTime();
		int n = 0;
		for (Map.Entry<Long, LimbTentacleAnchor> e : holds.entrySet()) {
			LimbTentacleAnchor a = e.getValue();
			if (e.getKey() != except && a != null && now - a.nanos <= LimbFootSpec.STALE_NANOS && a.scale >= 1.0 && !Double.isFinite(a.capKg)) {
				n++;
			}
		}
		return n;
	}

	/** LIMB-7b (main thread): the new core's targets for this tick. */
	public void putCore(LimbCoreSnapshot snap) {
		if (snap != null) {
			core.set(snap);
		}
	}

	/** LIMB-7b (main thread): the new core no longer drives this ship. */
	public void dropCore() {
		core.set(null);
	}

	/** LIMB-7b (main thread): the hull controller for {@code feet} feet (a new one when the walker's legs changed). */
	public CoreHull coreHull(int feet) {
		CoreHull h = hull;
		if (h == null || h.feet() != feet) {
			h = new CoreHull(feet);
			hull = h;
		}
		return h;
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
		LimbCoreSnapshot cs = core.get();
		boolean coreOn = cs != null && System.nanoTime() - cs.nanos <= LimbFootSpec.STALE_NANOS;
		if (physShip == null || feet.isEmpty() && !coreOn && holds.isEmpty()) {
			return;
		}
		try {
			if (physShip.isStatic()) {
				return;
			}
			if (!holds.isEmpty()) {
				stepAnchors(physShip);   // LIMB-10 C: tentacles bracing / hanging, beside either core's feet
			}
			if (coreOn) {
				stepCore(physShip, cs);
				return;
			}
			if (feet.isEmpty()) {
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

	/** LIMB-10 C: each fresh tentacle hold's force at its claw (LimbTentacleAnchor#force), with its turn about the centre of mass. */
	private void stepAnchors(PhysShip physShip) {
		ShipTransform tf = physShip.getTransform();
		Vector3dc[] vw = VsWheelInducer.kinematics(physShip);
		double mass = VsWheelInducer.massOf(physShip, 0.0);
		if (tf == null || vw == null || !(mass > 0.0)) {
			return;
		}
		long now = System.nanoTime();
		Vector3dc com = tf.getPositionInWorld();
		publishLive(physShip, tf, vw, now);
		double fx = 0, fy = 0, fz = 0, tx = 0, ty = 0, tz = 0;
		for (Map.Entry<Long, LimbTentacleAnchor> e : holds.entrySet()) {
			LimbTentacleAnchor a = e.getValue();
			if (now - a.nanos > LimbFootSpec.STALE_NANOS) {
				holds.remove(e.getKey(), a);   // the main thread stopped telling: let go
				continue;
			}
			Vector3d p = tf.getShipToWorld().transformPosition(new Vector3d(a.sx, a.sy, a.sz));
			double rx = p.x - com.x(), ry = p.y - com.y(), rz = p.z - com.z();
			Vector3dc v = vw[0], w = vw[1];
			double vx = v.x() + w.y() * rz - w.z() * ry, vy = v.y() + w.z() * rx - w.x() * rz, vz = v.z() + w.x() * ry - w.y() * rx;
			double[] h = a.other >= 0L ? liveHold(a, tf, now) : null;
			// LIMB-14c: a hold on another ship from that ship's last physics step; else the main thread's point carried on
			double[] f = h != null ? a.forceAt(p.x, p.y, p.z, vx, vy, vz, mass, 9.81, h[0], h[1], h[2], h[3], h[4], h[5])
					: a.force(p.x, p.y, p.z, vx, vy, vz, mass, 9.81, (now - a.nanos) * 1.0e-9);
			if (a.pair()) {
				f = slew(e.getKey(), f, LimbTentacleAnchor.PAIR_SLEW * mass * 9.81);
			}
			if (!(Double.isFinite(f[0]) && Double.isFinite(f[1]) && Double.isFinite(f[2]))) {
				continue;
			}
			fx += f[0];
			fy += f[1];
			fz += f[2];
			tx += ry * f[2] - rz * f[1];
			ty += rz * f[0] - rx * f[2];
			tz += rx * f[1] - ry * f[0];
		}
		if (fx != 0 || fy != 0 || fz != 0) {
			physShip.applyInvariantForce(new Vector3d(fx, fy, fz));
			physShip.applyInvariantTorque(new Vector3d(tx, ty, tz));
		}
		pairLast.keySet().retainAll(holds.keySet());
		// LIMB-14c (tests / traces): the holds' force from one physics step to the next, in this ship's weights
		if (holds.isEmpty()) {
			lastHoldForce = null;
		} else {
			double[] last = lastHoldForce;
			if (last != null) {
				double jump = Math.sqrt((fx - last[0]) * (fx - last[0]) + (fy - last[1]) * (fy - last[1]) + (fz - last[2]) * (fz - last[2])) / (mass * 9.81);
				holdJump = Math.max(holdJump, jump);
			}
			lastHoldForce = new double[] {fx, fy, fz};
		}
	}

	/**
	 * LIMB-14c: each ship with tentacle holds, as of its last physics step - {com world x y z, com shipyard x y z, rotation w x
	 * y z, velocity x y z, spin x y z, nanos} by ship id (physics thread; another ship's hold reads it: LimbTentacleAnchor#other).
	 */
	private static final ConcurrentHashMap<Long, double[]> LIVE = new ConcurrentHashMap<>();
	/** A ship's step older than this is not read (ns): the main thread's point then. */
	static final long LIVE_NANOS = 100_000_000L;

	private static void publishLive(PhysShip ship, ShipTransform tf, Vector3dc[] vw, long now) {
		Vector3dc cw = tf.getPositionInWorld(), cs = tf.getPositionInShip();
		Quaterniondc q = tf.getShipToWorldRotation();
		if (cw == null || cs == null || q == null) {
			return;
		}
		LIVE.put(ship.getId(), new double[] {cw.x(), cw.y(), cw.z(), cs.x(), cs.y(), cs.z(), q.w(), q.x(), q.y(), q.z(), vw[0].x(), vw[0].y(), vw[0].z(), vw[1].x(),
				vw[1].y(), vw[1].z(), now});
		if (LIVE.size() > 64) {
			LIVE.values().removeIf(l -> now - (long) l[16] > 10L * LIVE_NANOS);
		}
	}

	/**
	 * LIMB-14c: anchor {@code a}'s hold on its other ship now - {x, y, z, vx, vy, vz} (world): that ship's point {@code a.o}
	 * from its last physics step, plus {@code a.f} turned as this ship ({@code self}) is; null when that ship has no fresh step.
	 */
	@Nullable
	private static double[] liveHold(LimbTentacleAnchor a, ShipTransform self, long now) {
		double[] l = LIVE.get(a.other);
		if (l == null || now - (long) l[16] > LIVE_NANOS) {
			return null;
		}
		org.joml.Quaterniond q = new org.joml.Quaterniond(l[7], l[8], l[9], l[6]);
		Vector3d r = q.transform(new Vector3d(a.ox - l[3], a.oy - l[4], a.oz - l[5]));
		double hx = l[0] + r.x, hy = l[1] + r.y, hz = l[2] + r.z;
		double vx = l[10] + l[14] * r.z - l[15] * r.y, vy = l[11] + l[15] * r.x - l[13] * r.z, vz = l[12] + l[13] * r.y - l[14] * r.x;
		if (a.fx != 0 || a.fy != 0 || a.fz != 0) {
			Vector3d f = self.getShipToWorldRotation().transform(new Vector3d(a.fx, a.fy, a.fz));
			hx += f.x;
			hy += f.y;
			hz += f.z;
		}
		return new double[] {hx, hy, hz, vx, vy, vz};
	}

	/** Physics thread: each two-ship hold's force last step, by key. */
	private final transient HashMap<Long, double[]> pairLast = new HashMap<>();

	/** LIMB-14c: hold {@code key}'s force {@code f} moved at most {@code most} (N) from its last step's (LimbTentacleAnchor#PAIR_SLEW). */
	private double[] slew(long key, double[] f, double most) {
		double[] last = pairLast.get(key);
		if (last != null) {
			double dx = f[0] - last[0], dy = f[1] - last[1], dz = f[2] - last[2], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (d > most && d > 0.0) {
				f = new double[] {last[0] + dx * most / d, last[1] + dy * most / d, last[2] + dz * most / d};
			}
		}
		pairLast.put(key, f);
		return f;
	}

	/** Physics thread: the tentacle holds' force last step (null: none). */
	private transient double[] lastHoldForce;
	private transient volatile double holdJump;

	/**
	 * LIMB-14c (tests / traces): the biggest change of the tentacle holds' force on this ship from one physics step to the
	 * next since the last call (ship weights); read and reset (user 11-19 「目标VS实体在移动的话 本体VS会鬼畜」: the other ship's
	 * point jumped once a game tick).
	 */
	public double takeHoldJump() {
		double j = holdJump;
		holdJump = 0;
		return j;
	}

	/** LIMB-7b: one physics step of the new core's hull controller on snapshot {@code cs}. */
	private void stepCore(PhysShip physShip, LimbCoreSnapshot cs) {
		CoreHull h = hull;
		if (h == null || h.feet() != cs.feet) {
			return;   // the main thread makes the controller with the snapshot: the next step has it
		}
		ShipTransform tf = physShip.getTransform();
		Vector3dc com = tf == null ? null : tf.getPositionInWorld(), comShip = tf == null ? null : tf.getPositionInShip();
		Quaterniondc q = tf == null ? null : tf.getShipToWorldRotation();
		Vector3dc[] vw = VsWheelInducer.kinematics(physShip);
		double mass = VsWheelInducer.massOf(physShip, 0.0);
		double[] invI = q == null ? null : worldInvInertia(VsWheelInducer.invInertia(physShip), q);
		if (com == null || comShip == null || q == null || vw == null || invI == null || !(mass > 0.0)) {
			logOnce("core state", new IllegalStateException("ship state unreadable: transform " + (tf != null) + ", velocity " + (vw != null)
					+ ", inertia " + (invI != null) + ", mass " + mass));
			return;
		}
		long now = System.nanoTime();
		double dt = VsWheelInducer.physicsDt(now);
		if (coreSeen != cs) {
			coreSeen = cs;
			coreSince = 0.0;
		}
		coreSince += dt;
		CoreState s = new CoreState();
		s.p[0] = com.x();
		s.p[1] = com.y();
		s.p[2] = com.z();
		s.comB[0] = comShip.x();
		s.comB[1] = comShip.y();
		s.comB[2] = comShip.z();
		s.q = new double[] {q.w(), q.x(), q.y(), q.z()};
		s.v[0] = vw[0].x();
		s.v[1] = vw[0].y();
		s.v[2] = vw[0].z();
		s.w[0] = vw[1].x();
		s.w[1] = vw[1].y();
		s.w[2] = vw[1].z();
		s.mass = mass;
		s.setInverseInertiaWorld(invI);
		double[][] out = new double[cs.feet][3];
		h.step(cs.planNow + coreSince, s, cs.targets, out);
		double fx = 0, fy = 0, fz = 0, tx = h.airTau[0], ty = h.airTau[1], tz = h.airTau[2];
		for (int i = 0; i < cs.feet; i++) {
			double[] at = h.lastAt[i], f = out[i];
			if (at == null || !(Double.isFinite(f[0]) && Double.isFinite(f[1]) && Double.isFinite(f[2]))) {
				continue;
			}
			double rx = at[0] - s.p[0], ry = at[1] - s.p[1], rz = at[2] - s.p[2];
			fx += f[0];
			fy += f[1];
			fz += f[2];
			tx += ry * f[2] - rz * f[1];
			ty += rz * f[0] - rx * f[2];
			tz += rx * f[1] - ry * f[0];
		}
		if (!(Double.isFinite(fx + fy + fz) && Double.isFinite(tx + ty + tz))) {
			logOnce("core force", new IllegalStateException("hull controller force not finite"));
			return;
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
