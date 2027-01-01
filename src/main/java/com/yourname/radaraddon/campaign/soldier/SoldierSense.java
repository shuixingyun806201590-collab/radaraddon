package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8: what the soldier's brain reads each tick (the goal refreshes the expensive parts - targets, cover - on its own
 * cadence and carries them over between looks). Pure data, top-level.
 */
public final class SoldierSense {
    /** A target the kind may shoot is in sight (SoldierTargets.pick found one at the last look). */
    public boolean target;
    public double targetDist;
    /** The shoulder SAM's seeker holds the chosen aircraft this tick (IR capture matches the target). */
    public boolean locked;
    /** A point to go to (the director's target sector, spread per squad member); and whether we are there. */
    public boolean goal, atGoal;
    /** Active sector objective, never a manual guard or withdrawal. */
    public boolean push;
    /** Standing behind something solid toward the threat; a better spot was found nearby. */
    public boolean inCover, coverNear;
    /** Hit within the last 2 s. */
    public boolean hurt;
    /** A campaign tank close by with this soldier in or near its way (SoldierYield). */
    public boolean yieldTank;
    /** A friendly soldier or campaign hull sits on the line of fire: hold the trigger. */
    public boolean friendlyInLine;
    /** The navigation is still following a path. */
    public boolean moving;
    /** SOLDIER-2: the squad lets this member move now (SoldierSquad.mayMove: bounding overwatch). */
    public boolean mayMove = true;
    /** SOLDIER-2: a spot to move up to under fire (cover ahead toward the objective, or the target's flank) was found. */
    public boolean tacticPoint;
    /** SOLDIER-2: the target's last seen spot is known / reached (hunting). */
    public boolean searchPoint, atSearch;
    /** SOLDIER-2: the current patrol spot is reached. */
    public boolean atPatrol;
    /** SOLDIER-3 (CS2 duels): ticks the soldier has stood still (counter-strafe; default: long still). */
    public int stoppedTicks = 99;
    /** SOLDIER-3: the peek the goal picked (SoldierDuel NONE / SHOULDER / WIDE), its spot reached, back at where it started. */
    public int peek;
    public boolean atPeek, atOrigin = true;
    /** SOLDIER-4A: a target is actually in sight (aim) - not just an RPG soldier's old spot to shell (target may be true for that). */
    public boolean seen;
    /** A visible, active enemy infantryman within twelve blocks during an urban battle. */
    public boolean closeContact;
    /** SOLDIER-4A: the squad's duck (SoldierThreats NONE / AIR / BLAST; NONE when this soldier is exempt or was hit directly). */
    public int duck;
    /** SOLDIER-4A: still flat after the blast; a ducking spot (roof / cover) is known, and reached. */
    public boolean duckProne, duckSpot, atDuckSpot;
    /** SOLDIER-4A #3: a squad mate is bounding while this one covers; own sighting of the target within 100 ticks (not a trade). */
    public boolean overwatch, seenFresh;
    /**
     * SOLDIER-4A: asked as the last condition, at the moment the trigger would be pulled: takes the shot's ray
     * (SoldierPathBudget.ray); false - no shot this tick, no round spent. Nothing is taken for a shot that is not fired.
     */
    public java.util.function.BooleanSupplier shotRay = () -> true;
    /**
     * SOLDIER-4B1: the squad falls back or holds its fall-back point (SoldierSquad.skipPick): with nothing in sight no hunt,
     * angle, peek or patrol - only the walk to the point. retreating: on the way back only - every kind may bound (away).
     */
    public boolean fallback, retreating;
    /** SOLDIER-4B1: throwing the squad's smoke this tick - no shot (nothing taken: no round, no ray). */
    public boolean throwing;
    /** SOLDIER-4B3: under half health - no forward bound (falling back, ducking, cover runs still go). */
    public boolean weak;
    /** SOLDIER-4B3: fighting in the open with a firing position near (the goal's cover is set to it). */
    public boolean firePosNear;
    public boolean committedCover, proactive, assault, relayMove, breakContact, arrived, supporting, floorMove, sprint, posted;
    /** SOLDIER-4B3: a lost soldier's last spot is known (seenSoldier && lastSeen): the angle may be held without a hunt point. */
    public boolean lastKnown;
    /** SOLDIER-4B3: a watch look out from cover this tick (a shoulder peek to the lean-out cell); and how long to look (ticks). */
    public boolean watchPeek;
    public int peekLook = SoldierDuel.SHOULDER_LOOK;
    /** SOLDIER-4B3: holding a watch in a fight with soldiers - no patrol walks; waiting crouched behind the cover. */
    public boolean noPatrol, crouchWait;
    /**
     * SOLDIER-ANIM-P: hit directly this tick; at the peek spot and settled (within 0.3, horizontal speed under 0.1) - a peek may
     * fire; only one side to peek from (the wait is the longer one); a next peek is known (duel computed it, also while waiting).
     */
    public boolean newHit, peekReady, oneSide;
    /** SOLDIER-ANIM-P (review M4): both lean-out cells are being peeked from by squad mates - wait for the next round. */
    public boolean peekBlocked;
}
