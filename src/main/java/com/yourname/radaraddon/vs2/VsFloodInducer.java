package com.yourname.radaraddon.vs2;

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
 * AIRC-3: the weight of the water inside a ship's chambers, put on the ship on the physics thread, every physics step. The
 * server thread says once a tick how much the water weighs and where its centroid lies in the ship ({@link #load}); each
 * step the weight is applied straight down, and its torque about the centre of mass with the pose the ship has in that very
 * step (so it stays right while the ship rolls between two ticks). An inducer of its own, so the weight adds to whatever
 * else pushes the ship instead of taking turns with it in the shared hold, and nothing is ever woken: a static ship (held,
 * frozen by QoS, parked by a player) is skipped. A word older than EXPIRE_NS is dropped. Attached with
 * {@code setAttachment} (not saved: the chambers say it again after a reload). Top-level class.
 */
public final class VsFloodInducer implements ShipForcesInducer {
	static final long EXPIRE_NS = 2_000_000_000L;
	private static final AtomicLong ERRORS = new AtomicLong();
	/** Weight in newtons, then the water's centroid in shipyard coordinates; null: no water. Replaced whole, never written into. */
	private transient volatile double[] load;
	private transient volatile long stamp;

	public VsFloodInducer() {
	}

	@Nullable
	public static VsFloodInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			VsFloodInducer existing = s.getAttachment(VsFloodInducer.class);
			if (existing != null) return existing;
			VsFloodInducer created = new VsFloodInducer();
			s.setAttachment(VsFloodInducer.class, created);
			return created;
		} catch (Throwable t) {
			logOnce("attach", t);
			return null;
		}
	}

	@Nullable
	public static VsFloodInducer peek(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			return s.getAttachment(VsFloodInducer.class);
		} catch (Throwable t) {
			return null;
		}
	}

	/** The water inside weighs `weight` newtons and its centroid lies at (x, y, z) of the shipyard; no weight: none. */
	public void load(double weight, double x, double y, double z) {
		if (!(weight > 0) || !Double.isFinite(weight) || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			load = null;
			return;
		}
		load = new double[]{weight, x, y, z};
		stamp = System.nanoTime();
	}

	@Override
	public void applyForces(PhysShip physShip) {
		double[] l = load;
		if (l == null || physShip == null) return;
		try {
			if (System.nanoTime() - stamp > EXPIRE_NS) {
				load = null;
				return;
			}
			if (physShip.isStatic()) return;
			ShipTransform tf = physShip.getTransform();
			if (tf == null) return;
			Vector3dc inShip = tf.getPositionInShip();
			Quaterniondc q = tf.getShipToWorldRotation();
			if (inShip == null || q == null) return;
			// from the centre of mass to the water's centroid, as the ship lies in this step
			Vector3d arm = q.transform(new Vector3d(l[1] - inShip.x(), l[2] - inShip.y(), l[3] - inShip.z()));
			double w = l[0];
			physShip.applyInvariantForce(new Vector3d(0, -w, 0));
			// arm x (0, -w, 0)
			physShip.applyInvariantTorque(new Vector3d(arm.z * w, 0, -arm.x * w));
		} catch (Throwable t) {
			logOnce("applyForces", t);
		}
	}

	private static void logOnce(String where, Throwable t) {
		if (ERRORS.getAndIncrement() < 5) System.err.println("[RadarFlood] " + where + " failed: " + t);
	}
}
