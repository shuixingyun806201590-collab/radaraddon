package com.yourname.radaraddon.client;

import com.yourname.radaraddon.munition.runtime.net.MunitionSnapshot;
import com.yourname.radaraddon.munition.runtime.net.MunitionSyncPolicy;
import java.util.UUID;
import java.util.Locale;
import java.util.List;

public class FlightCheck {
    static final UUID ID = new UUID(0,1);
    static void require(boolean ok){if(!ok)throw new AssertionError();}
    static MunitionSnapshot sample(int tick,double shift) {
        double a=(tick-100)*.019, vx=58*.019*Math.cos(a),vz=-13*.019*Math.sin(a);
        double half=Math.atan2(vx,vz)*.5;
        return new MunitionSnapshot(ID,1,3,-1,true,58*Math.sin(a)+shift,484,13*Math.cos(a),
                (float)(20*vx),0,(float)(20*vz),0,(float)Math.sin(half),0,(float)Math.cos(half),List.of());
    }
    public static void main(String[] args){
        for(int hz:new int[]{60,120,144})for(int distance:new int[]{200,600,800,1200}) {
            var track=new MunitionDisplayTrack();
            int step=MunitionSyncPolicy.interval((double)distance*distance,false);
            int due=0;double lastX=0,lastZ=0,lastYaw=0,maxYaw=0,maxRatio=0,errors=0;
            int held=0, measured=0;
            for(int frame=0;frame<10*hz;frame++){
                double now=frame*20.0/hz;
                if(now>=due){
                    track.update(sample(due,0),due,due,now,due*50_000_000L,1);
                    due+=step;
                }
                double at=track.presentationTime(now);
                track.sample(at);
                track.orient(at);
                track.present(at,track.x,track.y,track.z,null);
                double yaw=2*Math.atan2(track.shownRotation.y,track.shownRotation.w);
                if(frame>0){
                    double da=Math.abs(Math.IEEEremainder(yaw-lastYaw,2*Math.PI));
                    maxYaw=Math.max(maxYaw,Math.toDegrees(da));
                    double len=Math.hypot(track.shownX-lastX,track.shownZ-lastZ);
                    if(len<1e-7)held++;
                    double v=len*hz/20;
                    maxRatio=Math.max(maxRatio,v);
                    double alpha=(at-100-10./hz)*.019;
                    errors+=Math.abs(v-Math.hypot(58*.019*Math.cos(alpha),13*.019*Math.sin(alpha)));
                    measured++;
                }
                lastYaw=yaw;lastX=track.shownX;lastZ=track.shownZ;
            }
            System.out.printf(Locale.ROOT,"%dHz d=%d step=%d held=%d maxYaw=%.3f maxSpeed=%.4f speedMAE=%.5f%n",
                    hz,distance,step,held,maxYaw,maxRatio,errors/measured);
            if(args.length==0) {
                require(held==0 && maxYaw<6 && maxRatio<1.45);
                track.update(sample(200,2e7),200,200,200,10_000_000_000L,1);
                track.sample(200);track.present(200,track.x,track.y,track.z,null);
                require(track.shownX>1e7);
            }
        }
    }
}
