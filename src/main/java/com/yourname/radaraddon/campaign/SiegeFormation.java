package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.SiegeCommander;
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

    SiegeFormation(SiegeSectors sec,SiegeTerrain ground){
        post=new Vec3[sec.zones.size()][2*LANES];
        left=new Vec3[post.length][2*LANES];
        right=new Vec3[post.length][2*LANES];
        for(int side=0;side<2;side++){
            SiegeZone base=side==0?sec.layout.friendly:sec.layout.enemy;
            for(int i=0;i<ready[side].length;i++)
                ready[side][i]=dry(sec,ground,base,i*2.399963,12+i%4*6,ready[side]);
        }
        for(int k=0;k<post.length;k++){
            SiegeZone z=sec.zones.get(k);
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
