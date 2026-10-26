package com.yourname.radaraddon.linecharge.client;

import com.yourname.radaraddon.linecharge.LineChargeGeometry;
import com.yourname.radaraddon.linecharge.LineChargeLine;
import java.util.UUID;

/** Client copy of a line charge snapshot (world coordinates; control points only). */
public final class LineChargeClientLine {
    final UUID id;
    double ox,oy,oz,dx,dz;
    long fireTick,detonateTick;
    int state;
    double probedTo,end;
    double[] a=new double[0],y=new double[0];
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
