package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.SiegeCommander;
import com.yourname.radaraddon.campaign.siege.SiegeCity;
import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeTerrain;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Survey once with the objectives. Five defence arcs per side, no retained terrain or entity references. */
final class SiegeFormation {
    private static final int LANES=5;
    private final Vec3[][] ready=new Vec3[2][SiegeCommander.LIMIT];
    private final Vec3[][] post;
    private final Vec3[][] left,right;
    private final Vec3[][] streets;
    private final Vec3[] waypoint=new Vec3[2*SiegeCommander.LIMIT];
    private final int[] squad=new int[waypoint.length],sector=new int[waypoint.length],leg=new int[waypoint.length];
    private final double[] deadline=new double[waypoint.length];

    SiegeFormation(SiegeSectors sec,SiegeTerrain ground){
        post=new Vec3[sec.zones.size()][2*LANES];
        left=new Vec3[post.length][2*LANES];
        right=new Vec3[post.length][2*LANES];
        streets=new Vec3[post.length][3];
        java.util.Arrays.fill(squad,-1);
        for(int side=0;side<2;side++){
            SiegeZone base=side==0?sec.layout.friendly:sec.layout.enemy;
            for(int i=0;i<ready[side].length;i++)
                ready[side][i]=dry(sec,ground,base,i*2.399963,12+i%4*6,ready[side]);
        }
        for(int k=0;k<post.length;k++){
            SiegeZone z=sec.zones.get(k);
            streetRoute(sec,ground,k,z);
            // Leave room for member offsets and rounding to the centre of a walkable block.
            int reach=(int)(sec.radius[k]*.75)-5;
            double axis=Math.atan2(sec.layout.enemy.z-z.z,sec.layout.enemy.x-z.x);
            for(int i=0;i<2*LANES;i++){
                double angle=axis+(i%LANES-2)*Math.PI*.4+(i<LANES?0:Math.PI);
                post[k][i]=dry(sec,ground,z,angle,Math.min(reach,12+i%3*3),post[k]);
                left[k][i]=dry(sec,ground,z,angle-.43,Math.min(reach-4,10),null);
                right[k][i]=dry(sec,ground,z,angle+.43,Math.min(reach,22),null);
            }
        }
    }

    // Both sides use the same approaches from the square. Never add them to the capture map.
    private void streetRoute(SiegeSectors sec,SiegeTerrain ground,int k,SiegeZone z){
        // A restored C can be on the outskirts. Approach the real town centre even on such a save.
        int cx=sec.layout.cx,cz=sec.layout.cz;
        boolean central=Math.hypot(z.x-cx,z.z-cz)<=sec.radius[k];
        SiegeZone toward=central?sec.zones.get(0):z;
        double angle=Math.atan2(toward.z-cz,toward.x-cx);
        double span=Math.hypot(toward.x-cx,toward.z-cz);
        streets[k][0]=street(sec,ground,cx+14*Math.cos(angle),cz+14*Math.sin(angle));
        double approach=Math.min(84,span*.29);
        streets[k][1]=street(sec,ground,cx+approach*Math.cos(angle),cz+approach*Math.sin(angle));
        streets[k][2]=street(sec,ground,(cx+toward.x)*.5,(cz+toward.z)*.5);
        // Where neighbouring outer points have a direct link, also cover the cross street.
        for(int j:sec.links[k]){
            if(central)break;
            SiegeZone other=sec.zones.get(j);
            if(Math.hypot(other.x-cx,other.z-cz)<=sec.radius[j])continue;
            Vec3 cross=street(sec,ground,(z.x+other.x)*.5,(z.z+other.z)*.5);
            if(cross!=null){streets[k][2]=cross;break;}
        }
        if(central){
            // Finish the central approach at the square, not on the outward leg.
            Vec3 outer=streets[k][2];
            streets[k][2]=streets[k][0];
            streets[k][0]=outer;
        }
    }

    /** Fixed local samples on the existing survey. Prefer paved streets and plazas to open ground. */
    private static Vec3 street(SiegeSectors sec,SiegeTerrain ground,double tx,double tz){
        double best=Double.NEGATIVE_INFINITY;
        Vec3 pick=null;
        for(int i=0;i<72;i++){
            double r=Math.sqrt(i)*3;
            int x=(int)Math.round(tx+r*Math.cos(i*2.399963)),z=(int)Math.round(tz+r*Math.sin(i*2.399963));
            int rank=ground.priority(x,z);
            double score=rank*12-r;
            if(rank<0 || score<=best || !sec.layout.connected(ground,x,z))continue;
            pick=new Vec3(x+.5,ground.height(x,z)+1,z+.5);
            best=score;
            if(rank==4 || rank>=3 && r<=3)break;
        }
        return pick;
    }

    /** Run once after the final muster, never when a live or remote member asks for its goal. */
    void advance(SiegeCity city){
        for(int i=0;i<waypoint.length;i++){
            int slot=i%SiegeCommander.LIMIT;
            SiegeCommander cmd=i<SiegeCommander.LIMIT?city.ours:city.foe;
            int id=cmd.squadAt(slot),mode=cmd.movementAt(slot);
            if(id<0 || mode==SiegeCommander.DIRECT){
                squad[i]=-1;
                waypoint[i]=null;
                continue;
            }
            int target=cmd.target(id);
            Vec3[] route=streets[target<0?slot%streets.length:target];
            if(squad[i]!=id || sector[i]!=target){
                squad[i]=id;
                sector[i]=target;
                leg[i]=mode==SiegeCommander.PATROL?slot%route.length:0;
                waypoint[i]=null;
            }
            Vec3 point=waypoint[i];
            if(point!=null && city.clock<deadline[i] && cmd.distanceAt(slot,point.x,point.z)>8)continue;
            waypoint[i]=null;
            // Assaults pass through once. Only reserves and surplus guards loop on a secure front.
            for(int n=0;n<route.length;n++){
                if(leg[i]>=route.length){
                    if(mode!=SiegeCommander.PATROL)break;
                    leg[i]=0;
                }
                Vec3 next=route[leg[i]++];
                if(next==null)continue;
                double distance=cmd.distanceAt(slot,next.x,next.z);
                if(distance<=8){
                    if(mode==SiegeCommander.PATROL)waypoint[i]=next;
                    continue;
                }
                waypoint[i]=next;
                deadline[i]=city.clock+Math.max(35,distance*.65);
                break;
            }
        }
    }

    Vec3 streetGoal(boolean ally,SiegeCommander cmd,int id){
        int slot=cmd.stagingSlot(id);
        if(slot<0)return null;
        int i=(ally?0:SiegeCommander.LIMIT)+slot;
        return squad[i]==id?waypoint[i]:null;
    }

    private static Vec3 dry(SiegeSectors sec,SiegeTerrain ground,SiegeZone z,double angle,int radius,Vec3[] reserved){
        Vec3 best=null;
        double score=Double.NEGATIVE_INFINITY;
        for(int i=0;i<72;i++){
            double a=angle+(i%2==0?1:-1)*((i+1)/2)*.18;
            int r=radius-(i%3)*2,x=z.x+(int)Math.round(r*Math.cos(a)),b=z.z+(int)Math.round(r*Math.sin(a));
            if(reserved!=null && taken(reserved,x,b))continue;
            int y=ground.height(x,b);
            if(y==Integer.MIN_VALUE || ground.priority(x,b)<0 || Math.abs(y-z.level)>6 || !sec.layout.connected(ground,x,b))continue;
            double value=ground.priority(x,b)-i*.55;
            if(value>score){best=new Vec3(x+.5,y+1,b+.5);score=value;}
            if(i>=7 && best!=null)break;
        }
        return best!=null?best:new Vec3(z.x+.5,z.level+1,z.z+.5);
    }

    private static boolean taken(Vec3[] reserved,int x,int z){
        for(var p:reserved){
            if(p==null)break;
            double dx=p.x-x-.5,dz=p.z-z-.5;
            if(dx*dx+dz*dz<16)return true;
        }
        return false;
    }

    private static int lane(boolean ally,int slot){return (ally?0:LANES)+Math.floorMod(slot,LANES);}

    Vec3 goal(boolean ally,int sector,int slot){
        return sector<0?ready[ally?0:1][Math.floorMod(slot,SiegeCommander.LIMIT)]:post[sector][lane(ally,slot)];
    }

    Vec3 watch(boolean ally,int sector,int slot,int phase){
        int i=lane(ally,slot);
        return switch(Math.floorMod(phase,3)){
            case 0 -> left[sector][i];
            case 1 -> right[sector][i];
            default -> post[sector][i];
        };
    }

    List<double[]> patrol(boolean ally,int sector,int slot){
        int i=lane(ally,slot);
        Vec3 a=left[sector][i],b=right[sector][i],c=post[sector][i];
        return List.of(new double[]{a.x,a.z},new double[]{b.x,b.z},new double[]{c.x,c.z});
    }
}
