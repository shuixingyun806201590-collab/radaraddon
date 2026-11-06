package com.yourname.radaraddon.campaign.soldier;

import java.util.Random;

/**
 * PL-016 S8: one soldier's weapon timing - shoulder first (SoldierKind.RAISE), then bursts at the kind's rate with pauses between,
 * a magazine, and a reload that blocks fire for the kind's reload time. The shoulder SAM uses the same machine: one "round" per
 * launch, its reload is the launcher cooldown. Ticked once per server tick by the soldier's goal. Pure Java, top-level.
 */
public final class SoldierGun {
    public final int kind;
    public int rounds, reloadLeft, cooldown, burstLeft, raised;
    /** Rounds fired since spawn (tests and the debug line). */
    public int fired;

    public SoldierGun(int kind) {
        this.kind = SoldierKind.clamp(kind);
        rounds = SoldierKind.MAGAZINE[this.kind];
    }

    /** One tick. aiming: the soldier holds the weapon shouldered at a target this tick (a reload drops the shoulder). */
    public void tick(boolean aiming) {
        if (reloadLeft > 0 && --reloadLeft == 0) rounds = SoldierKind.MAGAZINE[kind];
        if (cooldown > 0) cooldown--;
        raised = aiming && reloadLeft == 0 ? raised + 1 : 0;
    }

    public boolean reloading() {
        return reloadLeft > 0;
    }

    public boolean shouldered() {
        return raised >= SoldierKind.RAISE;
    }

    /** The trigger may be pulled this tick. */
    public boolean ready() {
        return reloadLeft == 0 && cooldown == 0 && rounds > 0 && shouldered();
    }

    /** Fires one round (call only when ready). The burst, the pause after it and an empty magazine's reload follow from the kind. */
    public void fire(Random rng) {
        if (!ready()) return;
        if (burstLeft <= 0) burstLeft = between(rng, SoldierKind.BURST[kind]);
        rounds--;
        burstLeft--;
        fired++;
        if (rounds <= 0) { reload(); return; }
        cooldown = burstLeft > 0 ? SoldierKind.INTERVAL[kind] : Math.max(SoldierKind.INTERVAL[kind], between(rng, SoldierKind.PAUSE[kind]));
    }

    /** Starts a reload (an empty magazine starts one itself; the brain also tops up a half-empty one when there is no target). */
    public void reload() {
        if (reloadLeft > 0) return;
        reloadLeft = SoldierKind.RELOAD[kind];
        burstLeft = 0;
        raised = 0;
        cooldown = 0;
    }

    /** Below half a magazine (the brain reloads in a lull). */
    public boolean low() {
        return rounds * 2 < SoldierKind.MAGAZINE[kind];
    }

    static int between(Random rng, int[] range) {
        return range[0] + (range[1] > range[0] ? rng.nextInt(range[1] - range[0] + 1) : 0);
    }
}
