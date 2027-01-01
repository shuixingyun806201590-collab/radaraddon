package com.yourname.radaraddon.campaign.soldier;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/** A single transfer beat. Teams compete for seats only with teams in the same town. */
final class SiegeWakeBudget {
    static final int ENTER=120, LEAVE=128;
    static final int SEARCH=13*13, AROUND=9*9, LOCAL=5*5;
    private double best=Double.POSITIVE_INFINITY;
    private int selected=-1;
    private boolean trailing;

    static boolean fits(int active,int count){
        return fits(active,0,count,RemoteSquads.CITY_LIMIT,false);
    }

    // The old defence mode shares all slots. In conquest each army has its own half,
    // including when an observer reaches one base long before the other army arrives.
    static boolean fits(int same,int other,int count,int limit,boolean conquest){
        return count>0 && same+other<=limit-count && (!conquest || same<=limit/2-count);
    }

    static double distance(List<Vec3> observers,Vec3 point){
        double d=Double.POSITIVE_INFINITY;
        for(var at:observers)d=Math.min(d,at.distanceToSqr(point));
        return d;
    }

    void consider(int index,double distanceSq,int active,int count){
        consider(index,distanceSq,active,0,count,RemoteSquads.CITY_LIMIT,false);
    }

    void consider(int index,double distanceSq,int same,int other,int count,int limit,boolean conquest){
        if(distanceSq>ENTER*ENTER || !fits(same,other,count,limit,conquest))return;
        boolean behind=conquest && same<other;
        if((behind && !trailing) || behind==trailing && distanceSq<best){
            trailing=behind;
            best=distanceSq;
            selected=index;
        }
    }

    int selected(){return selected;}

    static boolean outside(List<Vec3> observers,Vec3 point){
        return distance(observers,point)>LEAVE*LEAVE;
    }

    static boolean march(boolean firing,boolean settingUp,boolean manual){
        return !settingUp && (!firing || manual);
    }

    // The friendly register has five places. Keep a support slot and rotate the specialist.
    static int[] roster(SquadTemplate template,int slot){
        var roles=SquadTemplate.INFANTRY.roster(0);
        roles[0]=SoldierKind.LMG;
        var specialist=template==SquadTemplate.ANTI_TANK || template==SquadTemplate.MARKSMAN
                ?template:(slot&1)==0?SquadTemplate.ANTI_TANK:SquadTemplate.MARKSMAN;
        roles[2]=specialist.roster(0)[1];
        return roles;
    }

    // Full cycles, centre first, with an extra dense search around the first safe landing.
    static int sample(int step,boolean close){
        return close?(step*37+40)%AROUND:(step*47+84)%SEARCH;
    }
    static int localCell(int step){return (step*7+12)%LOCAL;}
}
