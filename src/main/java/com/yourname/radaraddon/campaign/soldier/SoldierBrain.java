package com.yourname.radaraddon.campaign.soldier;

import java.util.Random;

/**
 * PL-016 S8: a soldier's state machine, one step per server tick. Priorities: get out of a campaign tank's way; reload when empty
 * (in cover if hit and cover is near); fight a target in sight (shoulder, then the kind's bursts; the shoulder SAM waits for its
 * seeker to hold the aircraft); when hit in the open, run to nearby cover first; the MG keeps firing at where the target was for a
 * moment after it ducks (suppression); with nothing in sight, top up a low magazine, walk to the squad's point, then hold there.
 * Outputs the pose (SoldierPose), where to move and whether to fire this tick. Pure Java, top-level.
 */
public final class SoldierBrain {
    public static final int MOVE = 0, HOLD = 1, ENGAGE = 2, RELOAD = 3, COVER = 4, YIELD = 5;
    static final String[] NAMES = {"move", "hold", "engage", "reload", "cover", "yield"};
    /** Moves the brain asks for. */
    public static final int GO_NONE = 0, GO_GOAL = 1, GO_COVER = 2, GO_ASIDE = 3;
    /** Ticks a lost target keeps the weapon up (searching) before the soldier moves on. */
    public static final int SEARCH = 40;
    /** Ticks the MG keeps firing at the last seen point after losing sight. */
    public static final int SUPPRESS = 30;
    /** Longest run to cover before fighting again from wherever the soldier got to. */
    public static final int COVER_RUN = 60;
    /** After a run to cover, this long before another (no endless dodging). */
    public static final int COVER_REST = 200;

    public final int kind;
    public final SoldierGun gun;
    public int state = HOLD;
    /** Outputs of the last step. */
    public int pose = SoldierPose.HOLD, go = GO_NONE;
    public boolean fire, suppress, aiming;
    int lost = Integer.MAX_VALUE / 2, coverT, coverRest, lockT;

    public SoldierBrain(int kind) {
        this.kind = SoldierKind.clamp(kind);
        gun = new SoldierGun(this.kind);
    }

    public SoldierBrain step(SoldierSense s, Random rng) {
        fire = false;
        suppress = false;
        if (coverRest > 0) coverRest--;
        lost = s.target ? 0 : Math.min(Integer.MAX_VALUE / 2, lost + 1);
        lockT = s.target && s.locked ? lockT + 1 : 0;
        state = choose(s);
        aiming = state == ENGAGE;
        gun.tick(aiming);
        switch (state) {
            case YIELD: pose = SoldierPose.WALK; go = GO_ASIDE; break;
            case RELOAD: pose = SoldierPose.RELOAD; go = s.hurt && !s.inCover && s.coverNear ? GO_COVER : GO_NONE; break;
            case COVER: pose = SoldierPose.WALK; go = GO_COVER; coverT++; break;
            case ENGAGE: {
                pose = SoldierPose.AIM;
                go = GO_NONE;
                boolean seekerOk = !SoldierKind.antiAir(kind) || lockT >= SoldierKind.VERBA_LOCK;
                boolean sight = s.target || suppressing();
                if (sight && seekerOk && !s.friendlyInLine && gun.ready()) {
                    suppress = !s.target;
                    gun.fire(rng);
                    fire = true;
                }
                break;
            }
            case MOVE: pose = SoldierPose.WALK; go = GO_GOAL; break;
            default: pose = SoldierPose.HOLD; go = GO_NONE;
        }
        if (state != COVER && coverT > 0) { coverT = 0; coverRest = COVER_REST; }
        return this;
    }

    private int choose(SoldierSense s) {
        if (s.yieldTank) return YIELD;
        if (gun.reloading()) return RELOAD;
        if (s.target) {
            // hit in the open with cover close by: run there first (once in a while), then fight from it
            if (state == COVER && coverT < COVER_RUN && !s.inCover) return COVER;
            if (s.hurt && !s.inCover && s.coverNear && coverRest == 0 && !SoldierKind.antiAir(kind) && state != COVER) return COVER;
            return ENGAGE;
        }
        if (suppressing() || state == ENGAGE && lost < SEARCH) return ENGAGE;
        if (gun.low()) { gun.reload(); return RELOAD; }
        if (s.goal && !s.atGoal) return MOVE;
        return HOLD;
    }

    /** The MG fires on at the last seen point for a moment after the target ducks. */
    private boolean suppressing() {
        return kind == SoldierKind.LMG && lost > 0 && lost <= SUPPRESS && gun.shouldered();
    }

    public String stateName() {
        return NAMES[state];
    }
}
