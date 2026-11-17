package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.grapple.TetherStep;
import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;

/**
 * GRP-1 / TK-020: on every ship at either end of a grapple rope, every physics step ① publishes this ship's snapshot with
 * its inverse inertia ({@link TetherRegistry}), ② takes the reactions other ships' ropes posted to it, ③ computes the
 * ropes the main thread assigned to this ship ({@link TetherStep}). A static ship publishes nothing, drops its reactions
 * and pulls nothing (the main thread treats it as a fixed point). Attached with {@code setAttachment} (not saved; the
 * main thread re-attaches it every tick while the rope exists). Top-level class; entry {@code VsPhysics.tetherController}.
 */
public final class VsTetherInducer implements ShipForcesInducer {
	private static final AtomicLong ERRORS = new AtomicLong();
	/** Inverse inertia is re-read about once a second (reflection + inversion). */
	private static final long INERTIA_NANOS = 1_000_000_000L;
	private transient volatile long shipId;
	private transient double[] invInertia;
	private transient long inertiaAt = Long.MIN_VALUE;

	public VsTetherInducer() {}

	@Nullable
	public static VsTetherInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			VsTetherInducer existing = s.getAttachment(VsTetherInducer.class);
			if (existing != null) return existing;
			VsTetherInducer created = new VsTetherInducer();
			created.shipId = VsPhysics.shipId(ship);
			s.setAttachment(VsTetherInducer.class, created);
			return created;
		} catch (Throwable t) {
			logOnce("attach", t);
			return null;
		}
	}

	@Override
	public void applyForces(PhysShip physShip) {
		long id = shipId;
		if (physShip == null || id <= 0) return;
		try {
			long now = System.nanoTime();
			if (!TetherRegistry.active(id, now)) return;                       // idle: no rope touched this ship for 3 s
			boolean isStatic = physShip.isStatic();
			WheelBodyState body = isStatic ? null : body(physShip, now);
			if (body != null) TetherRegistry.publishBody(id, body, now);
			double[] r = TetherRegistry.drainReaction(id, now);
			if (isStatic || body == null) return;
			if (r != null) apply(physShip, r);
			Map<Long, TetherLink> links = TetherRegistry.links(id);
			if (links.isEmpty()) return;
			double[] out = TetherStep.ship(id, body, links, now, VsWheelInducer.physicsDt(now));
			if (out != null) apply(physShip, out);
		} catch (Throwable t) {
			logOnce("applyForces", t);
		}
	}

	@Nullable
	private WheelBodyState body(PhysShip physShip, long now) {
		WheelBodyState b = VsDeckInducer.readBody(physShip);
		if (b == null) return null;
		if (now - inertiaAt > INERTIA_NANOS || inertiaAt == Long.MIN_VALUE) {
			inertiaAt = now;
			invInertia = VsWheelInducer.invInertia(physShip);
		}
		return new WheelBodyState(b.com(), b.comShip(), b.rot(), b.vel(), b.omega(), b.mass(), invInertia);
	}

	private static void apply(PhysShip physShip, double[] r) {
		for (double v : r) if (!Double.isFinite(v)) return;
		if (r[0] != 0 || r[1] != 0 || r[2] != 0) physShip.applyInvariantForce(new Vector3d(r[0], r[1], r[2]));
		if (r[3] != 0 || r[4] != 0 || r[5] != 0) physShip.applyInvariantTorque(new Vector3d(r[3], r[4], r[5]));
	}

	private static void logOnce(String where, Throwable t) {
		if (ERRORS.getAndIncrement() < 5) System.err.println("[RadarTether] " + where + " failed: " + t);
	}
}
