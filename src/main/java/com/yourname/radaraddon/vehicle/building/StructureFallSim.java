package com.yourname.radaraddon.vehicle.building;

import java.util.Arrays;

/**
 * Immutable motion shared by the renderer and server. All points are in the input grid frame.
 * Rotate about (dirZ,0,-dirX) through thetaAt(t) around the pivot, then add dropAt(t) to Y.
 */
public final class StructureFallSim {
    public static final byte DROP=0, TOPPLE=1;
    public static final int SAMPLE_MAX=32, MAX_TICKS=160;
    private static final double G=9.81, TICK=.05, FLAT=Math.PI*.5;
    public final byte mode;
    public final double dirX,dirZ,pivotX,pivotY,pivotZ;
    private final int[] cells,samples;
    private final double[] angles;
    private final double radius,tilt;
    private final int release;

    /** rel is a sequence of integer x,y,z cell corners. The impact uses the same origin. */
    public StructureFallSim(int[] rel,double hitX,double hitY,double hitZ) {
        if (rel.length==0 || rel.length%3!=0 || rel.length>StructureScan.MAX_BLOCKS*3)
            throw new IllegalArgumentException("fragment cells");
        cells=rel.clone();
        int minX=rel[0],minY=rel[1],minZ=rel[2],maxX=minX,maxY=minY,maxZ=minZ;
        double x=0,y=0,z=0;
        for (int i=0;i<rel.length;i+=3) {
            minX=Math.min(minX,rel[i]); maxX=Math.max(maxX,rel[i]);
            minY=Math.min(minY,rel[i+1]); maxY=Math.max(maxY,rel[i+1]);
            minZ=Math.min(minZ,rel[i+2]); maxZ=Math.max(maxZ,rel[i+2]);
            x+=rel[i]+.5; y+=rel[i+1]+.5; z+=rel[i+2]+.5;
        }
        x/=size(); y/=size(); z/=size();
        int width=maxX-minX+1,height=maxY-minY+1,length=maxZ-minZ+1;
        mode=height>=3 && height>Math.min(width,length)*1.25 ? TOPPLE : DROP;

        // Pick the edge facing away from the impact. A central loss favours the thinner axis.
        double dx=x-hitX,dz=z-hitZ;
        if (!Double.isFinite(dx) || !Double.isFinite(dz)) dx=dz=0;
        boolean across=dx==0 && dz==0 ? width<=length : Math.abs(dx)/width>=Math.abs(dz)/length;
        dirX=across ? (dx<0?-1:1) : 0;
        dirZ=across ? 0 : (dz<0?-1:1);
        double edge=Double.NEGATIVE_INFINITY;
        for (int i=0;i<rel.length;i+=3) if (rel[i+1]==minY)
            edge=Math.max(edge,(rel[i]+.5-x)*dirX+(rel[i+2]+.5-z)*dirZ+.5);
        pivotX=mode==TOPPLE ? x+edge*dirX : x;
        pivotY=mode==TOPPLE ? minY : y;
        pivotZ=mode==TOPPLE ? z+edge*dirZ : z;
        double inertia=0, maxR2=0;
        for (int i=0;i<rel.length;i+=3) {
            double s=(rel[i]+.5-pivotX)*dirX+(rel[i+2]+.5-pivotZ)*dirZ;
            double h=rel[i+1]+.5-pivotY;
            inertia+=s*s+h*h+1d/6;
            maxR2=Math.max(maxR2,s*s+h*h);
        }
        radius=Math.sqrt(maxR2)+1;
        tilt=.035+.12*Math.min(1,Math.hypot(dx,dz)/Math.max(width,length));
        angles=mode==TOPPLE ? new double[MAX_TICKS+1] : null;
        release=mode==TOPPLE ? tumble(-edge,y-pivotY,inertia/size()) : 0;
        samples=outline();
    }

    // Initial momentum clears the balance point. Once horizontal, an elevated wall falls freely.
    private int tumble(double s,double h,double k2) {
        double w=.17+Math.sqrt(2*G*Math.max(0,Math.hypot(s,h)-h)/k2);
        double angle=0, dt=TICK/6;
        for (int t=1;t<=MAX_TICKS;t++) {
            for (int sub=0;sub<6 && angle<FLAT;sub++) {
                w+=(G*(s*Math.cos(angle)+h*Math.sin(angle))/k2-.025*w*w)*dt;
                angle+=Math.max(.12,w)*dt;
            }
            angles[t]=Math.min(FLAT,angle);
            if (angle>=FLAT) return t;
        }
        return MAX_TICKS;
    }

    // Lower faces and the turning edge. Spread the bounded probes over the envelope.
    private int[] outline() {
        int[] candidates=new int[size()];
        int count=0;
        for (int i=0;i<cells.length;i+=3) {
            boolean low=true,front=mode==TOPPLE;
            for (int j=0;j<cells.length && (low||front);j+=3) {
                int x=cells[j]-cells[i], y=cells[j+1]-cells[i+1], z=cells[j+2]-cells[i+2];
                if (x==0 && z==0 && y<0) low=false;
                if (x==dirX && z==dirZ && y==0) front=false;
            }
            if (low || front) candidates[count++]=i/3;
        }
        if (count<=SAMPLE_MAX) return Arrays.copyOf(candidates,count);
        double[] nearest=new double[count];
        Arrays.fill(nearest,Double.POSITIVE_INFINITY);
        int[] result=new int[SAMPLE_MAX];
        int pick=0;
        for (int k=0;k<SAMPLE_MAX;k++) {
            result[k]=candidates[pick];
            int p=result[k]*3;
            double best=-1;
            for (int i=0;i<count;i++) {
                int j=candidates[i]*3;
                double dx=cells[j]-cells[p],dy=cells[j+1]-cells[p+1],dz=cells[j+2]-cells[p+2];
                nearest[i]=Math.min(nearest[i],dx*dx+dy*dy+dz*dz);
                if (nearest[i]>best) {best=nearest[i];pick=i;}
            }
        }
        return result;
    }

    public int size(){return cells.length/3;}
    public int sampleCount(){return samples.length;}
    public int sample(int j){return samples[j];}
    public int fallTicks(){return MAX_TICKS;}

    public double thetaAt(double tick) {
        if (!(tick>0)) return 0;
        if (mode==DROP) {
            double f=Math.min(1,tick/32);
            return tilt*f*f*(3-2*f);
        }
        if (tick>=release) return angles[release];
        int i=(int)tick;
        return angles[i]+(angles[i+1]-angles[i])*(tick-i);
    }
    public double dropAt(double tick) {
        if (!(tick>release)) return 0;
        double sec=(Math.min(MAX_TICKS,tick)-release)*TICK;
        return -.5*G*sec*sec;
    }

    public double[] at(int i,double tick,double[] out) {
        return transform(cells[3*i]+.5,cells[3*i+1]+.5,cells[3*i+2]+.5,tick,out);
    }
    public double[] transform(double x,double y,double z,double tick,double[] out) {
        double angle=thetaAt(tick),c=Math.cos(angle),s=Math.sin(angle);
        double d=(x-pivotX)*dirX+(z-pivotZ)*dirZ,h=y-pivotY,move=d*(c-1)+h*s;
        out[0]=x+dirX*move;
        out[1]=pivotY+h*c-d*s+dropAt(tick);
        out[2]=z+dirZ*move;
        return out;
    }

    /** Find the first descending contact, with at most half a cell of travel between probes. */
    public double landing(double from,double to,StructureContact contact) {
        double t=Math.max(0,from),end=Math.min(MAX_TICKS,to);
        while (t<end) {
            double next=Math.min(end,t+1);
            double travel=dropAt(t)-dropAt(next)+radius*(thetaAt(next)-thetaAt(t));
            int steps=Math.max(1,(int)Math.ceil(travel*2));
            double lo=t;
            for (int i=1;i<=steps;i++) {
                double hi=t+(next-t)*i/steps;
                if (touching(lo,hi,contact)) {
                    for (int k=0;k<10;k++) {
                        double mid=(lo+hi)*.5;
                        if (touching(lo,mid,contact)) hi=mid;
                        else lo=mid;
                    }
                    return hi;
                }
                lo=hi;
            }
            t=next;
        }
        return -1;
    }

    private boolean touching(double from,double t,StructureContact contact) {
        double old=thetaAt(from),angle=thetaAt(t);
        double co=Math.cos(old),so=Math.sin(old),c=Math.cos(angle),s=Math.sin(angle);
        double y0=pivotY+dropAt(from),y1=pivotY+dropAt(t);
        for (int index:samples) {
            int i=index*3;
            double x=cells[i]+.5,z=cells[i+2]+.5;
            double d=(x-pivotX)*dirX+(z-pivotZ)*dirZ,h=cells[i+1]-pivotY;
            // The bottom leading corner remains stationary at the hinge. Never hit on ascent.
            double bottom=y1+h*c-(d+.5)*s;
            if (bottom>=y0+h*co-(d+.5)*so-1e-10) continue;
            // Project the same leading lower edge in X/Z. Nudge inward on exact grid boundaries.
            double move=d*(c-1)+(h+.5)*s+(.5-1e-7)*(c-s);
            if (contact.touches(x+dirX*move,bottom,z+dirZ*move)) return true;
        }
        return false;
    }
}
