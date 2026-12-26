package com.yourname.radaraddon.limb;

/** One instance per server arm. Angles are degrees, rates degrees/s. All geometry is in the base's frame. */
final class LimbJointMotion {
    static final int IDLE=0, TRACK=1, CHARGE=2, STRIKE=3, REBOUND=4;
    static final int STEPS=4;
    private static final double DT=.05/STEPS, SKIN=.28, EPS=1e-6;
    // Natural angular frequency and the maximum angular acceleration of each motion.
    private static final double[] OMEGA={9,19,16,31,28}, ACCEL={760,3200,2200,10600,6800};
    private final double[] velocity, angle, next, gradient, trial, gap, travel, hit=new double[5];
    final double[] desired, radius;
    final LimbCapsulePose pose;
    private long last=Long.MIN_VALUE;
    private int constrained;
    private boolean crowded;
    boolean contactTip,socket;
    private final double[] knuckle=new double[3], tipHit=new double[5];

    LimbJointMotion(int joints) {
        int n=2*joints;
        pose=new LimbCapsulePose(joints);
        velocity=new double[n]; angle=new double[n]; next=new double[n]; desired=new double[n];
        gradient=new double[n]; trial=new double[n];
        gap=new double[joints]; travel=new double[joints]; radius=new double[joints];
    }

    boolean blocked() { return constrained>=STEPS-1; }
    boolean crowded() { return crowded; }
    double velocity(int i) { return velocity[i]; }

    double[] step(long tick, int[][] h, double[] measured, int mode, double speed, double stiffness,
                  double damping, LimbCapsuleField field, double[][] others) {
        boolean reset=last!=tick-1;
        last=tick;
        for (int i=0;i<angle.length;i++) {
            // A block-shape backstop, an edit or a resync can change the actual preceding pose.
            if (reset || Math.abs(measured[i]-angle[i])>1e-5) velocity[i]=0;
            angle[i]=measured[i];
        }
        double k=OMEGA[mode]*OMEGA[mode]*stiffness, c=2*Math.sqrt(k)*damping;
        double vmax=Math.min(mode==REBOUND ? 140 : 2000,Math.max(0,speed)), amax=ACCEL[mode];
        constrained=0;
        crowded=false;
        for (int sub=0;sub<STEPS;sub++) {
            pose.solve(angle);
            double reach=0;
            for (int j=h.length-1;j>=0;j--) {
                double[] a=pose.point[j], b=pose.point[j+1];
                reach+=Math.sqrt(sq(b[0]-a[0])+sq(b[1]-a[1])+sq(b[2]-a[2]));
                travel[j]=reach;
            }
            for (int i=0;i<angle.length;i++) {
                // The first square spar is keyed by a slot of exactly its own width.
                // A tiny nonzero yaw after a resync used to bounce between the walls,
                // cancelling the entire chain on every substep. Centre this axis only.
                if (socket && i==1) {
                    next[i]=angle[i]-clamp(angle[i],vmax*DT);
                    continue;
                }
                double goal=Double.isFinite(desired[i]) ? limit(h,i,desired[i]) : angle[i];
                double acc=clamp(k*(goal-angle[i])-c*velocity[i],amax);
                double v=clamp(velocity[i]+acc*DT,vmax);
                next[i]=limit(h,i,angle[i]+DT*v);
                velocity[i]=(next[i]-angle[i])/DT;
            }
            for (int j=0;j<h.length;j++) {
                nearest(field,j);
                gap[j]=Math.min(0,hit[0]);
                if (hit[0]<SKIN) soften(h,j,vmax,1);
                if (others!=null) {
                    peers(j,others);
                    if (hit[0]<SKIN) {
                        crowded=true;
                        soften(h,j,vmax,1.45);
                    }
                }
            }
            if (sweep(h,field,vmax)) constrained++;
            for (int i=0;i<angle.length;i++) {
                // A normal impulse removes only motion into the surface. Never store a spring wind-up.
                double actual=(next[i]-angle[i])/DT;
                if (Math.abs(actual-velocity[i])>1e-6) velocity[i]=actual;
                if (limit(h,i,next[i]+actual*DT)==next[i]) velocity[i]=0;
                angle[i]=next[i];
            }
        }
        return angle;
    }

    // A wide shaft's spherical end cap can stop a claw several blocks above its target.
    // In contact tasks terminate the shaft early and sweep the physical hand as a second,
    // narrower capsule. Map its contact fraction back into the complete segment for the Jacobian.
    double nearest(LimbCapsuleField field,int j) {
        double[] a=pose.point[j], b=pose.point[j+1];
        double r=radius[j];
        if (!contactTip || j+1!=radius.length || r<=.5) {
            field.nearest(a,b,r,SKIN,hit);
            return hit[0];
        }
        double length=Math.sqrt(sq(a[0]-b[0])+sq(a[1]-b[1])+sq(a[2]-b[2]));
        double t=Math.max(0,1-(r-.5)/Math.max(.001,length));
        for (int i=0;i<3;i++) knuckle[i]=a[i]+t*(b[i]-a[i]);
        field.nearest(a,knuckle,r,SKIN,hit);
        hit[4]*=t;
        field.nearest(knuckle,b,.5,SKIN,tipHit);
        if (tipHit[0]<hit[0]) {
            System.arraycopy(tipHit,0,hit,0,4);
            hit[4]=t+(1-t)*tipHit[4];
        }
        return hit[0];
    }

    /** Quadratic potential in the approach band, expressed as an outward displacement per substep. */
    private void soften(int[][] h,int j,double vmax,double gain) {
        double n2=jacobian(j);
        if (n2<1e-10) return;
        double inward=0;
        for (int i=0;i<2*j+2;i++) inward-=gradient[i]*(next[i]-angle[i]);
        double w=Math.min(1,(SKIN-hit[0])/SKIN);
        double push=gain*w*w*(.36*Math.max(0,inward)+.0006+Math.min(.007,Math.max(0,-hit[0])*.025));
        project(h,j,push/(n2+.0001),vmax);
    }

    /** Sample the swept tube, bounding arc travel even when the two endpoint poses are both free.
     * Linearize at the first crossing, remove its inward component and re-sweep the modified step.
     * In a corner, retain the last verified partial advance rather than rewinding earlier substeps. */
    private boolean sweep(int[][] h,LimbCapsuleField field,double vmax) {
        boolean contact=false;
        for (int pass=0;pass<4;pass++) {
            double arc=0;
            for (int i=0;i<angle.length;i++) arc+=Math.abs(next[i]-angle[i])*travel[i/2];
            arc=Math.toRadians(arc);
            if (arc<1e-10) return contact;
            final int maxSlices=12;
            if (arc>maxSlices*.43) {
                double f=maxSlices*.43/arc;
                for (int i=0;i<next.length;i++) next[i]=angle[i]+f*(next[i]-angle[i]);
            }
            int slices=Math.min(maxSlices,Math.max(1,(int)Math.ceil(arc/.43)));
            boolean retry=false;
            for (int slice=1;slice<=slices; slice++) {
                double f=(double)slice/slices;
                for (int i=0;i<trial.length;i++) trial[i]=angle[i]+f*(next[i]-angle[i]);
                pose.solve(trial);
                int collision=-1;
                for (int j=0;j<h.length;j++) {
                    nearest(field,j);
                    if (hit[0]<gap[j]-EPS) { collision=j; break; }
                }
                if (collision<0) continue;
                contact=true;
                double norm=jacobian(collision);
                if (pass==3 || norm<1e-10) {
                    double safe=(double)(slice-1)/slices;
                    for (int i=0;i<next.length;i++) next[i]=angle[i]+safe*(next[i]-angle[i]);
                    return true;
                }
                project(h,collision,(gap[collision]-hit[0]+.0002)/(f*norm),vmax);
                retry=true;
                break;
            }
            if (!retry) return contact;
        }
        return contact;
    }

    /** Normal row n dot (axis x lever) of the contact Jacobian in blocks/degree. */
    private double jacobian(int j) {
        double[] a=pose.point[j], b=pose.point[j+1];
        double x=a[0]+hit[4]*(b[0]-a[0]), y=a[1]+hit[4]*(b[1]-a[1]), z=a[2]+hit[4]*(b[2]-a[2]);
        double sum=0;
        for (int i=0;i<2*j+2;i++) {
            // A wall impulse must not reintroduce motion along the keyed axis.
            if (socket && i==1) { gradient[i]=0; continue; }
            double[] p=pose.point[i/2], u=pose.axes[i];
            double dx=x-p[0],dy=y-p[1],dz=z-p[2];
            double g=Math.toRadians(hit[1]*(u[1]*dz-u[2]*dy)+hit[2]*(u[2]*dx-u[0]*dz)+hit[3]*(u[0]*dy-u[1]*dx));
            gradient[i]=g;
            sum+=g*g;
        }
        return sum;
    }

    private void project(int[][] h,int j,double d,double speed) {
        for (int i=0;i<2*j+2;i++) {
            double step=clamp(next[i]+gradient[i]*d-angle[i],speed*DT);
            next[i]=limit(h,i,angle[i]+step);
        }
    }

    // Nearby arms share their current axes and radii. Minimize distance between two finite segments.
    private void peers(int j,double[][] others) {
        double[] a=pose.point[j], b=pose.point[j+1];
        double x=b[0]-a[0], y=b[1]-a[1], z=b[2]-a[2], aa=x*x+y*y+z*z;
        hit[0]=SKIN;
        for (double[] o:others) {
            double dx=a[0]-o[0], dy=a[1]-o[1], dz=a[2]-o[2];
            double u=o[4]-o[0], v=o[5]-o[1], w=o[6]-o[2];
            double bb=u*u+v*v+w*w, ab=x*u+y*v+z*w;
            double ad=x*dx+y*dy+z*dz, bd=u*dx+v*dy+w*dz;
            double det=aa*bb-ab*ab;
            double t=det>1e-10 ? unit((ab*bd-bb*ad)/det) : 0;
            double s=bb>1e-10 ? unit((bd+t*ab)/bb) : 0;
            t=aa>1e-10 ? unit((s*ab-ad)/aa) : 0;
            dx+=t*x-s*u; dy+=t*y-s*v; dz+=t*z-s*w;
            double d=Math.sqrt(dx*dx+dy*dy+dz*dz), clearance=d-radius[j]-o[3];
            if (clearance<hit[0] && d<=1e-8) {
                // At an exact crossing use the common normal. Swapping the two arms reverses it.
                dx=y*w-z*v; dy=z*u-x*w; dz=x*v-y*u;
                d=Math.sqrt(dx*dx+dy*dy+dz*dz);
                if (d<=1e-8) {
                    dx=-z; dy=0; dz=x;
                    d=Math.hypot(dx,dz);
                    if (d<=1e-8) { dx=1; d=1; }
                }
            }
            if (clearance<hit[0]) {
                hit[0]=clearance; hit[1]=dx/d; hit[2]=dy/d; hit[3]=dz/d; hit[4]=t;
            }
        }
    }

    private static double limit(int[][] h,int i,double v) {
        return (i&1)!=0 ? clamp(v,LimbKinematics.YAW_MAX)
                : LimbKinematics.clamp(v,LimbKinematics.pitchMin(h[i/2]),LimbKinematics.pitchMax(h[i/2]));
    }
    private static double clamp(double v,double max) { return Math.min(max,Math.max(-max,v)); }
    private static double unit(double v) { return Math.max(0,Math.min(1,v)); }
    private static double sq(double v) { return v*v; }
}
