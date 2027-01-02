package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.rcws.RcwsBallistics;
import com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Use the same semi-implicit step and travel limit as the rounds. */
public final class GrenadeArc {
    private static final RcwsBallistics.Spec SPEC=RcwsBallistics.QUAD_GL;
    public static float elevation(double range,double sight){
        if(range<=0)return (float)Math.max(5,Math.min(85,55+sight));
        double x=range*Math.cos(Math.toRadians(sight)),y=range*Math.sin(Math.toRadians(sight));
        double speed2=SPEC.speedMps()*SPEC.speedMps(),g=SPEC.gravity();
        double d=speed2*speed2-g*(g*x*x+2*y*speed2);
        if(d<0)return (float)Math.max(5,Math.min(85,45+sight*.5));
        return (float)Math.max(5,Math.min(85,Math.toDegrees(Math.atan2(speed2+Math.sqrt(Math.max(0,d)),g*x))));
    }
    public static boolean beyond(double range,double sight){
        double v=SPEC.speedMps();
        return range>0 && range*SPEC.gravity()*(1+Math.sin(Math.toRadians(sight)))>v*v;
    }
    public static Vec3 impact(Level level,Vec3 tip,Vec3 bore,Vec3 motion,long own){
        var v=bore.scale(SPEC.speedMps()).add(motion==null?Vec3.ZERO:motion);
        Vec3d p=new Vec3d(tip.x,tip.y,tip.z),velocity=new Vec3d(v.x,v.y,v.z);
        double traveled=0;
        for(int i=0;i<256;i++){
            var step=RcwsBallistics.advance(p,velocity,SPEC,traveled);
            p=step.pos();velocity=step.vel();traveled=step.traveled();
            Vec3 end=new Vec3(p.x(),p.y(),p.z());
            var hit=WorldShipRayClip.clip(level,tip,end,own);
            if(hit!=null && !hit.miss())return hit.location();
            if(step.expired() || end.y<level.getMinBuildHeight())return end;
            tip=end;
        }
        return tip;
    }
    private GrenadeArc(){}
}
