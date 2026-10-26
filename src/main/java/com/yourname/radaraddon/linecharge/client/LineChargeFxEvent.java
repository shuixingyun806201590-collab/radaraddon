package com.yourname.radaraddon.linecharge.client;

import com.yourname.radaraddon.linecharge.LineChargeBlastPacket;
import com.yourname.radaraddon.linecharge.LineChargeGeometry;
import net.minecraft.world.phys.Vec3;

/** One blast being played by LineChargeFx (top-level: client tick data). */
public final class LineChargeFxEvent {
    final LineChargeBlastPacket m;
    final double dx,dz;
    private final double[] a,y;
    /** One bit per visual sample already spawned. */
    long spawned;
    boolean sounded;
    LineChargeFxEvent(LineChargeBlastPacket m){
        this.m=m;double len=Math.hypot(m.dx,m.dz);dx=len>1e-6?m.dx/len:0;dz=len>1e-6?m.dz/len:-1;
        a=new double[m.a.length];y=new double[m.a.length];
        for(int i=0;i<a.length;i++){a[i]=m.a[i];y[i]=m.y[i];}
    }
    double a(int i){return LineChargeGeometry.CHARGE_START+(m.end-LineChargeGeometry.CHARGE_START)*i/(LineChargeFx.SAMPLES-1.0);}
    Vec3 at(double along){
        double h=LineChargeGeometry.interpolate(a,y,a.length,along);
        return new Vec3(m.ox+dx*along,(Double.isNaN(h)?0:h)+m.oy,m.oz+dz*along);
    }
}
