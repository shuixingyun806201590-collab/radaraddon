package com.yourname.radaraddon.ai.ground.debris;

import java.util.Random;
import java.util.HashSet;

public final class DebrisTumbleChecks {
    public static void main(String[] args){
        var random=new Random(12345L);
        var headings=new HashSet<Integer>();
        var poses=new HashSet<Integer>();
        double[] corners=new double[24];
        for(int i=0;i<8;i++){
            corners[i*3]=(i&1)==0?-2:2;
            corners[i*3+1]=(i&2)==0?-.75:.75;
            corners[i*3+2]=(i&4)==0?-1.25:1.25;
        }
        int settled=0;
        for(int n=0;n<128;n++){
            var m=DebrisTumble.sample(random);
            headings.add((int)Math.floor(Math.atan2(m.z(),m.x())*4/Math.PI));
            var b=new TurretDebrisBody(corners);
            b.launch(0,4,0,m.x(),12,m.z(),m.roll(),m.yaw(),m.pitch());
            double max=4;
            for(int i=0;i<400&&!b.asleep();i++){
                b.step((x,z,top,bottom)->bottom<=0&&top>=0?0:Double.NaN);
                max=Math.max(max,b.y());
            }
            if(!(max>11.2&&max<11.4))throw new AssertionError("peak "+max);
            if(!b.asleep())continue;
            settled++;
            double[] q=b.quaternion();
            double dx=1-2*(q[2]*q[2]+q[3]*q[3]),dz=2*(q[1]*q[3]-q[0]*q[2]);
            if(Math.hypot(dx,dz)>.5)poses.add((int)Math.floor(Math.atan2(dz,dx)*4/Math.PI));
        }
        System.out.println("128 samples, directions="+headings.size()+" settled="+settled+" final headings="+poses.size());
        if(headings.size()!=8||poses.size()<7||settled<120)throw new AssertionError();
    }
}
