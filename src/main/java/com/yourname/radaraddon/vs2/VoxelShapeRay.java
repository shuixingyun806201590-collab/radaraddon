package com.yourname.radaraddon.vs2;

/** Segment intersection with a union of solid boxes minus a union of negative boxes.
 * Pure geometry: coordinates share one space; boxes are flat minXYZ/maxXYZ tuples.
 * Positive infinity means miss. This is not a ship AABB collision substitute. */
public final class VoxelShapeRay {
    private VoxelShapeRay() {}
    public static double first(double ax,double ay,double az,double bx,double by,double bz,
                               double[] solids,double[] holes) {
        if(!Double.isFinite(ax)||!Double.isFinite(ay)||!Double.isFinite(az)
                ||!Double.isFinite(bx)||!Double.isFinite(by)||!Double.isFinite(bz)
                ||!Double.isFinite(bx-ax)||!Double.isFinite(by-ay)||!Double.isFinite(bz-az))
            throw new IllegalArgumentException("non-finite segment");
        validate(solids);validate(holes);
        double[] solid=new double[2],hole=new double[2];
        double nearest=Double.POSITIVE_INFINITY;
        for(int i=0;i<solids.length;i+=6) {
            if(!clip(ax,ay,az,bx,by,bz,solids,i,solid))continue;
            double t=solid[0];
            // Each advance passes a hole's far endpoint; at most holeCount advances.
            for(int pass=0;pass<=holes.length/6 && t<=solid[1] && t<nearest;pass++) {
                double next=t;
                for(int j=0;j<holes.length;j+=6) {
                    if(clip(ax,ay,az,bx,by,bz,holes,j,hole) && hole[0]<=t && hole[1]>=t)
                        next=Math.max(next,Math.nextUp(hole[1]));
                }
                if(next==t){nearest=t;break;}
                t=next;
            }
        }
        return nearest;
    }
    private static void validate(double[] boxes) {
        if(boxes==null||boxes.length%6!=0)throw new IllegalArgumentException("box tuples");
        for(int i=0;i<boxes.length;i+=6)for(int d=0;d<3;d++)
            if(!Double.isFinite(boxes[i+d])||!Double.isFinite(boxes[i+d+3])||boxes[i+d]>boxes[i+d+3])
                throw new IllegalArgumentException("box bounds");
    }
    private static boolean clip(double ax,double ay,double az,double bx,double by,double bz,double[] box,int i,double[] out) {
        double lo=0,hi=1;
        for(int d=0;d<3;d++) {
            double a=d==0?ax:d==1?ay:az,b=d==0?bx:d==1?by:bz,v=b-a;
            double min=box[i+d],max=box[i+d+3];
            if(v==0){if(a<min||a>max)return false;continue;}
            double t0=(min-a)/v,t1=(max-a)/v;
            lo=Math.max(lo,Math.min(t0,t1));hi=Math.min(hi,Math.max(t0,t1));
            if(lo>hi)return false;
        }
        out[0]=lo;out[1]=hi;return true;
    }
}
