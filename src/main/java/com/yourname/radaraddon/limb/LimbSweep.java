package com.yourname.radaraddon.limb;

/** One history per base. World samples move with the carrier, hull samples stay local. */
final class LimbSweep {
    private long tick=Long.MIN_VALUE;
    double[] previous, current;
    double alpha=1;

    void begin(long now,double[] frame) {
        previous=now==tick+1 && frame!=null ? current : null;
        current=frame;
        tick=now;
        alpha=1;
        if (previous!=null && travel(0)>12) previous=null;
    }

    double travel(double radius) {
        if (previous==null) return 0;
        double shift=0, turn=0;
        for(int i=0;i<12;i++) {
            double delta=current[i]-previous[i];
            if (i<3) shift+=delta*delta; else turn+=delta*delta;
        }
        return Math.sqrt(shift)+Math.sqrt(turn)*radius;
    }

    double world(int axis,double x,double y,double z,double end) {
        if (previous==null || alpha==1) return end;
        int k=3+3*axis;
        double start=previous[axis]+previous[k]*x+previous[k+1]*y+previous[k+2]*z;
        return start+alpha*(end-start);
    }

    static int steps(double blocks) {
        return Math.min(12,Math.max(1,(int)Math.ceil(blocks/.4)));
    }
}
