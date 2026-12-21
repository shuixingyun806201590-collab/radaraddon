package com.yourname.radaraddon.campaign;

/** Deterministic lifecycle gates, shared by the director and transition checks. */
public final class CampaignConvoyRules {
    // Old saves can contain nonuniform spacing. Sweep the actual convoy footprint
    // continuously from the rearmost truck, then extend beyond the lead.
    static int firstSection(CampaignConvoy convoy){
        int first=Integer.MAX_VALUE;
        for(var vehicle:convoy.vehicles)if(vehicle.unit.alive())first=Math.min(first,convoy.roadIndex(vehicle.sample));
        return first==Integer.MAX_VALUE?-1:Math.max(0,first/16-(convoy.reverse?12:1));
    }
    static int lastSection(CampaignConvoy convoy){
        int last=-1;
        for(var vehicle:convoy.vehicles)if(vehicle.unit.alive())last=Math.max(last,convoy.roadIndex(vehicle.sample));
        return last<0?-1:Math.min((convoy.x.length-1)/16,last/16+(convoy.reverse?1:12));
    }
    static boolean matches(com.yourname.radaraddon.campaign.road.RoadLine road,CampaignConvoy c){
        if(c.reverse){
            if(road.n!=c.x.length)return false;
            for(int i=0;i<road.n;i++){
                int j=c.roadIndex(i);
                if(c.x[j]!=road.x[i] || c.y[j]!=road.y[i] || c.z[j]!=road.z[i])return false;
            }
            return true;
        }
        return road.n==c.x.length && java.util.Arrays.equals(road.x,c.x)
                && java.util.Arrays.equals(road.y,c.y) && java.util.Arrays.equals(road.z,c.z);
    }
    static final int GAP=72, LEAD=176, MIN_SEPARATION=56;
    static boolean separated(net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){
        double x=a.x-b.x,z=a.z-b.z;
        return x*x+z*z>=MIN_SEPARATION*MIN_SEPARATION;
    }
    static int follow(int current,int proposed,int leader){
        return Math.max(current,Math.min(proposed,leader-GAP));
    }
    public static final long QUIET_TICKS=6000;
    private CampaignConvoyRules(){}
    public static long quietSince(long now,long since,double distance,boolean projectile){
        if(!Double.isFinite(distance)&&distance!=Double.POSITIVE_INFINITY)return -1;
        if(distance<=4500||projectile)return -1;
        return since<0||since>now?now:since;
    }
    public static boolean maySleep(long now,long since,long hit){return since>=0&&now-Math.max(since,hit)>=QUIET_TICKS;}
    public static int readyStart(long[] done,int length){
        int run=0;
        for(int s=0;s<length/16 && (s>>>6)<done.length;s++){
            run=(done[s>>>6]&(1L<<(s&63)))==0?0:run+1;
            if(run>=15)return (s-14)*16+LEAD;
        }
        return -1;
    }
    public static int advance(int sample,int length,boolean movable){return Math.min(length-1,Math.max(0,sample)+(movable?9:0));}
}
