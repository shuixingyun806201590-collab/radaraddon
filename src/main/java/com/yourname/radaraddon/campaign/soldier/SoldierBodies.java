package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignCitySiege;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Visibility uses nearest chests. A round instead prioritises bodies on its actual line. */
public final class SoldierBodies {
    private SoldierBodies() {}

    static boolean urban(SoldierBody me) {
        if (!(me instanceof SoldierMob mob) || mob.front!=null || mob.level().dimension()!=Level.OVERWORLD) return false;
        if (mob instanceof SiegeSoldier s) return CampaignCitySiege.besieged(s.town());
        return mob instanceof FriendlySoldier f && (CampaignCitySiege.besieged(f.homeTown)
                || SiegeInfantry.inBattlefield(f.getX(),f.getZ()));
    }

    static boolean ready(SoldierMob target) {
        return target != null && target.isAlive() && !target.isRemoved() && !target.isPassenger() && !target.bleedingOut();
    }

    // Server thread only. A new pass starts with zero entries. No reference to a target is kept here.
    private static final double[] CLOSE_RANKS = new double[3];

    /** Only a shortlist. The goal must still pay for sight through terrain, ships and smoke. */
    static int close(ServerLevel l,SoldierBody me,SoldierMob[] out) {
        java.util.Arrays.fill(out,null);
        int n = me.side()==SoldierSide.FRIENDLY ? SiegeInfantry.closeEnemies(l,me,out) : FriendGroup.closeEnemies(l,me,out);
        for (var candidate : FrontPlatoon.field()) n = consider(l,me,candidate,out,n);
        return n;
    }

    static int consider(ServerLevel l,SoldierBody me,SoldierMob candidate,SoldierMob[] out,int count) {
        double d = me.mob().distanceToSqr(candidate);
        if (d>144 || !hostile(l,me,candidate) || !ready(candidate)) return count;
        return insertClose(out,CLOSE_RANKS,count,candidate,d);
    }

    static <T> int insertClose(T[] out,double[] ranks,int count,T candidate,double d) {
        int limit = Math.min(out.length,ranks.length);
        if (!(d>=0 && d<=144) || limit==0) return count;
        int i = 0;
        for (; i<count && ranks[i]<=d; i++) if (out[i]==candidate) return count;
        if (i>=limit) return count;
        for (int k=Math.min(count,limit-1); k>i; k--) {
            out[k]=out[k-1];
            ranks[k]=ranks[k-1];
        }
        out[i]=candidate;
        ranks[i]=d;
        return Math.min(limit,count+1);
    }

    /** The normal muzzle is .25 below the eye. Raised fire passes its own muzzle explicitly. */
    static boolean blocks(SoldierMob me,Vec3 from,Vec3 aim,AABB mate) {
        return crosses(from,aim,mate,Math.abs(from.y-me.getEyeY())<1e-5);
    }

    /** Segment against the current hit box with the same margin as shotRank. No corridor beyond the aim point. */
    static boolean crosses(Vec3 from,Vec3 aim,AABB box,boolean shoulder) {
        double y=from.y-(shoulder?.25:0);
        double dx=aim.x-from.x,dy=aim.y-y,dz=aim.z-from.z;
        double length=Math.sqrt(dx*dx+dy*dy+dz*dz);
        if (length<.5) return false;
        double first=.5/length, last=1;
        for (int axis=0; axis<3; axis++) {
            double a=axis==0?from.x:axis==1?y:from.z;
            double d=axis==0?dx:axis==1?dy:dz;
            double low=(axis==0?box.minX:axis==1?box.minY:box.minZ)-.1;
            double high=(axis==0?box.maxX:axis==1?box.maxY:box.maxZ)+.1;
            if (Math.abs(d)<1e-12) {
                if (a<low || a>high) return false;
                continue;
            }
            double t0=(low-a)/d,t1=(high-a)/d;
            first=Math.max(first,Math.min(t0,t1));
            last=Math.min(last,Math.max(t0,t1));
            if (first>last) return false;
        }
        return true;
    }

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
        boolean city=urban(me);
        for(var o:pool(l,me)){
            if(!hostile(l,me,o) || city && (o.isRemoved() || o.isPassenger()))continue;
            double rank=eye.distanceToSqr(o.getX(),o.getY()+o.getBbHeight()*.62,o.getZ());
            if(rank<=range*range)insert(nearest,ranks,o,city && o.bleedingOut()?rank+range*range+1:rank);
        }
        // A window report can occupy one slot but cannot bypass local sight or jump the distance order.
        if(cue!=null && !cue.isPassenger() && (!city || ready(cue)) && hostile(l,me,cue) && !nearest.contains(cue)){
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
