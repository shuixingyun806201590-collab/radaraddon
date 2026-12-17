package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/**
 * SOLDIER-4D2a: the other side's soldiers a soldier may see or hit - the campaign's look for the player's (FriendGroup's register
 * of this level), the player's look for the campaign's (SiegeInfantry's towns, this level only). Alive, hostile
 * (SoldierSide.hostile), within range horizontally, the nearest {@code max}. Server thread. Top-level class.
 */
public final class SoldierBodies {
    private SoldierBodies() {}

    /**
     * How many of the other side's soldiers this level has, capped at max (SoldierBrainGoal.lookRays: a look budgets rays only
     * for candidates that exist - none at all in a siege without the player's soldiers).
     */
    public static int count(ServerLevel l, SoldierBody me, int max) {
        int n = 0;
        if (me.side() == SoldierSide.ENEMY) n = FriendGroup.all(l).size();
        else if (me.side() == SoldierSide.FRIENDLY) for (SiegeSoldier o : SiegeInfantry.everyone()) if (o.level() == l && o.isAlive()) n++;
        return Math.min(n>=max?n:n+FrontPlatoon.opponents(l,me,null), max);
    }

    public static List<SoldierMob> hostiles(ServerLevel l, SoldierBody me, double range, int max) {
        List<SoldierMob> pool = new ArrayList<>();
        if (me.side() == SoldierSide.ENEMY) pool.addAll(FriendGroup.all(l));
        else if (me.side() == SoldierSide.FRIENDLY) for (SiegeSoldier o : SiegeInfantry.everyone()) if (o.level() == l) pool.add(o);
        FrontPlatoon.opponents(l,me,pool);
        List<SoldierMob> live = new ArrayList<>();
        var m = me.mob();
        for (SoldierMob o : pool) if (o != m && o.isAlive() && SoldierSide.hostile(me.side(), o.side())) live.add(o);
        double[] dist = new double[live.size()];
        for (int i = 0; i < dist.length; i++) dist[i] = Math.hypot(live.get(i).getX() - m.getX(), live.get(i).getZ() - m.getZ());
        List<SoldierMob> out = new ArrayList<>();
        for (int i : SoldierTargets.nearest(dist, range, max)) out.add(live.get(i));
        return out;
    }
}
