package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.campaign.DispatchWire;
import net.minecraft.server.level.ServerLevel;

/** One pass per lead, retired with its GaPilot. Targets contain IDs and vectors only. */
final class GaStrikeReceipt {
	private int pass = -1;
	private long wingId;
	private GaTarget leadAim, wingAim;
	private boolean reported;

	static void fired(ServerLevel level, GaPilot shooter, int pass) {
		GaWing slot = shooter.flight;
		if (pass < 0 || shooter.nuke || shooter.target == null || slot.size != 2 || slot.leaderId <= 0) return;
		boolean wing = slot.role == GaWing.WING;
		if (wing && (!slot.inRun || slot.joinedPass != pass || slot.rank != 1)) return;
		GaPilot lead = wing ? GaDriver.pilot(slot.leaderId) : shooter;
		if (lead == null || lead.nuke || lead.shipId != slot.leaderId || lead.flight.role != GaWing.LEAD
				|| lead.flight.size != 2 || lead.flight.leaderId != lead.shipId) return;
		lead.strikeReceipt.record(level, lead, shooter, pass);
	}

	private void record(ServerLevel level, GaPilot lead, GaPilot shooter, int firingPass) {
		// A trailing wing may still be firing after the lead starts its next run.
		if (firingPass < pass) return;
		if (pass != firingPass) {
			pass = firingPass;
			leadAim = wingAim = null;
			reported = false;
		}
		if (reported) return;
		if (shooter == lead) leadAim = shooter.target;
		else {
			wingId = shooter.shipId;
			wingAim = shooter.target;
		}
		if (leadAim == null || !leadAim.same(wingAim)) return;
		GaPilot wing = GaDriver.pilot(wingId);
		if (wing == null || wing == lead || wing.flight.role != GaWing.WING || wing.flight.size != 2
				|| wing.flight.leaderId != lead.shipId || wing.flight.joinedPass != pass) return;
		reported = true;
		boolean leadBomb = lead.bomb || lead.jdam, wingBomb = wing.bomb || wing.jdam;
		String result = leadBomb && wingBomb ? "向同一目标协同投弹"
				: leadBomb ? "长机投弹，僚机向同一目标开火"
				: wingBomb ? "长机开火，僚机向同一目标投弹" : "向同一目标协同对地开火";
		// A returned hull can later fly a new sortie with the same ship ID and pass zero.
		String id = "ga:" + lead.shipId + ":" + wingId + ":" + pass + ":" + level.getGameTime();
		DispatchWire.report(level, "strike", id, "双机编队", shooter.target.pos, result);
	}
}
