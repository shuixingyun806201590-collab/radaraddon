package com.yourname.radaraddon.campaign.contest;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * CZ-G: what the game side keeps per contested site between seconds (not saved: a restart starts the cooldowns over, at worst one
 * early unit): the wave it counted for, tanks alive last second (a drop starts a tank cooldown), cooldown ends, its squads, how many
 * units it sent (turns the roads), when its wave stopped being fought, log throttles. Pure Java, top-level (tick path).
 */
public final class ContestGroundState {
    /** lastTanks -1: not counted yet this wave (the first count starts no cooldown). */
    public int wave = -1, lastTanks = -1, sent;
    public final List<Long> tankCooldowns = new ArrayList<>(), squadCooldowns = new ArrayList<>();
    public final List<Integer> squads = new ArrayList<>();
    /** Campaign clock its wave stopped being fought (-1: being fought). */
    public long overSince = -1;
    /** Log throttles (campaign clock of the last line; far in the past at first - not Long.MIN_VALUE, clock minus that overflows). */
    public long lastRoadLog = -1_000_000_000L, lastSpotLog = -1_000_000_000L, lastSquadLog = -1_000_000_000L;

    /** Cooldowns of `cds` still running at `clock` (the expired ones are dropped). */
    public static int running(List<Long> cds, long clock) {
        for (Iterator<Long> it = cds.iterator(); it.hasNext(); ) if (it.next() <= clock) it.remove();
        return cds.size();
    }

    /**
     * A new wave: every slot fresh - the cooldowns of the last wave do not carry over, its squads are gone (soldiers leave when a wave
     * is over), and tanks sent home in between are not losses (the count starts over).
     */
    public void newWave(int w) {
        wave = w;
        tankCooldowns.clear();
        squadCooldowns.clear();
        squads.clear();
        lastTanks = -1;
        overSince = -1;
    }
}
