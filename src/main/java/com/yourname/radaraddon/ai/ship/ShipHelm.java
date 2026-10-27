package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.compat.taov.TaovHelmBridge;
import com.yourname.radaraddon.compat.taov.TaovPilotOwner;
import com.yourname.radaraddon.vs2.VsHelmInducer;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;

/**
 * Which helm the ship AI drives (SH-2): the hull's own {@code ship_ai_core} (ShipCores; the helm physics is ours, VsHelmInducer through
 * VsPhysics) when it carries one, else TAOV's ai_helm (TaovHelmBridge, owner SHIP: the naval navigator muted, given back on release). Both
 * take the same two numbers, thrust (target forward speed) and pivot (target yaw rate about the ship's +Y). Do not build a hull with both:
 * the core wins and TAOV's helm would brake it. Top-level class.
 */
final class ShipHelm {
	private ShipHelm() {
	}

	/** The ship-local bow {x, y, z}: the core's FACING, else the first ai_helm's front; null when the hull has no helm at all. */
	static double[] bow(ServerLevel l, Object ship, long sid) {
		double[] core = ShipCores.bow(l, sid);
		if (core != null) return core;
		double[] probe = TaovHelmBridge.probe(l, ship);
		return probe == null ? null : new double[]{probe[0], probe[1], probe[2]};
	}

	/** True when the hull carries a ship AI core. */
	static boolean core(ServerLevel l, long sid) {
		return ShipCores.bow(l, sid) != null;
	}

	static boolean drive(ServerLevel l, Object ship, long sid, double[] bow, double thrust, double pivot, ShipLoadout lo) {
		if (core(l, sid)) {
			VsHelmInducer h = VsPhysics.helmController(ship);
			if (h == null) return false;
			h.command(thrust, pivot, bow[0], bow[1], bow[2], lo.accRate, lo.maxAcc, lo.angRate, lo.maxAngAcc);
			return true;
		}
		return TaovHelmBridge.drive(l, ship, TaovPilotOwner.SHIP, thrust, pivot);
	}

	static void release(ServerLevel l, Object ship) {
		VsHelmInducer h = VsPhysics.helmControllerIfPresent(ship);
		if (h != null) h.stop();
		TaovHelmBridge.release(l, ship, TaovPilotOwner.SHIP);
	}
}
