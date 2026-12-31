package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Visibility uses nearest chests. A round instead prioritises bodies on its actual line. */
public final class SoldierBodies {
    private SoldierBodies() {}

    private static List<SoldierMob> pool(ServerLevel l,SoldierBody me){
        List<SoldierMob> pool = new ArrayList<>();
        if (me.side() == SoldierSide.ENEMY) pool.addAll(FriendGroup.all(l));
        else if (me.side() == SoldierSide.FRIENDLY) for (SiegeSoldier o : SiegeInfantry.everyone()) if (o.level() == l) pool.add(o);
        FrontPlatoon.opponents(l,me,pool);
        return pool;
    }

    private static boolean hostile(ServerLevel l,SoldierBody me,SoldierMob o){
        return o!=me.mob() && o.level()==l && o.isAlive() && SoldierSide.hostile(me.side(),o.side());
    }

    // Keep only the best entries. A front-line member can also occur in a town register.
    static <T> void insert(List<T> nearest,double[] ranks,T target,double rank){
        int n=nearest.size();
        if(!Double.isFinite(rank) || n==ranks.length && rank>=ranks[n-1] || nearest.contains(target))return;
        if(n==ranks.length)nearest.remove(--n);
        int i=n;
        while(i>0 && ranks[i-1]>rank){
            ranks[i]=ranks[i-1];
            i--;
        }
        ranks[i]=rank;
        nearest.add(i,target);
    }

    static List<SoldierMob> hostiles(ServerLevel l,SoldierBody me,Vec3 eye,double range,SoldierMob cue){
        int max=SoldierPathBudget.NPC_CANDIDATES;
        var nearest=new ArrayList<SoldierMob>(max);
        double[] ranks=new double[max];
        for(var o:pool(l,me)){
            if(!hostile(l,me,o))continue;
            double rank=eye.distanceToSqr(o.getX(),o.getY()+o.getBbHeight()*.62,o.getZ());
            if(rank<=range*range)insert(nearest,ranks,o,rank);
        }
        // A window report can occupy one slot but cannot bypass local sight or jump the distance order.
        if(cue!=null && !cue.isPassenger() && hostile(l,me,cue) && !nearest.contains(cue)){
            double rank=eye.distanceToSqr(cue.getX(),cue.getY()+cue.getBbHeight()*.62,cue.getZ());
            if(rank<=range*range){
                if(nearest.size()==max)nearest.remove(max-1);
                insert(nearest,ranks,cue,rank);
            }
        }
        return nearest;
    }

    static <T> void scan(List<T> nearest,long tick,double distance,Predicate<T> visible){
        int found=0;
        for(T target:nearest){
            if(!SoldierPathBudget.ray(tick,1,distance))break;
            if(visible.test(target) && ++found==3)break;
        }
    }

    static List<SoldierMob> along(ServerLevel l,SoldierBody me,double[] origin,double[] direction,double range,int max){
        var nearby=new ArrayList<SoldierMob>(max);
        double[] ranks=new double[max],box=new double[6];
        for(var o:pool(l,me))if(hostile(l,me,o))
            insert(nearby,ranks,o,shotRank(origin,direction,o.getBoundingBox(),range,box));
        return nearby;
    }

    // A four-block corridor also covers near misses and the outer pellets. Exact entries outrank all misses.
    static double shotRank(double[] o,double[] d,AABB b,double range,double[] box){
        double x=(b.minX+b.maxX)*.5-o[0],y=(b.minY+b.maxY)*.5-o[1],z=(b.minZ+b.maxZ)*.5-o[2];
        double t=x*d[0]+y*d[1]+z*d[2];
        if(t< -2 || t>range+2 || x*x+y*y+z*z-t*t>16)return Double.POSITIVE_INFINITY;
        box[0]=b.minX-.1;box[1]=b.minY-.1;box[2]=b.minZ-.1;
        box[3]=b.maxX+.1;box[4]=b.maxY+.1;box[5]=b.maxZ+.1;
        double enter=SoldierShot.enter(o,d,box,range);
        return enter>=0?enter:range+3+t;
    }
}
