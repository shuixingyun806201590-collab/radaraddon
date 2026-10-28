package com.yourname.radaraddon.linecharge.client;

import com.yourname.radaraddon.linecharge.LineChargeGeometry;
import com.yourname.radaraddon.linecharge.LineChargeLine;
import java.util.UUID;

/** Client copy of a line charge snapshot (world coordinates; control points only). */
public final class LineChargeClientLine {
    final UUID id;
    double ox,oy,oz,dx,dz;
    long fireTick,detonateTick,fadeTick;
    int state;
    double probedTo,end;
    /** UR77-3: launch climb (tan of the rocket's world elevation); the old fixed arc's until a snapshot says otherwise. */
    double climb=LineChargeGeometry.NOMINAL_CLIMB;
    double[] a=new double[0],y=new double[0];
    /** UR77-4 launch effects (LineChargeLaunchFx): ignition played, smoke trail laid up to trailTo (NaN = not started). */
    boolean ignited;
    double trailTo=Double.NaN;
    LineChargeClientLine(UUID id){this.id=id;}
    void set(double ox,double oy,double oz,double dx,double dz,float[] a,float[] y){
        this.ox=ox;this.oy=oy;this.oz=oz;
        double len=Math.hypot(dx,dz);this.dx=len>1e-6?dx/len:0;this.dz=len>1e-6?dz/len:-1;
        this.a=new double[a.length];this.y=new double[a.length];
        for(int i=0;i<a.length;i++){this.a[i]=a[i];this.y[i]=oy+y[i];}
    }
    double ropeY(double at){double v=LineChargeGeometry.interpolate(a,y,a.length,at);return Double.isNaN(v)?oy:v;}
    double x(double at){return ox+dx*at;}
    double z(double at){return oz+dz*at;}
    /** 1 while shown, falling to 0 over FADE_TICKS once it fades out (launcher broken, linger over). */
    float alpha(double now){
        if(fadeTick<=0)return 1f;
        return (float)Math.max(0,Math.min(1,1-(now-fadeTick)/LineChargeGeometry.FADE_TICKS));
    }
    /** Length the rocket flies (its landing point): the laid end (200 m until a cut shortens it). */
    double flight(){return Math.max(1,end);}
    /**
     * Height of the rocket's display flight over a (UR77-3): it leaves the bay's exit at the bay's own climb (tilted with its ship)
     * and comes down onto the landing point.
     */
    double rocketY(double at){
        double len=flight();
        return oy+LineChargeGeometry.flight(at,len,ropeY(len)-oy,climb);
    }
    /**
     * Where the rope is at a while it is still in the air (deploying, or landed and settling): each bit left the rocket where
     * the rocket was when it passed a and has been falling since, until it lies on the ground (UR77-2, user 10-26
     * "飞行抛物线有问题 绳子很怪"). The first metre stays on the launcher's exit.
     */
    double airY(double at,double now,double rest){
        double y=Math.max(rest,rocketY(at)-LineChargeGeometry.fallen(now-fireTick-LineChargeGeometry.paidOut(at)));
        // The first metre runs from the rope's start: the bay's exit, or the ground once the rope has dropped off a ship (UR77-3).
        double start=ropeY(0);
        return at<1?start+(y-start)*Math.max(0,at):y;
    }
    /** Still flying at a (partial) game time: off the rails and short of its landing / last verified point. */
    boolean flying(double now){
        return state==LineChargeLine.DEPLOYING&&now-fireTick>=LineChargeGeometry.RELEASE_TICKS&&head(now)<probedTo-1e-6;
    }
    /** Rail direction (unit, world): the line's plan direction raised by its launch climb. */
    double[] rail(){double c=1/Math.sqrt(1+climb*climb);return new double[]{dx*c,climb*c,dz*c};}
    /** How far the rope is laid at a (partial) game time. */
    double head(double now){
        if(state==LineChargeLine.DEPLOYING)return Math.min(LineChargeGeometry.laid(now-fireTick),probedTo);
        return end;
    }
    /** Detonation front (charged rope behind it is gone); below 25 m before the blast. */
    double front(double now){
        if(detonateTick<=0||state<LineChargeLine.DETONATING&&now<detonateTick)return LineChargeGeometry.CHARGE_START-1;
        if(state==LineChargeLine.DONE||state==LineChargeLine.SETTLING)return end+1;
        return LineChargeGeometry.front(now-detonateTick,end);
    }
}
