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
 * AIRC-3: the weight of the water inside a ship's chambers, and the lift of their dry room under the sea, put on the ship on the physics thread, every physics step. The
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
	/**
	 * The lift of the chambers' dry room under the sea: newtons, the point it acts at (shipyard), newtons lost for every metre
	 * that point rises, the world height that point had when the lift was reckoned, the most the lift can come to. Null: none.
	 */
	private transient volatile double[] lift;
	private transient volatile long liftStamp;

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

	/**
	 * The chambers' dry room under the sea pushes up with `lift` newtons at (x, y, z) of the shipyard, which stood at world
	 * height `height` when this was reckoned; for every metre that point rises since, `perMetre` newtons less (more as it sinks),
	 * between none and `most`. So the push follows the ship's own height in every physics step, not the height it had at the
	 * last tick: a spring that answers late feeds a ship's bobbing instead of calming it. No lift: none.
	 */
	public void lift(double lift, double x, double y, double z, double perMetre, double height, double most) {
		if (!(most > 0) || !Double.isFinite(lift) || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Double.isFinite(perMetre) || !Double.isFinite(height) || !Double.isFinite(most)) {
			this.lift = null;
			return;
		}
		this.lift = new double[]{Math.max(lift, 0), x, y, z, Math.max(perMetre, 0), height, most};
		liftStamp = System.nanoTime();
	}

	@Override
	public void applyForces(PhysShip physShip) {
		if (physShip == null) return;
		lifting(physShip);
		double[] l = load;
		if (l == null) return;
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

	private void lifting(PhysShip physShip) {
		double[] l = lift;
		if (l == null) return;
		try {
			if (System.nanoTime() - liftStamp > EXPIRE_NS) {
				lift = null;
				return;
			}
			if (physShip.isStatic()) return;
			ShipTransform tf = physShip.getTransform();
			if (tf == null) return;
			Vector3dc inShip = tf.getPositionInShip(), inWorld = tf.getPositionInWorld();
			Quaterniondc q = tf.getShipToWorldRotation();
			if (inShip == null || inWorld == null || q == null) return;
			Vector3d arm = q.transform(new Vector3d(l[1] - inShip.x(), l[2] - inShip.y(), l[3] - inShip.z()));
			double up = Math.min(Math.max(l[0] - l[4] * (inWorld.y() + arm.y - l[5]), 0), l[6]);
			if (!(up > 0)) return;
			physShip.applyInvariantForce(new Vector3d(0, up, 0));
			// arm x (0, up, 0)
			physShip.applyInvariantTorque(new Vector3d(-arm.z * up, 0, arm.x * up));
		} catch (Throwable t) {
			logOnce("lifting", t);
		}
	}

	private static void logOnce(String where, Throwable t) {
		if (ERRORS.getAndIncrement() < 5) System.err.println("[RadarFlood] " + where + " failed: " + t);
	}
}
