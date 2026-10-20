package com.yourname.radaraddon.deadlystrike.learn;

/**
 * Fast stand-in used by the training bridge.
 * It calls the production rule, mask, and lead check, then records no launch and no hit.
 */
public final class DsApproxEnv {

	public static final String DIFFERENCE = "no Minecraft world, no entity, no damage; hits stay UNKNOWN; "
			+ "dt may be more than one tick; this is not the game";

	private DsLearnEpisode episode;
	private int generation;
	private double range = 300;
	private boolean closing = true;
	private int rounds = 4;
	private boolean threatened;
	private boolean lost;
	private double reward;

	public DsLearnEpisode episode() {
		return episode;
	}

	public DsLearnEpisode reset(long shipId) {
        if (shipId <= 0) throw new IllegalArgumentException("ship");
		if (episode != null) {
			episode.seal(Math.max(0, episode.lastTick), true);
		}
		generation++;
		range = 300; closing = true; rounds = 4; threatened = false; lost = false; reward = 0;
		episode = DsLearnEpisode.open(shipId, generation);
		return episode;
	}

	public DsLearnObs observation() {
		return new DsLearnObs(lost, threatened, closing, true, rounds > 0, range, 0.4);
	}

	public double reward() { return reward; }

	/** Applies one action and returns the step. A legal gun does not invent a hit. */
	public DsLearnTransition act(DsRuleAction action, long tick) {
		if (episode == null || episode.sealed || action == null || !episode.room() || tick < 0
				|| (episode.lastTick >= 0 && tick <= episode.lastTick)) return null;
		DsLearnObs before = observation();
		boolean legalGun = action == DsRuleAction.GUN && before.gun() && DsLearnShot.legal(before.lead);
		if (action == DsRuleAction.BREAK_OFF) { range = Math.min(4000, range + 100); closing = false; threatened = false; }
		else if (action == DsRuleAction.CONTINUE && closing) range = Math.max(0, range - 50);
		else if (action == DsRuleAction.SWITCH_TARGET) lost = false;
		else if (action == DsRuleAction.REFORM) closing = true;
		else if (legalGun) rounds = Math.max(0, rounds - 1);
		reward = DsLearnReward.ammo(legalGun ? 1 : 0) + DsLearnReward.time(1);
		DsLearnTransition row = new DsLearnTransition(episode.nextDecision(), tick, observation(), action, legalGun,
				0, 0L, legalGun || action != DsRuleAction.GUN ? DsLearnKind.UNKNOWN : DsLearnKind.REJECT);
		episode.lastTick = tick; episode.rows.add(row);
		return row;
	}

	public DsLearnTransition step(DsLearnObs obs, long tick, int dt) {
		if (episode == null || episode.sealed || obs == null || dt < 1 || dt > DsLearnBudget.MAX_STEP_TICKS
                || tick < 0 || (episode.lastTick >= 0 && (tick <= episode.lastTick || tick - episode.lastTick < dt))) {
			return null;
		}
		boolean gun = obs.gun();
		DsRuleAction proposed = DsRuleBaseline.choose(obs.lost, obs.threatened, obs.closing, gun,
				obs.aligned && gun, obs.ammo, DsLearnRange.encode(obs.range));
		DsLearnKind outcome = proposed == DsRuleAction.GUN && !DsLearnShot.legal(obs.lead)
				? DsLearnKind.REJECT : DsLearnKind.UNKNOWN;
		DsLearnTransition row = new DsLearnTransition(episode.nextDecision(), tick, obs, proposed, false, 0, 0L, outcome);
		if (!episode.room()) {
			episode.truncated = true;
			episode.drops++;
			return null;
		}
		episode.lastTick = tick;
		episode.rows.add(row);
		return row;
	}
}
