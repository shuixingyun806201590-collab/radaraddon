package com.yourname.radaraddon.campaign.soldier;

import java.util.Random;

/**
 * PL-016 S8 / SOLDIER-2: a soldier's state machine, one step per server tick. Priorities: get out of a campaign tank's way;
 * reload when empty (in cover if hit and cover is near); with a target in sight: run to cover when hit in the open, take the
 * squad's turn to move up (ADVANCE: to a cover spot ahead or a flank spot, never the MG, never while the squad's other team is
 * moving - SoldierSquad), change cover every few seconds of a fire fight (REPOSITION through COVER), otherwise fight (shoulder,
 * then the kind's bursts; the shoulder SAM waits for its seeker); the MG keeps firing at where the target was for a moment after
 * it ducks; with nothing in sight: hunt the last seen spot (HUNT), top up a low magazine, walk to the squad's point, hold there
 * and move about the sector every so often (PATROL) - user 11-09 "也不怎么移动". Outputs the pose (SoldierPose), the move asked
 * for and whether to fire this tick. Pure Java, top-level.
 */
public final class SoldierBrain {
    public static final int MOVE = 0, HOLD = 1, ENGAGE = 2, RELOAD = 3, COVER = 4, YIELD = 5, ADVANCE = 6, HUNT = 7, PATROL = 8,
            ANGLE = 9, PEEK = 10, RETURN = 11, DUCK = 12, WAIT = 13;
    static final String[] NAMES = {"move", "hold", "engage", "reload", "cover", "yield", "advance", "hunt", "patrol", "angle", "peek", "return", "duck", "wait"};
    /** Moves the brain asks for (the goal turns them into points). */
    public static final int GO_NONE = 0, GO_GOAL = 1, GO_COVER = 2, GO_ASIDE = 3, GO_TACTIC = 4, GO_SEARCH = 5, GO_PATROL = 6,
            GO_PEEK = 7, GO_RETURN = 8, GO_DUCK = 9;
    /** SOLDIER-4A #3 (user 11-17 agreed): a rifleman covering a bounding squad mate fires a 3-round burst every 18 ticks at its own fresh sighting. */
    public static final int RIFLE_SUPPRESS_EVERY = 18, RIFLE_SUPPRESS_ROUNDS = 3;
    /** Ticks a lost target keeps the weapon up before the soldier goes hunting. */
    public static final int AIM_HOLD = 20;
    /** Ticks the MG keeps firing at the last seen point after losing sight. */
    public static final int SUPPRESS = 20;
    /** Longest run to cover before fighting again from wherever the soldier got to. */
    public static final int COVER_RUN = 60;
    /** After a run to cover, this long before another (no endless dodging). */
    public static final int COVER_REST = 200;
    /** A fight this long (ticks) before the soldier may move up on its team's turn; the longest single move up; rest after one. */
    public static final int ENGAGE_MIN = 18, ADVANCE_RUN = 60, ADVANCE_REST = 25;
    /** SOLDIER-4B3: a fight in the open this long (ticks) before the soldier goes to a firing position near it. */
    public static final int EXPOSED_MIN = 36;
    static final int REPLY_RANGE = 48, REPLY_TICKS = 18, VISIBLE_COVER_RUN = 24;
    /** Change cover after this many ticks of fighting from one spot: [min, max]. */
    public static final int[] REPOSITION = {100, 160};
    /** Hunt the last seen spot at most this long. */
    public static final int HUNT_MAX = 300;
    static final int PUSH_PAUSE = 10, PUSH_RETURN = 12;
    /** Hold at a point this long before moving on (patrol pause): [min, max]; one patrol move at most PATROL_RUN. */
    public static final int[] PATROL_AFTER = {60, 120};
    public static final int PATROL_RUN = 300;

    public final int kind;
    public final SoldierGun gun;
    public int state = HOLD;
    /** Outputs of the last step. */
    public int pose = SoldierPose.HOLD, go = GO_NONE;
    public boolean fire, suppress, aiming;
    boolean answering, movingFire;
    private int replyTicks, replyShots, peekReply;
    /** SOLDIER-4A: this step's shot was the first of a rifle suppression (the goal calls SUPPRESS). */
    public boolean suppressStart;
    int supT, supLeft;
    boolean rifleSup, supFired;
    /** Ticks since the current target was first seen (spread settles over SoldierShot.SETTLE). */
    public int onTarget;
    int lost = Integer.MAX_VALUE / 2, coverT, coverRest, lockT;
    int engageT, advanceT, advanceRest, huntT, holdT, patrolT;
    int repositionAt = REPOSITION[0], patrolAt = PATROL_AFTER[0];
    /** SOLDIER-3: reaction ticks for the current target, holding-an-angle / peek / back timers, rest between peeks. */
    int react = SoldierDuel.REACT, angleT, peekT, peekRest, returnT;
    public int peekType;
    /** SOLDIER-4B3: the running peek is a watch look (from HOLD); its RETURN goes back to the same hold. */
    boolean watchCycle;
    /**
     * SOLDIER-ANIM-P (riflemen, `tempo`): in the peek cycle PEEK -> RETURN -> WAIT -> PEEK; this peek's rounds and burst, whether it
     * saw the target and the ticks since, ticks settled at the spot, a direct hit since it started; the wait's length and ticks;
     * the last peek's type (a wide swing waits longer).
     */
    public final boolean tempo;
    boolean cycle, peekSeen, cycleHit;
    int peekShots, peekBurst, peekLostT, atPeekT, waitT, waitLen, cycleType;
    private boolean oneSideWait;
    private int dryPeeks;

    public SoldierBrain(int kind) {
        this.kind = SoldierKind.clamp(kind);
        gun = new SoldierGun(this.kind);
        tempo = this.kind == SoldierKind.RIFLE;
    }

    public SoldierBrain step(SoldierSense s, Random rng) {
        fire = false;
        suppress = false;
        answering = movingFire = false;
        if (!s.target || !s.seen || !s.hurt && !s.proactive) replyTicks = replyShots = 0;
        suppressStart = false;
        if (coverRest > 0) coverRest--;
        if (advanceRest > 0) advanceRest--;
        boolean had = lost == 0;
        // SOLDIER-3: the first round comes after a reaction time - shorter when the weapon was already up on the angle
        if (s.target && !had) react = SoldierDuel.react(gun.shouldered());
        if (peekRest > 0) peekRest--;
        lost = s.target ? 0 : Math.min(Integer.MAX_VALUE / 2, lost + 1);
        onTarget = s.target ? (had ? onTarget + 1 : 0) : 0;
        lockT = s.target && s.locked ? lockT + 1 : 0;
        if (s.target) huntT = 0;
        int before = state;
        oneSideWait = s.oneSide;
        // SOLDIER-ANIM-P: this peek so far (counted before the decision: 4 unseen ticks -> back on the 4th)
        if (state == PEEK) {
            if (s.target) { peekSeen = true; peekLostT = 0; } else if (peekSeen) peekLostT++;
            atPeekT = s.atPeek ? atPeekT + 1 : 0;
            if (s.newHit && !cycleHit) { cycleHit = true; peekReply = 8; }
        }
        // SOLDIER-4A #3: rifle suppression cadence - a burst of 3 every 18 ticks while it lasts
        boolean sup = rifleSuppress(s);
        if (sup) { if (supT % RIFLE_SUPPRESS_EVERY == 0) supLeft = RIFLE_SUPPRESS_ROUNDS; supT++; } else { supT = 0; supLeft = 0; supFired = false; }
        rifleSup = sup;
        state = choose(s);
        if (state != before) entered(before, rng);
        // SOLDIER-ANIM-P: a target found while peeking - the weapon is already on the known spot
        if (tempo && state == PEEK && s.target && !had) react = SoldierDuel.REACT_PREAIM;
        if ((state == PEEK || state == RETURN) && s.newHit && !cycleHit) {
            cycleHit = true;
            if (state == PEEK) peekReply = 8;
        }
        if (state == WAIT) waitT++;
        boolean running = state == COVER || s.retreating && (state == MOVE || state == ADVANCE);
        if (s.closeContact && visibleGunner(s) && !s.throwing && !gun.reloading()) {
            react = Math.min(react, 2);
            gun.raised = Math.max(gun.raised, SoldierKind.RAISE - 3);
        }
        movingFire = visibleGunner(s) && (running || state == ENGAGE && (s.hurt || answering || s.closeContact)
                && !SoldierDuel.mayFire(s.stoppedTicks) && s.targetDist <= REPLY_RANGE
                || state == PEEK && cycleHit && !s.peekReady);
        aiming = state == ENGAGE || state == ANGLE || state == PEEK || movingFire;
        gun.tick(aiming);
        switch (state) {
            case YIELD: pose = SoldierPose.WALK; go = GO_ASIDE; break;
            case DUCK: {
                // SOLDIER-4A: flat after a blast, then run to cover away from it; under an aircraft crouch at a roof / tree
                boolean run = s.duckSpot && !s.atDuckSpot && !s.duckProne;
                go = run ? GO_DUCK : GO_NONE;
                pose = s.duckProne ? SoldierPose.PRONE : run && s.duck == SoldierThreats.BLAST ? SoldierPose.RUSH : SoldierPose.CROUCH;
                break;
            }
            case RELOAD: pose = SoldierPose.RELOAD; go = s.hurt && !s.inCover && s.coverNear ? GO_COVER : GO_NONE; break;
            case COVER: pose = s.sprint ? SoldierPose.RUSH : s.moving ? SoldierPose.WALK : SoldierPose.CROUCH; go = GO_COVER; coverT++; break;
            case ADVANCE: pose = SoldierPose.RUSH; go = GO_TACTIC; advanceT++; break;
            case HUNT: pose = SoldierPose.WALK; go = GO_SEARCH; huntT++; break;
            case PATROL: pose = SoldierPose.WALK; go = GO_PATROL; patrolT++; break;
            case ANGLE: {
                pose = SoldierPose.AIM;
                go = GO_NONE;
                angleT++;
                // SOLDIER-4A #3: holding the angle while a squad mate bounds - suppress from it (the stance the player reads stays)
                if (sup && supLeft > 0 && !s.friendlyInLine && !s.throwing && gun.ready() && s.shotRay.getAsBoolean()) {
                    suppress = true;
                    gun.fire(rng);
                    fire = true;
                    supLeft--;
                    suppressStart = !supFired;
                    supFired = true;
                }
                break;
            }
            case PEEK: {
                pose = SoldierPose.AIM;
                go = GO_PEEK;
                peekT++;
                // SOLDIER-ANIM-P: the rifleman fires its short burst from the peek itself (settled at the spot, reacted)
                if (tempo && cycle && s.target && onTarget >= react && (s.peekReady || movingFire) && !s.friendlyInLine && !s.throwing && peekShots < peekBurst
                        && gun.ready() && s.shotRay.getAsBoolean()) {
                    if (peekShots == 0) gun.burstLeft = peekBurst;
                    gun.fire(rng);
                    fire = true;
                    peekShots++;
                    peekReply = 0;
                }
                break;
            }
            case RETURN: pose = SoldierPose.CROUCH; go = GO_RETURN; returnT++; break;
            case WAIT: pose = SoldierPose.CROUCH; go = GO_NONE; break;
            case ENGAGE: {
                pose = SoldierPose.AIM;
                go = GO_NONE;
                engageT++;
                boolean seekerOk = !SoldierKind.antiAir(kind) || lockT >= SoldierKind.VERBA_LOCK;
                boolean rifle = !s.target && !suppressing() && sup;
                boolean sight = s.target || suppressing() || rifle && supLeft > 0;
                // A close ambush permits a short, less accurate reply before settling.
                boolean reacted = !s.target || onTarget >= react;
                if (sight && seekerOk && reacted && (SoldierDuel.mayFire(s.stoppedTicks) || movingFire)
                        && !s.friendlyInLine && !s.throwing && gun.ready() && s.shotRay.getAsBoolean()) {
                    suppress = !s.target;
                    if (movingFire || answering) shortBurst(rng);
                    else { gun.fire(rng); fire = true; }
                    if (answering) replyShots++;
                    if (rifle) { supLeft--; suppressStart = !supFired; supFired = true; }
                }
                break;
            }
            case MOVE: pose = s.retreating || s.push && s.assault ? SoldierPose.RUSH : SoldierPose.WALK; go = GO_GOAL; break;
            default: pose = s.crouchWait ? SoldierPose.CROUCH : SoldierPose.HOLD; go = GO_NONE; holdT++;   // SOLDIER-4B3: crouched behind cover
        }
        if (running && movingFire && onTarget >= react && !s.friendlyInLine && !s.throwing
                && gun.ready() && s.shotRay.getAsBoolean()) shortBurst(rng);
        if (state != COVER && coverT > 0) { coverT = 0; coverRest = COVER_REST; }
        // SOLDIER-4B1: throwing the squad's smoke - stands, the throw pose (no shot above)
        if (s.throwing) { pose = SoldierPose.THROW; go = GO_NONE; }
        return this;
    }

    private boolean visibleGunner(SoldierSense s) {
        return s.target && s.seen && !SoldierKind.launcher(kind);
    }

    String noFireReason(SoldierSense s) {
        if (s.friendlyInLine) return "friendlyInLine";
        if (s.throwing) return "throwing";
        if (gun.reloading() || gun.rounds == 0) return "reload";
        if (!aiming) return state == COVER ? "coverState" : stateName();
        if (state == PEEK && !s.peekReady && !movingFire) return "peekReady";
        if (onTarget < react || !gun.shouldered()) return "react";
        if (!movingFire && state == ENGAGE && !SoldierDuel.mayFire(s.stoppedTicks)) return "stoppedTicks";
        if (gun.cooldown > 0) return "cooldown";
        return "rayBudget";
    }

    private int replySize() { return kind == SoldierKind.SNIPER ? 1 : 2; }

    private void shortBurst(Random rng) {
        if (gun.burstLeft <= 0 || gun.burstLeft > replySize()) gun.burstLeft = replySize();
        gun.fire(rng);
        fire = true;
    }

    /** Timers that start fresh with a state. */
    private void entered(int from, Random rng) {
        if (state == ENGAGE && from != ADVANCE) { engageT = 0; repositionAt = between(rng, REPOSITION); }
        if (state == ENGAGE && from == ADVANCE) engageT = 0;
        if (state == ADVANCE) advanceT = 0;
        if (from == ADVANCE) advanceRest = ADVANCE_REST;
        // SOLDIER-4B3 (review M4): back from a watch look the hold clock runs on (the patrol is not put off by every look)
        if (state == HOLD && !(from == RETURN && watchCycle)) { holdT = 0; patrolAt = between(rng, PATROL_AFTER); }
        if (state != PEEK && state != RETURN) watchCycle = false;
        if (state == PATROL) patrolT = 0;
        if (state == HUNT && from != HUNT) huntT = 0;
        if (state == ANGLE) angleT = 0;
        if (state == PEEK) peekT = 0;
        if (from == PEEK) peekRest = SoldierDuel.PEEK_REST;
        // SOLDIER-ANIM-P: a rifleman's peek - the weapon MOUNT ticks from the shoulder, a fresh burst; leaving it, the gun's own
        // burst and its pause do not carry into the next peek
        if (tempo && state == PEEK) {
            gun.raised = Math.max(gun.raised, SoldierKind.RAISE - SoldierDuel.MOUNT);
            if (!watchCycle) cycle = true;
            peekShots = 0;
            peekBurst = between(rng, SoldierDuel.PEEK_BURST);
            peekSeen = false;
            peekLostT = 0;
            atPeekT = 0;
            cycleHit = false;
            peekReply = 0;
            cycleType = peekType;
        }
        if (tempo && from == PEEK) {
            // review S4: three peeks in a row that saw the target and could not fire (no shot ray, a mate in the line): end the cycle
            dryPeeks = peekSeen && peekShots == 0 ? dryPeeks + 1 : 0;
            if (dryPeeks >= 3) { cycle = false; dryPeeks = 0; }
            gun.burstLeft = 0;
            gun.cooldown = Math.min(gun.cooldown, SoldierKind.INTERVAL[kind]);
        }
        if (state == WAIT) {
            waitT = 0;
            waitLen = between(rng, oneSideWait || cycleType == SoldierDuel.WIDE ? SoldierDuel.WAIT_ONE : SoldierDuel.WAIT_BOTH);
        }
        if (cycle && state != PEEK && state != RETURN && state != WAIT && state != RELOAD) cycle = false;
        if (state == RETURN) returnT = 0;
    }

    /**
     * The pose written to the entity: the brain's, or SIGNAL over an AIM while a contact call-out's hand sign runs. SOLDIER-ANIM-P
     * (integration 11-18): not while peeking or on the way back - the peek fires as it shows itself (the call-out still sounds).
     */
    public static int shownPose(int pose, int state, boolean signalling) {
        return signalling && pose == SoldierPose.AIM && state != PEEK && state != RETURN ? SoldierPose.SIGNAL : pose;
    }

    private int choose(SoldierSense s) {
        if (s.yieldTank) return YIELD;
        boolean push = s.push && s.goal && !s.atGoal && !s.fallback && !s.retreating;
        int back = push ? PUSH_RETURN : COVER_RUN;
        // SOLDIER-4A: a squad duck (aircraft / blast) - only while nothing is in sight: a soldier who sees a target fights on
        if (s.duck != SoldierThreats.NONE && !s.seen) return DUCK;
        // SOLDIER-ANIM-P (review M2): the squad falls back - a peek comes home first, then the cycle ends (the old rules run on)
        if (cycle && (s.fallback || s.retreating)) {
            if (state == PEEK || state == RETURN && !s.atOrigin && returnT < COVER_RUN) return RETURN;   // review r2 N1: capped as the cycle's own
            cycle = false;
        }
        // SOLDIER-ANIM-P: a magazine run dry while peeking - back home first, the reload there
        if (cycle && gun.reloading() && (state == PEEK || state == RETURN && !s.atOrigin && returnT < back)) return RETURN;
        if (gun.reloading()) return RELOAD;
        boolean anti = SoldierKind.antiAir(kind), launcher = SoldierKind.launcher(kind);
        int coverLimit = visibleGunner(s) ? VISIBLE_COVER_RUN : s.floorMove ? 180 : COVER_RUN;
        // A visible close attacker takes priority over cover, flanking and the next peek.
        if (s.closeContact && visibleGunner(s) && !s.throwing && !s.retreating && !(cycle && state == PEEK)) {
            cycle = watchCycle = false;
            return ENGAGE;
        }
        // Do not restart a peek loop when the objective is still ahead. Keep a committed bound
        // and let the covering team finish its burst before rejoining the push.
        if (push && !s.supporting && !s.throwing && !s.target && state != ADVANCE
                && (state != COVER || !s.committedCover || coverT >= 24)
                && (state != RETURN || s.atOrigin || returnT >= back)
                && (state != WAIT || waitT >= PUSH_PAUSE)
                && (lost >= PUSH_PAUSE || state == MOVE) && !suppressing()) {
            cycle = watchCycle = false;
            if (gun.low()) { gun.reload(); return RELOAD; }
            return MOVE;
        }
        if (s.throwing && state==ADVANCE && s.tacticPoint && !s.retreating) return ADVANCE;
        // Losing sight behind the destination wall does not cancel a committed path.
        if (!s.throwing && !cycle) {
            if (state == ADVANCE && s.relayMove && !s.arrived && advanceT < ADVANCE_RUN && s.tacticPoint) return ADVANCE;
            if (state == COVER && s.committedCover && coverT < coverLimit && !s.arrived && !s.retreating) return COVER;
            boolean seek = s.proactive && (!push || s.target && !s.assault)
                    && !(s.assault && s.mayMove && s.tacticPoint && !s.weak && advanceRest == 0)
                    && !s.supporting && !s.arrived;
            if (s.coverNear && state != COVER && !s.retreating && coverRest == 0
                    && (seek || s.hurt && !s.inCover && !anti)) {
                if (visibleGunner(s) && s.targetDist <= REPLY_RANGE && !s.weak && !s.friendlyInLine
                        && replyShots < replySize() && replyTicks < REPLY_TICKS) {
                    answering = true;
                    replyTicks++;
                    return ENGAGE;
                }
                if (seek) return COVER;
            }
            if (s.relayMove && s.mayMove && !s.arrived && s.tacticPoint && state != ADVANCE && advanceRest == 0
                    && (s.retreating || !s.weak && !launcher && state == ENGAGE && engageT >= ENGAGE_MIN)) return ADVANCE;
        }
        // No covering partner remains, or the retreat deadline is approaching.
        if (s.breakContact && s.retreating && !s.supporting && !s.throwing && s.goal && !s.atGoal) return MOVE;
        if (!push && s.posted && !s.target && !s.fallback && !cycle) {
            if (gun.low()) { gun.reload(); return RELOAD; }
            return ANGLE;
        }
        if (cycle && s.target) {
            // After a hit allow at most one live reply, bounded by the remaining peek time.
            int max = cycleType == SoldierDuel.WIDE ? SoldierDuel.PEEK_MAX_WIDE : SoldierDuel.PEEK_MAX_SHOULDER;
            if (state == PEEK && cycleHit) {
                if (!s.seen || s.weak || s.throwing || peekReply <= 0) return RETURN;
                peekReply--;
            }
            if (state == PEEK && peekShots < peekBurst && peekT < max && !s.friendlyInLine) return PEEK;
            if (state == PEEK) return RETURN;
            if (state == RETURN) return s.atOrigin || returnT >= back ? WAIT : RETURN;
            if (state == WAIT) { cycle = false; gun.raised = Math.max(gun.raised, SoldierKind.RAISE - SoldierDuel.MOUNT); }
        }
        if (s.target && tempo && watchCycle && state == PEEK) { watchCycle = false; cycle = true; return PEEK; }   // a watch look met a target
        if (s.target) {
            // hit in the open with cover close by: run there first (once in a while), then fight from it
            if (state == COVER && coverT < coverLimit && !s.inCover && s.coverNear && !s.arrived && !s.retreating) return COVER;
            if (s.hurt && !s.inCover && s.coverNear && coverRest == 0 && !anti && state != COVER && !s.retreating) return COVER;
            // SOLDIER-4B3: fighting in the open a while with a firing position near: go there (cover with a lean-out)
            if (!(push && s.assault) && !s.supporting && s.firePosNear && !s.inCover && !anti && state == ENGAGE && engageT >= EXPOSED_MIN && coverRest == 0) return COVER;
            // the squad's turn to move up: to a cover spot ahead or round the target's flank (never the MG, never the SAM)
            if (!s.relayMove && state == ADVANCE && advanceT < ADVANCE_RUN && s.tacticPoint && s.mayMove) return ADVANCE;
            // SOLDIER-4B1: falling back, every kind bounds (away from the threat) on its team's turn
            boolean bounder = s.retreating || !launcher && kind != SoldierKind.LMG && !s.weak;   // SOLDIER-4B3: not under half health
            if (!s.relayMove && bounder && s.mayMove && s.tacticPoint && state == ENGAGE && engageT >= ENGAGE_MIN && advanceRest == 0) return ADVANCE;
            // a fire fight from one spot for a while: change cover (a peek from somewhere else)
            if (!s.posted && !s.supporting && !anti && state == ENGAGE && engageT >= repositionAt && s.coverNear && coverRest == 0) return COVER;
            return ENGAGE;
        }
        if (cycle) {
            // SOLDIER-ANIM-P: the peek cycle with nothing in sight - look out, back, wait crouched, out again from the other side
            int max = cycleType == SoldierDuel.WIDE ? SoldierDuel.PEEK_MAX_WIDE : SoldierDuel.PEEK_MAX_SHOULDER;
            if (state == PEEK) {
                boolean lookedOut = atPeekT >= SoldierDuel.SHOULDER_LOOK;
                return cycleHit || peekSeen && peekLostT >= SoldierDuel.PEEK_LOST || !peekSeen && lookedOut || peekT >= max ? RETURN : PEEK;
            }
            if (state == RETURN) return s.atOrigin || returnT >= back ? WAIT : RETURN;
            if (state == RELOAD) return WAIT;   // the reload done: back to waiting
            if (state == WAIT) {
                if (s.newHit || waitT >= SoldierDuel.WAIT_MAX) cycle = false;   // a new hit unseen, or too long: the old rules
                else if (gun.low()) { gun.reload(); return RELOAD; }               // topped up while waiting, then back to waiting
                else if (waitT < waitLen || s.hurt) return WAIT;                     // a hit still remembered waits on (WAIT_MAX)
                else if (s.peek != SoldierDuel.NONE && lost < SoldierDuel.PEEK_WINDOW) { peekType = s.peek; return PEEK; }
                else if (s.peekBlocked && lost < SoldierDuel.PEEK_WINDOW) return WAIT;   // review M4: mates on both lean-out cells (WAIT_MAX caps)
                else cycle = false;
            }
        }
        if (suppressing() || (state == ENGAGE || state == ADVANCE) && lost < AIM_HOLD) return ENGAGE;
        // SOLDIER-4B1: falling back / holding the fall-back point: no hunt, angle, peek or patrol - the walk to the point only
        if (s.fallback && s.supporting) return rifleSup ? ENGAGE : ANGLE;
        if (s.fallback) {
            if (gun.low()) { gun.reload(); return RELOAD; }
            return s.goal && !s.atGoal ? MOVE : HOLD;
        }
        // SOLDIER-3 (CS2): hold the angle from cover for a moment; then peek - a shoulder look or a wide swing - and come back
        if (state == PEEK && peekT < SoldierDuel.PEEK_RUN && !(s.atPeek && peekType == SoldierDuel.SHOULDER && peekT >= Math.max(SoldierDuel.SHOULDER_LOOK, s.peekLook))) return PEEK;
        if (state == PEEK && peekType == SoldierDuel.SHOULDER) return RETURN;
        if (state == RETURN && returnT < back && !s.atOrigin) return RETURN;
        boolean angleOk = !anti && (s.searchPoint || s.lastKnown) && s.inCover && lost < SoldierDuel.ANGLE_MAX + AIM_HOLD;
        if (angleOk && (state == ENGAGE || state == ANGLE && angleT < SoldierDuel.ANGLE_MAX || state == RETURN)) return ANGLE;
        if (rifleSup && state == ANGLE) return ANGLE;
        if (rifleSup) return ENGAGE;
        // (SOLDIER-4B3 review M7: not again from PEEK itself - a wide swing past PEEK_RUN re-picked PEEK with no entered(), up to 12 s out)
        if (!launcher && s.peek != SoldierDuel.NONE && peekRest == 0 && lost < SoldierDuel.PEEK_WINDOW && state != PEEK) { peekType = s.peek; return PEEK; }
        if (gun.low()) { gun.reload(); return RELOAD; }
        // lost the target: go and look where it was last seen, then get on with the objective
        // lost the target: look where it was last seen, or the town's search cell for this soldier (SOLDIER-2b), then the objective
        if (s.searchPoint && !s.atSearch && huntT < HUNT_MAX) return HUNT;
        if (s.goal && !s.atGoal) return MOVE;
        // SOLDIER-4B3: a watch from cover - a shoulder look out to the lean-out cell now and then (after move, before patrol)
        if (s.watchPeek && !launcher && state == HOLD && peekRest == 0) { peekType = SoldierDuel.SHOULDER; watchCycle = true; return PEEK; }
        if (state == PATROL && patrolT < PATROL_RUN && !s.atPatrol) return PATROL;
        if (state == HOLD && holdT >= patrolAt && s.goal && !s.noPatrol) return PATROL;
        return HOLD;
    }

    /** The MG fires on at the last seen point for a moment after the target ducks. */
    private boolean suppressing() {
        return kind == SoldierKind.LMG && lost > 0 && lost <= SUPPRESS && gun.shouldered();
    }

    /** SOLDIER-4A #3: a rifleman covering a bounding squad mate, weapon up, the target gone but seen with its own eyes lately. */
    private boolean rifleSuppress(SoldierSense s) {
        return kind == SoldierKind.RIFLE && !s.target && s.overwatch && s.seenFresh && gun.shouldered() && !gun.reloading();
    }

    static int between(Random rng, int[] range) {
        return range[0] + (range[1] > range[0] ? rng.nextInt(range[1] - range[0] + 1) : 0);
    }

    public String stateName() {
        return NAMES[state];
    }
}
