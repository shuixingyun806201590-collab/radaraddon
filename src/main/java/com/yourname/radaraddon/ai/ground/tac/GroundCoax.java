package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-21 coaxial machine gun (user 11-13 "并列机枪加上"): the T-72's PKT beside the main gun - it shoots where the main gun points,
 * so it fires only while the gun is laid within {@code coaxCone} of the target. Bursts of {@code coaxBurst} rounds every
 * {@code coaxGap} ticks (10 a second), {@code coaxPause} ticks between bursts, a belt of {@code coaxBelt} rounds changed in
 * {@code coaxReload} ticks, {@code coaxAmmo} rounds in all. The game fires each round as a hitscan from the muzzle
 * ({@code GroundTacGun}), the bench as a dispersion roll. Pure Java, top-level, one per tank.
 */
public final class GroundCoax {
	private final GroundTacRules rules;
	private int burstLeft, beltLeft, ammo;
	private long next = Long.MIN_VALUE, reloadUntil = Long.MIN_VALUE;
	/** Rounds fired so far (diagnostics, bench). */
	public int fired;

	public GroundCoax(GroundTacRules rules) {
		this.rules = rules;
		this.ammo = rules.coaxAmmo;
		this.beltLeft = Math.min(rules.coaxBelt, ammo);
	}

	/**
	 * This tick: {@code want} = the planner asks for the coax on a target, {@code aimErrDeg} = the main gun's angle off its solution.
	 * True when one round goes now (the caller fires it); the burst / belt bookkeeping is done here.
	 */
	public boolean trigger(long now, boolean want, double aimErrDeg) {
		if (now < reloadUntil) return false;
		if (beltLeft <= 0) {
			if (ammo <= 0) return false;
			beltLeft = Math.min(rules.coaxBelt, ammo);
			reloadUntil = now + rules.coaxReload;
			burstLeft = 0;
			return false;
		}
		if (!want || !(aimErrDeg <= rules.coaxCone)) {
			burstLeft = 0;   // a burst interrupted ends; the next starts fresh once back on target
			return false;
		}
		if (next != Long.MIN_VALUE && now < next) return false;
		if (burstLeft <= 0) burstLeft = rules.coaxBurst;
		burstLeft--;
		beltLeft--;
		ammo--;
		fired++;
		next = now + (burstLeft > 0 ? rules.coaxGap : rules.coaxPause);
		if (beltLeft <= 0 && ammo > 0) {
			beltLeft = Math.min(rules.coaxBelt, ammo);
			reloadUntil = now + rules.coaxReload;
		}
		return true;
	}

	public int ammo() {
		return ammo;
	}
}
