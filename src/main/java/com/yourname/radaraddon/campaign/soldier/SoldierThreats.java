package com.yourname.radaraddon.campaign.soldier;

import java.util.Random;

/**
 * SOLDIER-4A (PL-022 #14 #15): a squad's reaction to a low aircraft overhead (a "drone": any player VS hull flying low and close -
 * there is no server-side drone sound to hear, card 2) and to a blast nearby (artillery). Both put the squad into DUCK until
 * {@code until}: the soldiers without a target in sight drop flat (blast: {@link #PRONE} ticks, then cover away from the blast) or
 * crouch under a roof or a tree (aircraft); a soldier with a target in sight fights on (user 11-17). Repeated triggers only
 * extend {@code until} (idempotent: max), never past {@link #MAX} ticks from the first; an aircraft duck that ran its course
 * leaves the squad deaf to aircraft for {@link #AIR_COOLDOWN} ticks; a blast while ducking for an aircraft takes over. Pure
 * Java, top-level.
 */
public final class SoldierThreats {
    public static final int NONE = 0, AIR = 1, BLAST = 2;
    /** Blast: a squad member within this 3-D distance of the blast. */
    public static final double BLAST_RANGE = 24;
    /** Aircraft: horizontal distance, and height above the ground under it: at least MIN_AGL (CampaignIntel's "airborne"), below MAX_AGL. */
    public static final double AIR_RANGE = 48, MIN_AGL = 6, MAX_AGL = 40;
    /** pickAir's range (3-D, before its filter): the corner of the 48 x 40 box. */
    public static final double AIR_PICK = 64;
    /** Duck lengths: a blast (longest flat 80 + run to cover 60), an aircraft; cap from the first trigger; aircraft cool-down. */
    public static final int BLAST_HOLD = 140, AIR_HOLD = 140, MAX = 400, AIR_COOLDOWN = 400;
    /** Flat on the ground after a blast: [min, max] ticks. */
    public static final int[] PRONE = {40, 80};
    /** Running to the cover found after the blast: at most this long. */
    public static final int RUN = 60;
    /** Two soldiers' ducking spots (aircraft) at least this far apart. */
    public static final double SPREAD = 5;
    /** Cells a roof search may visit (from the shared flood budget). */
    public static final int ROOF_NODES = 64;

    private SoldierThreats() {}

    public static boolean blastHits(double dx, double dy, double dz) {
        return dx * dx + dy * dy + dz * dz <= BLAST_RANGE * BLAST_RANGE;
    }

    /** Campaign hulls never reach here (CampaignCiws.pickAir skips them). */
    public static boolean airQualifies(double horizontal, double agl) {
        return horizontal <= AIR_RANGE && agl >= MIN_AGL && agl < MAX_AGL;
    }

    /** The campaign's own fire does not make its soldiers duck: a soldier's round / missile, or one stamped CampaignSource. */
    public static boolean ownSource(boolean fromSoldier, boolean stampedCampaign) {
        return fromSoldier || stampedCampaign;
    }

    /** Does this soldier follow its squad's duck: the shoulder SAM not for aircraft; one hit directly (not by a blast) leaves it. */
    public static boolean follows(int duckKind, boolean antiAir, boolean leftByHit) {
        return duckKind != NONE && !(duckKind == AIR && antiAir) && !leftByHit;
    }

    public static final int PHASE_PRONE = 0, PHASE_RUN = 1, PHASE_STAY = 2;

    /** Blast duck phase for a soldier: flat for proneLen ticks, then running to cover for RUN ticks, then staying put. */
    public static int phase(long sinceStart, int proneLen) {
        if (sinceStart < proneLen) return PHASE_PRONE;
        return sinceStart - proneLen <= RUN ? PHASE_RUN : PHASE_STAY;
    }

    public static int prone(Random rng) {
        return SoldierBrain.between(rng, PRONE);
    }
}
