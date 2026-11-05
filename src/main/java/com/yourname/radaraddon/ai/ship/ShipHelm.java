package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.compat.taov.TaovHelmBridge;
import com.yourname.radaraddon.compat.taov.TaovPilotOwner;
import com.yourname.radaraddon.vs2.VsHelmInducer;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;

/**
 * Which helm the ship AI drives: TAOV's ai_helm when the hull carries one (TaovHelmBridge, owner SHIP: the naval navigator muted, given
 * back on release; SH-4 rule: a TAOV block already on the hull keeps its job, the core never applies the same force twice), else the
 * hull's own {@code ship_ai_core} (SH-2; the helm physics is ours, VsHelmInducer through VsPhysics). Both take the same two numbers,
 * thrust (target forward speed) and pivot (target yaw rate about the ship's +Y). Top-level class.
 */
final class ShipHelm {
	private ShipHelm() {
	}

	/** The ship-local bow {x, y, z}: the ai_helm's front when the hull carries one (it drives), else the core's FACING; null without either. */
	static double[] bow(ServerLevel l, Object ship, long sid) {
		double[] probe = TaovHelmBridge.probe(l, ship);
		if (probe != null) return new double[]{probe[0], probe[1], probe[2]};
		return ShipCores.bow(l, sid);
	}

	/** True when the hull carries a ship AI core. */
	static boolean core(ServerLevel l, long sid) {
		return ShipCores.bow(l, sid) != null;
	}

	/** The hull carries a TAOV ai_helm (then it drives, and rights, the hull). */
	static boolean taovHelm(ServerLevel l, Object ship) {
		return TaovHelmBridge.probe(l, ship) != null;
	}

	static boolean drive(ServerLevel l, Object ship, long sid, double[] bow, double thrust, double pivot, ShipLoadout lo) {
		if (core(l, sid) && !taovHelm(l, ship)) {
			VsHelmInducer h = VsPhysics.helmController(ship);
			if (h == null) return false;
			h.command(thrust, pivot, bow[0], bow[1], bow[2], lo.accRate, lo.maxAcc, lo.angRate, lo.maxAngAcc);
			return true;
		}
		return TaovHelmBridge.drive(l, ship, TaovPilotOwner.SHIP, thrust, pivot);
	}

	/** SH-4: the core keeps the hull afloat at {@code draft} (its buoyancy inducer); nothing for a hull without a core. */
	static boolean buoyancy(ServerLevel l, Object ship, long sid, double submersion, double draft, boolean taovBuoyant) {
		if (!core(l, sid)) return false;
		VsHelmInducer h = VsPhysics.helmController(ship);
		if (h == null) return false;
		h.buoyancy(submersion, draft, taovBuoyant);
		return true;
	}

	/** The factor the core's buoyancy has settled on (0 without an inducer). */
	static double buoyantFactor(Object ship) {
		VsHelmInducer h = VsPhysics.helmControllerIfPresent(ship);
		return h == null ? 0 : h.buoyantFactor();
	}

	static void release(ServerLevel l, Object ship) {
		VsHelmInducer h = VsPhysics.helmControllerIfPresent(ship);
		if (h != null) h.stop();
		TaovHelmBridge.release(l, ship, TaovPilotOwner.SHIP);
	}
}
