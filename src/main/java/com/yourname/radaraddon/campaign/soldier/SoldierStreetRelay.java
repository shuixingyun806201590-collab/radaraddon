package com.yourname.radaraddon.campaign.soldier;

import java.util.function.IntBinaryOperator;

/** Short legs for a long order. The navigation budget pays for one path, not one path per candidate. */
final class SoldierStreetRelay {
    static final int UNKNOWN=Integer.MAX_VALUE, BLOCKED=Integer.MIN_VALUE, FAR=48;
    private static final int[] LENGTH={40,34,44};
    private static final int[] TURN={0,12,-12,25,-25,41,-41,55,-55};
    private static final int[] RETRY={0,25,-25,55,-55};

    private SoldierStreetRelay(){}

    // Navigation builds a square of chunks extending eight blocks beyond its search range.
    static int range(SoldierGround ground,int x,int z){
        int reach=FAR;
        for(int a=(x-56)>>4;a<=(x+56)>>4;a++)for(int b=(z-56)>>4;b<=(z+56)>>4;b++){
            int u=a<<4,v=b<<4;
            if(ground.loaded(u,v))continue;
            int dx=Math.max(u-x,x-u-15),dz=Math.max(v-z,z-v-15);
            reach=Math.min(reach,Math.max(dx,dz)-9);
            if(reach<36)return 0;
        }
        return reach;
    }

    /** Street lookup returns the pavement block, surface returns the first free block. */
    static int[] pick(SoldierGround ground,double x,int y,double z,double gx,double gz,int range,int attempt,
                      IntBinaryOperator street,IntBinaryOperator surface){
        double dx=gx-x,dz=gz-z,d=Math.hypot(dx,dz);
        if(!(d>FAR) || range<36)return null;
        int turn=RETRY[Math.floorMod(attempt,RETRY.length)];
        double best=Double.NEGATIVE_INFINITY;
        int bx=0,by=0,bz=0;
        for(int degrees:TURN){
            double a=Math.toRadians(degrees),sin=Math.sin(a),cos=Math.cos(a);
            double ux=(dx*cos-dz*sin)/d,uz=(dz*cos+dx*sin)/d;
            double lane=-Math.abs(degrees-turn)*.55;
            for(int step=10;step<=30;step+=10){
                int hint=street.applyAsInt((int)Math.floor(x+step*ux),(int)Math.floor(z+step*uz));
                lane+=hint==BLOCKED?-16:hint==UNKNOWN?0:2;
            }
            for(int length:LENGTH){
                if(length>range-2)continue;
                int px=(int)Math.floor(x+length*ux),pz=(int)Math.floor(z+length*uz);
                if(!ground.loaded(px,pz))continue;
                int hint=street.applyAsInt(px,pz);
                if(hint==BLOCKED)continue;
                double score=lane+(hint==UNKNOWN?0:17)-Math.abs(length-40)*.65;
                if(score<=best)continue;
                int py=surface.applyAsInt(px,pz);
                if(py==BLOCKED || Math.abs((long)py-y)>6 || hint!=UNKNOWN && Math.abs((long)hint+1-py)>1
                        || !ground.standable(px,py,pz))continue;
                best=score;bx=px;by=py;bz=pz;
            }
        }
        return best==Double.NEGATIVE_INFINITY?null:new int[]{bx,by,bz};
    }
}
