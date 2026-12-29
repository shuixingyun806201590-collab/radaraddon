package com.yourname.radaraddon.dhground.client.cloud;

import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.joml.primitives.AABBi;

/** Independent ray/unit-box comparison for a rotating two-deck hull with a hatch. */
public final class ShipRoofTraceCheck extends ShipRoofTrace {
    static final int X=28000000, Z=-28000000;
    private final AABBi box=new AABBi(X,50,Z,X+6,55,Z+4);
    private int lookups;
    @Override int top(int x,int z) {
        lookups++;
        if (x<X||x>X+6||z<Z||z>Z+4) return Integer.MIN_VALUE;
        return x==X+3 && z==Z+2 ? 50 : 55;
    }
    @Override boolean blocks(int x,int y,int z) {
        return y==50 || (y==55 && !(x==X+3 && z==Z+2));
    }

    private float reference(Matrix4d inv,double x,double z) {
        Vector3d p=inv.transformPosition(x,108,z,new Vector3d());
        Vector3d d=inv.transformDirection(0,-1,0,new Vector3d());
        double best=Double.POSITIVE_INFINITY;
        for(int bx=X;bx<=X+6;bx++) for(int bz=Z;bz<=Z+4;bz++) for(int y=50;y<=55;y+=5) {
            if (!blocks(bx,y,bz)) continue;
            double lo=0,hi=64;
            for (int i=0;i<3;i++) {
                int v=i==0?bx:i==1?y:bz;
                if (Math.abs(d.get(i))<1e-10) {
                    if (p.get(i)<v||p.get(i)>=v+1) hi=-1;
                } else {
                    double a=(v-p.get(i))/d.get(i), b=(v+1-p.get(i))/d.get(i);
                    lo=Math.max(lo,Math.min(a,b));
                    hi=Math.min(hi,Math.max(a,b));
                }
            }
            if (lo+1e-7<hi) best=Math.min(best,lo);
        }
        return Double.isInfinite(best)?OPEN:(float)(108-best);
    }

    public static void main(String[] args) {
        ShipRoofTraceCheck hull=new ShipRoofTraceCheck();
        int checks=0,hits=0;
        for (int i=0;i<96;i++){
            Matrix4d inv=new Matrix4d().translation(-32.5+i*.163,80,60.5-i*.271)
                    .rotateY(i*.15).rotateX(i*.073).rotateZ(i*.031)
                    .scale(1+.27*Math.sin(i),1+.3*Math.sin(i*.4),1)
                    .translate(-X-3.5,-50,-Z-2.5).invert();
            for(int x=-42+i/6;x<-23+i/6;x++) for(int z=51-i/4;z<70-i/4;z++) {
                float y=hull.roof(inv,hull.box,x+.5,z+.5,108,44);
                float expected=hull.reference(inv,x+.5,z+.5);
                if (Math.abs(y-expected)>.0001) throw new AssertionError(i+" "+x+","+z+" "+y+" expected "+expected);
                if(y>OPEN) hits++;
                checks++;
            }
        }
        if(hits<1400) throw new AssertionError();
        System.out.println("PASS "+checks+" world columns, "+hits+" deck/hatch hits, "+hull.lookups+" height queries");
    }
}
