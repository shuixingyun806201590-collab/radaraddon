package com.yourname.radaraddon.ai.ground.nav;

/** A rolling, full-hull pass for long tracked vehicles. Never samples the world:
 * only the pilot's budgeted raw terrain is eligible. The normal planner retains
 * control of detours, reversing and dynamic contacts. Road trips retain their speed caps. */
final class GroundGiantLane {
    private static final int STRIDE=64;
    private final double[] history=new double[STRIDE*10];
    private final double[] xs=new double[9],zs=new double[9];
    private long nextProbe, progressTick;
    private double best,checkedX,checkedZ,checkedAngle;
    private boolean open;
    boolean active;

    void reset(){
        active=open=false;
        nextProbe=0;
    }

    boolean tryDrive(GroundNavMap map, GroundNavState own, double x, double z,
                     GroundNavBudget budget, GroundDriveIntent out) {
        long tick=budget.tick;
        double dx=x-own.x,dz=z-own.z,d=Math.hypot(dx,dz);
        double aim=GroundNavMath.headingOf(dx,dz);
        double err=GroundNavMath.wrap(aim-own.heading);
        if(own.driverStuck || own.speed < -0.5 || own.waitingForTraffic && !active
                || !Double.isFinite(err) || !Double.isFinite(d)
                || Math.abs(err) > (active ? .87 : .80))return false;
        if(!active && tick<nextProbe)return false;
        if(active && !own.waitingForTraffic && tick-progressTick>=60){
            nextProbe=tick+100;
            return false;
        }
        if(!active || tick>=nextProbe || Math.hypot(own.x-checkedX,own.z-checkedZ)>1.25
                || Math.abs(GroundNavMath.wrap(own.heading-checkedAngle))>.06){
            if(!active && (!budget.localLeft() || !budget.timeLeft()))return false;
            checkedX=own.x;checkedZ=own.z;checkedAngle=own.heading;
            open=clear(map,own,aim,err,d,budget);
            nextProbe=tick+(open?4:6);
        }
        if(!open)return false;
        if(!active || d<best-.7 || own.waitingForTraffic){
            best=d;
            progressTick=tick;
        }
        double speed=Math.min(5,Math.sqrt(Math.max(0,4*(d-1.2))));
        double turn=GroundNavMath.clampAbs(2*Math.sin(err)/Math.min(12,Math.max(6,d)),.058);
        out.drive(speed,turn,aim,"giant-through");
        out.stopX=x;out.stopZ=z;out.stopDistance=d;
        return true;
    }

    // Spacing <= one projected cell, including diagonals. Sweep extends behind the
    // centre for tail swing, and ahead by the nose plus at least a braking distance.
    private boolean clear(GroundNavMap map,GroundNavState own,double aim,double err,
                          double distance,GroundNavBudget budget){
        double fx=Math.sin(aim),fz=Math.cos(aim);
        double scale=Math.abs(fx)+Math.abs(fz);
        int half=(int)Math.ceil((map.rules.halfWidth+.75+map.rules.halfLength*Math.abs(Math.sin(err)))*scale);
        if(2*half+1>STRIDE)return false;
        int first=-(int)Math.ceil(map.rules.halfLength*scale);
        int last=(int)Math.ceil((map.rules.halfLength+Math.min(13,distance))*scale);
        int shortSpan=(int)Math.ceil(3*scale);
        int span=(int)Math.ceil(6*scale);
        budget.local((last-first+1)*(2*half+1)/16+1);
        for(int row=0,s=first;s<=last;s++,row++){
            double x=own.x+fx*(s/scale),z=own.z+fz*(s/scale);
            if(s>=0 && map.penaltyCount()>0 && map.penaltyAt(x,z,budget.tick)>0)return false;
            double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY,prev=0;
            for(int j=-half;j<=half;j++){
                double y=map.supportAt(x+fz*(j/scale),z-fx*(j/scale));
                if(!Double.isFinite(y))return false;
                int i=j+half;
                if(i>0 && Math.abs(y-prev)>2.05)return false;
                if(row>0 && Math.abs(y-history[((row+9)%10)*STRIDE+i])>2.05)return false;
                if(row>=shortSpan && Math.abs(y-history[((row+10-shortSpan)%10)*STRIDE+i])>3.05)return false;
                if(row>=span && Math.abs(y-history[((row+10-span)%10)*STRIDE+i])>4.05)return false;
                history[(row%10)*STRIDE+i]=prev=y;
                min=Math.min(min,y);max=Math.max(max,y);
                if(max-min>4.05)return false;
            }
        }
        return true;
    }

    void publish(GroundReservations reservations,int id,int priority,long tick,
                 GroundNavState own,GroundDriveIntent out){
        if(reservations==null)return;
        for(int i=0;i<xs.length;i++){
            double t=Math.min(out.stopDistance,.4*i*out.speed);
            xs[i]=own.x+Math.sin(out.heading)*t;
            zs[i]=own.z+Math.cos(out.heading)*t;
        }
        reservations.publish(id,priority,tick,.4,xs,zs,xs.length);
    }
}
