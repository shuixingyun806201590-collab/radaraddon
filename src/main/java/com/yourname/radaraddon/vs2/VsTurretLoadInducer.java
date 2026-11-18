package com.yourname.radaraddon.vs2;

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
 * TURRET-P5: the weight of what an active turret took out of its ship's shipyard (the turret's blocks ride in a part
 * entity, its guns in CBC's cannon entities - VS no longer counts their mass), put back on the ship on the physics thread
 * every physics step. As {@link VsFloodInducer}, but with many loads on one ship: each speaker (a ring, a trunnion, a
 * jammed wreck) says once a tick, under its own key, how much its share weighs and where its centre lies in the shipyard;
 * each step every load is applied straight down with its torque about the centre of mass, with the pose of that step.
 * Nothing is woken: a static ship is skipped. A word older than EXPIRE_NS is dropped (only for speakers that could not
 * take their word back: an unloaded chunk, a crash). Attached with {@code setAttachment}, not saved. Top-level class.
 */
public final class VsTurretLoadInducer implements ShipForcesInducer {
	static final long EXPIRE_NS = 2_000_000_000L;
	private static final AtomicLong ERRORS = new AtomicLong();
	/** Diagnostics for the self-tests: the summed weight of the last physics step is kept in {@link #lastApplied}. */
	public static volatile boolean DEBUG;
	/** Key → {weight in newtons, x, y, z in shipyard coordinates, System.nanoTime() when said}. Entries are replaced whole, never written into. */
	private final transient ConcurrentHashMap<Long, double[]> loads = new ConcurrentHashMap<>();
	private transient volatile double lastApplied = Double.NaN;

	public VsTurretLoadInducer() {
	}

	@Nullable
	public static VsTurretLoadInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			VsTurretLoadInducer existing = s.getAttachment(VsTurretLoadInducer.class);
			if (existing != null) return existing;
			VsTurretLoadInducer created = new VsTurretLoadInducer();
			s.setAttachment(VsTurretLoadInducer.class, created);
			return created;
		} catch (Throwable t) {
			logOnce("attach", t);
			return null;
		}
	}

	@Nullable
	public static VsTurretLoadInducer peek(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			return s.getAttachment(VsTurretLoadInducer.class);
		} catch (Throwable t) {
			return null;
		}
	}

	/** The share under {@code key} weighs {@code weight} newtons at (x, y, z) of the shipyard; no weight (or not finite): taken back at once. */
	public void load(long key, double weight, double x, double y, double z) {
		prune();
		if (!(weight > 0) || !Double.isFinite(weight) || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			loads.remove(key);
			return;
		}
		loads.put(key, new double[] {weight, x, y, z, System.nanoTime()});
	}

	/**
	 * Words that ran out are dropped here too, not only in a physics step: a static ship gets no physics steps, and a word
	 * left on it must not look alive (it could never act: the first step after the ship is let go drops it before any force).
	 */
	private void prune() {
		if (loads.isEmpty()) return;
		long now = System.nanoTime();
		for (Map.Entry<Long, double[]> e : loads.entrySet()) {
			if (now - (long) e.getValue()[4] > EXPIRE_NS) loads.remove(e.getKey(), e.getValue());
		}
	}

	/** The weight said under {@code key} (newtons), 0 when none. Read only; for logs and tests. */
	public double weight(long key) {
		prune();
		double[] l = loads.get(key);
		return l == null ? 0.0 : l[0];
	}

	/** A copy of what is said under {@code key}: {weight, x, y, z}; null when none. */
	@Nullable
	public double[] said(long key) {
		prune();
		double[] l = loads.get(key);
		return l == null ? null : new double[] {l[0], l[1], l[2], l[3]};
	}

	public boolean has(long key) {
		prune();
		return loads.containsKey(key);
	}

	public int count() {
		prune();
		return loads.size();
	}

	/** With {@link #DEBUG}: the summed weight applied in the last physics step (NaN: none yet, or the ship was static). */
	public double lastApplied() {
		return lastApplied;
	}

	@Override
	public void applyForces(PhysShip physShip) {
		if (physShip == null || loads.isEmpty()) return;
		try {
			long now = System.nanoTime();
			boolean isStatic = physShip.isStatic();
			ShipTransform tf = isStatic ? null : physShip.getTransform();
			Vector3dc inShip = tf == null ? null : tf.getPositionInShip();
			Quaterniondc q = tf == null ? null : tf.getShipToWorldRotation();
			double sum = 0.0;
			for (Map.Entry<Long, double[]> e : loads.entrySet()) {
				double[] l = e.getValue();
				if (now - (long) l[4] > EXPIRE_NS) {
					// remove(key, value): a word the server thread has just replaced is not this one and stays
					loads.remove(e.getKey(), l);
					continue;
				}
				if (inShip == null || q == null) continue;
				// from the centre of mass to the share's centre, as the ship lies in this step
				Vector3d arm = q.transform(new Vector3d(l[1] - inShip.x(), l[2] - inShip.y(), l[3] - inShip.z()));
				double w = l[0];
				physShip.applyInvariantForce(new Vector3d(0, -w, 0));
				// arm x (0, -w, 0)
				physShip.applyInvariantTorque(new Vector3d(arm.z * w, 0, -arm.x * w));
				sum += w;
			}
			if (DEBUG) lastApplied = inShip == null || q == null ? Double.NaN : sum;
		} catch (Throwable t) {
			logOnce("applyForces", t);
		}
	}

	private static void logOnce(String where, Throwable t) {
		long n = ERRORS.getAndIncrement();
		if (n < 5) System.err.println("[RadarTurretLoad] " + where + " failed: " + t);
		if (n == 0) t.printStackTrace();   // the first one in full: a physics-thread failure is otherwise only a class name
	}
}
