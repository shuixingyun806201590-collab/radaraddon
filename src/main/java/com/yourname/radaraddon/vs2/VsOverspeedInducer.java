package com.yourname.radaraddon.vs2;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

/**
 * VSPEED-1 (card 3.2, option E): keeps a fast crewed ship from running into terrain VS has not taken into physics yet, which
 * Krunch treats as solid (the ship would lose all its speed in one step). Every physics step: the hull's footprint, as the server
 * last saw it ({@link OverspeedSnapshot}, world coordinates) moved by how far the ship's centre has gone since, is swept along the
 * ship's horizontal velocity of this very step ({@link OverspeedMath#room}), and the speed from which the ship still stops before
 * the first column that is not ready, sqrt(2 * decel * room), is the limit. Above it the ship is slowed along -v so that the net
 * deceleration stays within decel: decel plus what its own thrust adds, less what its own brakes already take (measured over the
 * last 5 steps), aMax in all; aMax at once when the footprint already touches such a
 * column (a teleport, a server that stalled: the next snapshot puts it right). An old snapshot is kept (a lagging server renews it
 * every tick it completes); only one not renewed for STALE_NS (10 s of wall clock: the guard stopped looking after this ship, or
 * the server did not finish a tick for 10 s) is dropped and the limit lifted, logged (code review C5).
 * <p>
 * Pushes the PhysShip directly on the physics thread, as {@link VsFloodInducer} does; the business side only reaches it through
 * {@link VsPhysics#speedLimit} / {@link VsPhysics#clearSpeedLimit}. Attached with setAttachment (kept in memory, not saved).
 * Static ships are skipped; nothing here wakes one. Any number that is not finite: no force this step (a NaN force stops VS's
 * physics thread, TK-019). Top-level class.
 */
public final class VsOverspeedInducer implements ShipForcesInducer {
	/** A drop of the speed along the last direction larger than this in one step, not from this inducer, is a wall hit (L1). */
	static final double WALL_DROP = 20.0;
	/**
	 * A snapshot not renewed for this long (10 s of wall clock) is dropped and the limit lifted, logged once: the guard stopped
	 * looking after this ship (it went to another world, an error). A server that merely lags keeps renewing it every tick.
	 */
	static final long STALE_NS = 10_000_000_000L;
	private static final AtomicLong ERRORS = new AtomicLong(), STALE_LOGS = new AtomicLong();

	private transient volatile OverspeedSnapshot snap;
	private final AtomicInteger steps = new AtomicInteger(), limitedSteps = new AtomicInteger(), walls = new AtomicInteger();
	private transient volatile double lastAllowed = Double.POSITIVE_INFINITY, lastRoom = Double.POSITIVE_INFINITY, lastSpeed;
	private transient volatile double maxNetDecel;
	// physics thread only
	private transient boolean havePrev;
	private transient double prevVx, prevVz, prevH, prevBrake;
	/** N2 (review 8.2): the thrust estimate is the mean of the last 5 steps (a blast or a bump in one step does not double the brake). */
	private final transient double[] aRing = new double[5];
	private transient int aCount;

	public VsOverspeedInducer() {
	}

	@Nullable
	static VsOverspeedInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			VsOverspeedInducer existing = s.getAttachment(VsOverspeedInducer.class);
			if (existing != null) return existing;
			VsOverspeedInducer created = new VsOverspeedInducer();
			s.setAttachment(VsOverspeedInducer.class, created);
			return created;
		} catch (RuntimeException e) {
			logOnce("attach", e);
			return null;
		}
	}

	@Nullable
	static VsOverspeedInducer peek(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			return s.getAttachment(VsOverspeedInducer.class);
		} catch (RuntimeException e) {
			logOnce("peek", e);
			return null;
		}
	}

	void publish(@Nullable OverspeedSnapshot s) {
		snap = s != null && s.valid() ? s : null;
	}

	void clear() {
		snap = null;
	}

	/** {allowed m/s, room m, speed m/s, steps, limited steps, wall hits, largest net deceleration while limiting m/s^2} since the last call. */
	public double[] takeStats() {
		double[] r = {lastAllowed, lastRoom, lastSpeed, steps.getAndSet(0), limitedSteps.getAndSet(0), walls.getAndSet(0), maxNetDecel};
		maxNetDecel = 0;
		return r;
	}

	@Override
	public void applyForces(PhysShip physShip) {
		if (physShip == null) return;
		steps.incrementAndGet();
		OverspeedSnapshot s = snap;
		if (s == null) {
			havePrev = false;
			aCount = 0;
			lastAllowed = Double.POSITIVE_INFINITY;
			return;
		}
		try {
			if (System.nanoTime() - s.nanos > STALE_NS) {
				snap = null;
				havePrev = false;
				lastAllowed = Double.POSITIVE_INFINITY;
				if (STALE_LOGS.getAndIncrement() < 5) com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Overspeed] ship {}: limit not renewed for 10 s, lifted", physShip.getId());
				return;
			}
			if (physShip.isStatic()) {
				havePrev = false;
				return;
			}
			Vector3dc[] kv = VsWheelInducer.kinematics(physShip);
			ShipTransform tf = physShip.getTransform();
			Vector3dc pos = tf == null ? null : tf.getPositionInWorld();
			if (kv == null || pos == null) return;
			double vx = kv[0].x(), vz = kv[0].z(), vh = Math.hypot(vx, vz);
			double dt = VsWheelInducer.physicsDt(System.nanoTime());
			if (!Double.isFinite(vh) || !Double.isFinite(pos.x()) || !Double.isFinite(pos.z()) || !(dt > 0)) return;
			lastSpeed = vh;
			double aOther = 0;
			if (havePrev && prevH > 0.5) {
				double alongNow = (vx * prevVx + vz * prevVz) / prevH;
				double change = alongNow - prevH; // from all forces, ours included
				aRing[aCount++ % aRing.length] = change / dt + prevBrake; // ours was -prevBrake along the old direction
				double sum = 0;
				int n = Math.min(aCount, aRing.length);
				for (int i = 0; i < n; i++) sum += aRing[i];
				aOther = sum / n;
				boolean wall = -change - prevBrake * dt > WALL_DROP;
				if (wall) walls.incrementAndGet();
				// code review C4: a wall step is not braking; keep it out of the largest net deceleration
				else if (prevBrake > 0) maxNetDecel = Math.max(maxNetDecel, -change / dt);
			}
			double brake = 0;
			if (vh > 0.5) {
				double need = vh * vh / (2 * s.decel) + s.margin + 32;
				double room = OverspeedMath.roomMoved(s.minX, s.minZ, s.maxX, s.maxZ, s.refX, s.refZ, pos.x(), pos.z(), vx, vz, s.ready, need);
				double allowed = OverspeedMath.allowed(room - s.margin, s.decel);
				lastRoom = room;
				lastAllowed = allowed;
				if (vh > allowed + 0.5) {
					// felt deceleration <= decel: our share is decel plus the pilot's own thrust (aOther > 0), less his own braking (aOther < 0;
					// container fix3-seated-250: with braking pilots ignored the net deceleration reached 110 m/s^2). aMax only when the hull
					// already touches a column not in physics.
					double cap = room <= 0 ? s.aMax : Math.max(0, Math.min(s.aMax, s.decel + Math.min(aOther, s.aMax)));
					brake = Math.min((vh - allowed) / dt, cap);
					double m = VsWheelInducer.massOf(physShip, Double.NaN);
					if (brake > 0 && m > 0 && Double.isFinite(m) && Double.isFinite(brake)) {
						double k = -brake * m / vh;
						physShip.applyInvariantForce(new Vector3d(vx * k, 0, vz * k));
						limitedSteps.incrementAndGet();
					} else brake = 0;
				}
			} else {
				lastAllowed = Double.POSITIVE_INFINITY;
				lastRoom = Double.POSITIVE_INFINITY;
			}
			prevVx = vx;
			prevVz = vz;
			prevH = vh;
			prevBrake = brake;
			havePrev = true;
		} catch (RuntimeException e) {
			havePrev = false;
			logOnce("applyForces", e);
		}
	}

	private static void logOnce(String where, Throwable t) {
		if (ERRORS.getAndIncrement() < 5) com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Overspeed] {} failed", where, t);
	}
}
