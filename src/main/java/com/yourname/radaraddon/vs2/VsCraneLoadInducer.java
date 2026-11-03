package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;

/**
 * LIFT-2, on a VS craft hanging from crane ropes: every physics step, each rope (CraneLoadRegistry, published by the
 * crane's main thread) pulls at its point on the craft - only when taut, stiffness / damping from the reduced mass,
 * a little swing damping relative to the hook - and the total is capped at a few load weights (stability, not a lifting
 * limit). A crane standing on a ship gets the equal and opposite pull at its hook through DeckRegistry (its
 * VsDeckInducer applies it; one step late, as on the carrier deck). Pseudo-contact with the crane's Create blocks pushes
 * the craft out. Hook points are extrapolated from the last game tick. Attached with {@code setAttachment} (not saved;
 * the crane re-attaches it every tick while it holds the craft). Top-level class.
 */
public final class VsCraneLoadInducer implements ShipForcesInducer {
	private static final AtomicLong ERRORS = new AtomicLong();
	private transient volatile long shipId;
	/** Probe: this craft's last step (physics thread only) and how many steps ran. */
	private final transient double[] probe = new double[CraneLoadRegistry.PROBE_LEN];
	private transient long calls;

	public VsCraneLoadInducer() {}

	@Nullable
	public static VsCraneLoadInducer getOrCreate(@Nullable Object ship) {
		Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
		if (!(loaded instanceof LoadedServerShip s)) return null;
		try {
			VsCraneLoadInducer existing = s.getAttachment(VsCraneLoadInducer.class);
			if (existing != null) return existing;
			VsCraneLoadInducer created = new VsCraneLoadInducer();
			created.shipId = VsPhysics.shipId(ship);
			s.setAttachment(VsCraneLoadInducer.class, created);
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
			probe[CraneLoadRegistry.P_NANOS] = now;
			probe[CraneLoadRegistry.P_CALLS] = ++calls;
			probe[CraneLoadRegistry.P_STATIC] = physShip.isStatic() ? 1 : 0;
			probe[CraneLoadRegistry.P_FORCE] = 0;
			probe[CraneLoadRegistry.P_FY] = 0;
			if (physShip.isStatic()) {
				CraneLoadRegistry.probe(id, probe);
				return;
			}
			Map<UUID, CraneLoadLink> links = CraneLoadRegistry.links(id);
			CraneLoadContact contact = CraneLoadRegistry.contactOf(id, now);
			if (links.isEmpty() && contact == null) return;
			WheelBodyState b = VsDeckInducer.readBody(physShip);
			if (b == null) return;
			double[] out = CraneLoadStep.step(b, links, contact, now, probe);
			if (out != null) {
				probe[CraneLoadRegistry.P_FORCE] = Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]);
				probe[CraneLoadRegistry.P_FY] = out[1];
			}
			CraneLoadRegistry.probe(id, probe);
			if (out == null) return;
			if (out[0] != 0 || out[1] != 0 || out[2] != 0) physShip.applyInvariantForce(new Vector3d(out[0], out[1], out[2]));
			if (out[3] != 0 || out[4] != 0 || out[5] != 0) physShip.applyInvariantTorque(new Vector3d(out[3], out[4], out[5]));
		} catch (Throwable t) {
			logOnce("applyForces", t);
		}
	}

	private static void logOnce(String where, Throwable t) {
		if (ERRORS.getAndIncrement() < 5) System.err.println("[RadarCraneLoad] " + where + " failed: " + t);
	}
}
