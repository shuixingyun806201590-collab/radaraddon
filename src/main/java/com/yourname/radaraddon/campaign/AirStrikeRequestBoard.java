package com.yourname.radaraddon.campaign;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.campaign.SquadThreatMemory.Contact;

public final class AirStrikeRequestBoard {
    private static final class Order {
        Contact c;
        long pilot,until;
    }
    private final Map<String,Order> orders=new LinkedHashMap<>();

    public void post(Contact c){
        Order r=orders.remove(c.key());
        if(r==null)r=new Order();
        r.c=c;
        if(orders.size()>=64)orders.remove(orders.keySet().iterator().next());
        orders.put(c.key(),r);
    }
    public Vec3 claim(long now,long pilot,Vec3 own,boolean rotor,Vec3 direct,boolean priority){
        orders.values().removeIf(r->now-r.c.lastObservedTick()>500);
        Order best=null;
        double high=-1e6;
        for(Order r:orders.values()){
            Contact c=r.c;
            double range=own.distanceTo(c.position());
            if(range>(rotor?950:2600) || now-c.lastObservedTick()>120 || other(r,pilot,now))continue;
            boolean same=direct!=null && direct.distanceToSqr(c.position())<12*12;
            if(priority && (!same || c.priority()!=0))continue;
            double score=-10000*Math.min(2,c.priority())-range*(rotor?1:.2)
                +(rotor && c.urgent()?800:0)+(!rotor && c.house()==null?160:0)+(same?60:0)
                +(r.pilot==pilot && now<r.until?400:0);
            for(Order q:orders.values())if(q!=r && now-q.c.lastObservedTick()<100
                    && c.position().distanceToSqr(q.c.position())<26*26)score+=rotor?15:65;
            if(score>high){high=score;best=r;}
        }
        if(best==null){
            if(direct!=null)for(Order r:orders.values())if(other(r,pilot,now)
                && direct.distanceToSqr(r.c.position())<144)return null;
            return direct;
        }
        for(Order r:orders.values())if(r!=best && r.pilot==pilot)r.pilot=0;
        if(best.pilot!=pilot || best.until<=now){best.pilot=pilot;best.until=now+500;}
        return direct!=null && direct.distanceToSqr(best.c.position())<144?direct:best.c.position();
    }
    private static boolean other(Order r,long pilot,long now){return r.pilot!=0 && r.pilot!=pilot && now<r.until;}

    public Vec3 entry(ServerLevel l,Vec3 at,Vec3 own,int length){
        Vec3 best=null;
        double high=-1e9;
        for(int i=0;i<8;i++){
            double a=i*Math.PI/4, x=Math.sin(a),z=Math.cos(a);
            Vec3 start=at.add(-900*x,130,-900*z);
            double score=100-start.distanceTo(own)*.002;
            for(Order r:orders.values()){
                if(l.getGameTime()-r.c.lastObservedTick()>160)continue;
                if(inside(at,r.c.position(),x,z,length))score+=6-r.c.priority();
                if(inside(at,r.c.observer(),x,z,length))score-=60;
            }
            for(int step=-3;step<=2;step++){
                int bx=(int)Math.floor(at.x+x*length*step/4),bz=(int)Math.floor(at.z+z*length*step/4);
                var ch=l.getChunkSource().getChunkNow(bx>>4,bz>>4);
                if(ch!=null)score-=Math.max(0,ch.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,bx&15,bz&15)-at.y-3);
            }
            if(score>high){high=score;best=start;}
        }
        return best;
    }
    private static boolean inside(Vec3 at,Vec3 p,double x,double z,int length){
        double dx=p.x-at.x,dz=p.z-at.z;
        return Math.abs(dx*x+dz*z)<=length*.5 && Math.abs(dx*z-dz*x)<=12;
    }
}
