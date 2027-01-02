package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.vehicle.wheel.GroundDriveOverride;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import net.minecraft.nbt.CompoundTag;
import static com.yourname.radaraddon.tank.TankInputPacket.*;

/** Speed commands in metres/second. The existing wheel bus retains suspension, gear limits, damage and reverse brakes. */
public final class TankDriveSolver {
    private final double forward,reverse,pivot,slew,ramp;
    private int gear;
    private double throttle;

    public TankDriveSolver(double kg,int usableWheels,CompoundTag tuning) {
        int tier=kg>65000?2:kg>=30000?1:0;
        forward=setting(tuning,"Forward",tier==0?22:tier==1?19.5:16.5,60);
        reverse=setting(tuning,"Reverse",tier==0?10:tier==1?8:6,30);
        pivot=setting(tuning,"Pivot",tier==0?64:tier==1?52:40,120);
        slew=setting(tuning,"Slew",tier==0?45:tier==1?36:28,90);
        // Fewer working drive stations limit acceleration. Top speed remains the calibrated governor.
        ramp=(tier==0?.076:tier==1?.060:.046)*Math.min(1,Math.max(.35,usableWheels/6.0));
    }
    private static double setting(CompoundTag tag,String key,double fallback,double cap) {
        double value=tag==null?0:tag.getDouble(key);
        return value>0 && Double.isFinite(value)?Math.min(value,cap):fallback;
    }
    public int gear() { return gear; }
    public float throttle() { return (float)throttle; }
    public double slew() { return slew; }
    public double pivot() { return pivot; }
    public double forward() { return forward; }
    public double reverse() { return reverse; }
    void inherit(TankDriveSolver old) {
        if(old!=null) { gear=old.gear; throttle=old.throttle; }
    }
    static GroundDriveOverride park(WheelVec heading,long tick) {
        return GroundDriveOverride.park(heading,tick).manual();
    }
    private static int sign(int keys,int positive,int negative) {
        return ((keys&positive)!=0?1:0)-((keys&negative)!=0?1:0);
    }
    public GroundDriveOverride step(int keys,double speed,double width,boolean tracks,boolean tires,
                                    WheelVec heading,WheelVec center,long tick) {
        int manual=sign(keys,FORWARD,BACK);
        int turn=sign(keys,RIGHT,LEFT);
        gear=Math.max(-2,Math.min(3,gear+sign(keys,UP,DOWN)));
        boolean brake=(keys&BRAKE)!=0 || (keys&(FORWARD|BACK))==(FORWARD|BACK);
        if(brake || manual!=0) gear=0;
        double demanded=manual!=0?manual:gear>0?gear/3d:gear/2d;
        boolean pivoting=tracks && !brake && demanded==0 && turn!=0 && Math.abs(speed)<1.8;
        boolean reversing=demanded*speed<0 && Math.abs(speed)>1;
        if(brake || pivoting || reversing) throttle=0;
        else throttle+=Math.copySign(Math.min(Math.abs(demanded-throttle),ramp*(demanded==0?2:1)),demanded-throttle);
        double velocity=throttle*(throttle<0?reverse:forward);
        double rate=Math.toRadians(pivot)*turn;
        if(!pivoting) {
            double scale=tracks?Math.max(.65,1-Math.abs(speed)*.015):Math.min(1,Math.abs(velocity)*.25);
            rate*=scale;
            if(!tracks && velocity<0) rate=-rate;
        }
        double delta=brake || reversing?0:rate*Math.max(1,width)*.5;
        if(tracks && !brake && !reversing && turn!=0) {
            // Skid-steer tracks scrub laterally against long contact patches; keep differential above DRIVE_BAND.
            double slip=pivoting?1.75:1.65;
            double floor=pivoting?2.2:1.8;
            delta=Math.copySign(Math.max(floor,Math.abs(delta)*slip),rate);
        }
        double stop=brake || reversing?1:!pivoting && demanded==0 && turn==0 && Math.abs(speed)<.35?.8:0;
        double left=velocity+delta,right=velocity-delta;
        if(tracks && !brake && !reversing && !pivoting && turn!=0) {
            double d=Math.abs(delta);
            double dir=Math.abs(velocity)>.05?Math.signum(velocity):Math.abs(speed)>.05?Math.signum(speed):1;
            double base=demanded==0?Math.abs(speed):Math.min(Math.abs(velocity),Math.abs(speed)+.6);
            double outer=dir*Math.max(Math.abs(velocity),base+d);
            double inner=dir*Math.max(-d*.45,base-d*1.15);
            left=delta*dir>0?outer:inner;
            right=delta*dir>0?inner:outer;
        }
        if(tires) return GroundDriveOverride.driveCar(left,right,brake || pivoting?0:turn,stop,heading,center,tick).manual();
        return GroundDriveOverride.drive(left,right,stop,heading,center,tick).manual();
    }
}
