package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import com.yourname.radaraddon.campaign.CampaignIntel;
import net.minecraft.world.phys.Vec3;

/**
 * PL-016 S8: the real players of a level for the soldiers - spawn distance and reach, squad size, targets, contact, effects.
 * Fake players are left out (FarCoordEntityGuard.isForgeFakePlayer: Forge FakePlayer, TAOV's AiBoundFakePlayer seated on every
 * AI hull; user 11-06 log: "5 players near" in a one-player world turned a squad's spawn down). Top-level; server thread.
 */
public final class SoldierPlayers {
    private SoldierPlayers() {}

    public static List<ServerPlayer> of(ServerLevel l) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : l.players()) if (!FarCoordEntityGuard.isForgeFakePlayer(p)) out.add(p);
        return out;
    }

    static double distanceXZ(ServerLevel l,Vec3 origin){
        double best=Double.MAX_VALUE;
        for(ServerPlayer viewer:l.players()){
            if(viewer.isSpectator() || FarCoordEntityGuard.isForgeFakePlayer(viewer))continue;
            Vec3 p=at(l,viewer);
            if(p!=null)best=Math.min(best,Math.hypot(p.x-origin.x,p.z-origin.z));
        }
        return best;
    }

    /** Repeated virtual-unit queries should not copy the player list once per squad. */
    static boolean nearXZ(ServerLevel l,Vec3 p,double range){
        for(ServerPlayer viewer:l.players()){
            if(FarCoordEntityGuard.isForgeFakePlayer(viewer))continue;
            Vec3 at=at(l,viewer);
            if(at==null)continue;
            double dx=at.x-p.x,dz=at.z-p.z;
            if(dx*dx+dz*dz<range*range)return true;
        }
        return false;
    }

    /** SOLDIER-FIX1: one conversion per player per tick (overworld siege code; cleared on unload). */
    static final SoldierWhereCache WHERE = new SoldierWhereCache();

    /**
     * SOLDIER-FIX1 (TK-004): the player's world position for the soldiers - raw when it is in the world, else
     * CampaignIntel.playerPos, which must then be in the world too; null = skip this player (not "near" anything).
     */
    public static Vec3 at(ServerLevel l, ServerPlayer p) {
        double[] w = WHERE.get(l.getGameTime(), p.getUUID(), () -> SoldierWhere.pick(p.getX(), p.getY(), p.getZ(), () -> {
            Vec3 c = CampaignIntel.playerPos(p);
            return c == null ? null : new double[]{c.x, c.y, c.z};
        }));
        return w == null ? null : new Vec3(w[0], w[1], w[2]);
    }

    /** SOLDIER-FIX1: the world points of these players (skipped ones left out), for distance / count loops. */
    public static double[][] points(ServerLevel l, List<ServerPlayer> ps) {
        List<double[]> out = new ArrayList<>(ps.size());
        for (ServerPlayer p : ps) {
            Vec3 v = at(l, p);
            if (v != null) out.add(new double[]{v.x, v.y, v.z});
        }
        return out.toArray(new double[0][]);
    }
}
