package com.yourname.radaraddon.flight;
import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.guidance.ArmLoft;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;

public class LoftCheck {
    static int failures;
    static void run(FleetRound round, double range, MissileFlightScale scale, boolean campaign) {
        var p=round.profile();
        var data=new CompoundTag();
        var s=new FlightSample();
        s.vx=1.17; s.bodyX=1; s.py=82;
        s.aero=true; s.powered=true; s.maxAoADeg=20; s.overshootRad=Math.PI; s.turnScale=1; s.aam=campaign;
        s.maxTurnDegPerTick=p.maxTurnDegPerTick(); s.thrustPerTick=p.thrustPerTick(); s.maxSpeed=p.maxSpeed();
        s.minSpeed=p.minSpeed(); s.maxDiveAngleDeg=p.maxDiveAngleDeg(); s.boostTicks=p.boostTicks();
        s.burnTicks=p.burnTicks(); s.boostThrustMultiplier=p.boostThrustMultiplier(); s.poweredDrag=p.poweredDrag();
        s.coastDrag=p.coastDrag(); s.turnEnergyLoss=p.turnEnergyLoss(); s.minControlSpeed=p.minControlSpeed();
        s.dragCoeff=p.dragCoeff(); s.inducedCoeff=p.inducedCoeff();
        scale.apply(s);
        var target=new Vec3(range,76,0);
        double top=82, closest=1e9, impact=0;
        double[] want=null;
        int phases=0;
        for(int tick=0;tick<p.burnTicks();tick++) {
            s.engineTicks=tick;s.gameTime=tick;
            if(!campaign){s.vx*=.99;s.vy*=.99;s.vz*=.99;}
            Vec3 pos = new Vec3(s.px,s.py,s.pz);
            double distance=pos.distanceTo(target),speed=Math.hypot(s.vx,s.vy);
            boolean terminal=distance<120;
            s.structG=p.structG(terminal);
            s.terminal=terminal;
            if(want==null||tick%3==0||campaign||terminal){
                Vec3 aim=ArmLoft.aim(data,pos,target,distance,18,speed);
                phases|=1<<data.getInt(ArmLoft.PHASE);
                Vec3 course=aim.subtract(pos);
                want=FleetAimCommand.direction(course.x,course.y,course.z,s.structG);
            }
            s.desiredX=want[0];s.desiredY=want[1];s.desiredZ=want[2];s.distAim=distance;
            FlightWrite w=FlightKernelWork.integrate(s,1);
            double u=Math.max(0,Math.min(1,((target.x-s.px)*w.vx+(target.y-s.py)*w.vy)/(w.vx*w.vx+w.vy*w.vy)));
            double miss=Math.hypot(target.x-s.px-u*w.vx,target.y-s.py-u*w.vy);
            if(miss<closest){closest=miss;impact=Math.toDegrees(Math.atan2(-w.vy,w.vx));}
            s.vx=w.vx;s.vy=w.vy;s.vz=w.vz;s.bodyX=w.bodyX;s.bodyY=w.bodyY;s.bodyZ=w.bodyZ;
            s.px+=w.vx;s.py+=w.vy;s.pz+=w.vz;top=Math.max(top,s.py);
            if(s.py<64||s.px>range+1)break;
        }
        if(closest>5||range>=1000&&(impact<20||top<160)) failures++;
        System.out.printf(java.util.Locale.ROOT,"%s %g %s %g top %.0f miss %.2f dive %.1f phases %x%n",
                round,scale.speed(),campaign,range,top,closest,impact,phases);
    }
    public static void main(String[] args){
        for(var r:new FleetRound[]{FleetRound.KH31P,FleetRound.KH58,FleetRound.LD10})
            for(var scale:new MissileFlightScale[]{MissileFlightScale.DEFAULT,MissileFlightScale.WORLD_DEFAULT})
                for(boolean campaign:new boolean[]{false,true})
                    for(double range:new double[]{350,425,500,700,1000,1500,2500})run(r,range,scale,campaign);
        if(failures>0)throw new AssertionError(failures);
    }
}
