package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignSiegeInfantryOrder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * PL-016 S8: the consumer side of the siege's infantry queue (CampaignCitySiege.infantryOrders, filled by the director one mixed
 * squad per order: kind 0, count 4-6). Takes fresh orders off the queue head (taking = accepting), drops stale ones, and splits
 * a squad into kinds under the per-town cap. Pure Java (the order class has no Minecraft types), top-level.
 */
public final class SoldierRoster {
    /** Order TTL (ticks of campaign clock), as the siege's own (CampaignCitySiege.ORDER_TTL). */
    public static final long ORDER_TTL = 30 * 20;

    private SoldierRoster() {}

    /** Every order on the queue, oldest first; stale ones (older than ttl) go to `dropped` (may be null) instead. */
    public static List<CampaignSiegeInfantryOrder> take(ArrayDeque<CampaignSiegeInfantryOrder> queue, long clock, long ttl,
                                                       List<CampaignSiegeInfantryOrder> dropped) {
        List<CampaignSiegeInfantryOrder> out = new ArrayList<>();
        while (!queue.isEmpty()) {
            CampaignSiegeInfantryOrder o = queue.pollFirst();
            if (clock - o.at > ttl || o.count <= 0) { if (dropped != null) dropped.add(o); continue; }
            out.add(o);
        }
        return out;
    }

    /**
     * Kinds of the soldiers to spawn for one order of `count` with `players` in town and `alive` soldiers already there:
     * SoldierSquads.size (4..6, at most 3 + players), trimmed to the room left under 24, composed by SoldierSquads.compose
     * (1 MG, a marksman from five, a shoulder SAM when someone flies). With fewer than four places left the MG and the shoulder
     * SAM come first. Empty when the town is full.
     */
    public static int[] squad(int count, int players, int alive, boolean flying) {
        int n = Math.min(SoldierSquads.size(count, players), SoldierSquads.room(alive));
        if (n <= 0) return new int[0];
        int[] full = SoldierSquads.compose(n, flying);
        if (full.length == n) return full;
        int[] out = new int[n];   // RIFLE everywhere
        out[0] = SoldierKind.LMG;
        if (flying && n > 1) out[n - 1] = SoldierKind.VERBA;
        return out;
    }
}
