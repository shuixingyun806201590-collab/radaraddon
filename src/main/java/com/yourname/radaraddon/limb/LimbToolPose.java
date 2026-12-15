package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigMath;

/** Position the wrist first. Resolve the last joint in its parent frame, never by
 * changing the direction of the effect. Coordinates are relative to the base. */
public final class LimbToolPose {
    private int choice;
    private boolean ready, holding;
    private double[] last;
    private double lastScore;
    private static final double[][] PROBES={{0,0,0},{0,-.54,0},{0,.48,0},{.46,0,0},{-.46,0,0},{0,0,.46},{0,0,-.46}};

    public static boolean aligned(double dot,double distance,boolean emitting) {
        return distance>.05 && dot>=Math.cos(Math.toRadians(Math.min(emitting?2.5:1.6,
            Math.toDegrees(Math.atan2(emitting?.55:.35,distance)))));
    }

    // Pivot to tool tip, sampled at most half a block apart.
    static boolean obstructed(double[] pivot,double[] tip,LimbTentacleSolid solid) {
        double dx=tip[0]-pivot[0],dy=tip[1]-pivot[1],dz=tip[2]-pivot[2];
        int n=Math.max(1,(int)Math.ceil(2*Math.sqrt(dx*dx+dy*dy+dz*dz)));
        for(int i=0;i<=n;i++) {
            double u=(double)i/n;
            for(double[] o:PROBES)
                if(solid.out(pivot[0]+u*dx+o[0],pivot[1]+u*dy+o[1],pivot[2]+u*dz+o[2])!=null) return true;
        }
        return false;
    }

    public double[] solve(int f,int[][] h,double[] rest,double[] current,double[] goal,
                          LimbTentacleSolid solid,boolean refresh,boolean hold,boolean trapped) {
        if (last==null || last.length!=current.length) { ready=false; choice=0; }
        if (hold && !trapped && ready) {
            if (!holding) last=current.clone();
            holding=true;
            return last.clone();
        }
        holding=hold;
        int count=h.length;
        double[][] pivots=new double[count][], pre=new double[count][];
        double best=Double.POSITIVE_INFINITY;
        double[] result=null;
        int selected=choice;
        // Re-evaluate the other routes on a staggered schedule. The wrist follows every tick.
        int attempts=!ready || refresh || trapped ? 5 : 1;
        for(int pass=0;pass<attempts;pass++) {
            int route=(choice+pass)%5;
            double[] v=new double[current.length];
            double[] root=LimbKinematics.pivot(f,h[0]);
            double distance=goal==null?100:Math.sqrt(sq(goal[0]-root[0])+sq(goal[1]-root[1])+sq(goal[2]-root[2]));
            double span=Math.max(1,h[count-1][0]-h[0][0]);
            double close=Math.max(0,Math.min(1,1-distance/(span+4)));
            double lift=switch(route) {case 1->65; case 4->80; default->32;};
            lift=Math.min(84,lift+close*24);
            for(int j=0;j<count-1;j++) {
                double pitch=j==0?lift:(j==1 && count>2 ? -lift*(route==4?0.18:0.72):0);
                v[2*j]=LimbKinematics.clamp(pitch,LimbKinematics.pitchMin(h[j]),LimbKinematics.pitchMax(h[j]));
                v[2*j+1]=(route==2?1:route==3?-1:0)*Math.min(18,52.0/count);
            }
            int k=count-1;
            LimbTentacleIK.forward(f,h,v,rest,pivots,pre);
            double[] p=pivots[k];
            if (goal!=null) {
                double[] local=CraneRigMath.unrotate(pre[k],goal[0]-p[0],goal[1]-p[1],goal[2]-p[2]);
                double[] ahead=LimbKinematics.forward(f),right=LimbKinematics.right(f);
                double yaw=Math.toDegrees(Math.atan2(local[0]*right[0]+local[2]*right[2],
                        local[0]*ahead[0]+local[2]*ahead[2]));
                double pitch=Math.toDegrees(Math.atan2(local[1],Math.hypot(local[0],local[2])));
                v[2*k]=LimbKinematics.clamp(pitch,LimbKinematics.pitchMin(h[k]),LimbKinematics.pitchMax(h[k]));
                v[2*k+1]=LimbKinematics.clamp(yaw,-LimbKinematics.yawLimit(h[k]),LimbKinematics.yawLimit(h[k]));
            } else v[2*k]=LimbKinematics.clamp(14,LimbKinematics.pitchMin(h[k]),LimbKinematics.pitchMax(h[k]));
            double[] tip=LimbTentacleIK.forward(f,h,v,rest,null,null);
            double cost=route==choice?0:.12;
            if (goal!=null) {
                double x=goal[0]-tip[0],y=goal[1]-tip[1],z=goal[2]-tip[2];
                double dot=(tip[3]*x+tip[4]*y+tip[5]*z)/Math.max(1e-6,Math.sqrt(x*x+y*y+z*z));
                cost+=200*(1-dot);
            }
            if (obstructed(p,tip,solid)) cost+=1000;
            for(int j=0;j<k;j++) if(obstructed(pivots[j],pivots[j+1],solid)) cost+=700;
            for(int j=0;j<v.length;j++) cost+=sq((v[j]-current[j])/180.0)*.25;
            if (trapped && route==choice) cost+=3;
            if (cost<best) { best=cost; result=v; selected=route; }
            if (pass==0 && !trapped && cost<.01) break;
        }
        choice=selected;
        last=result.clone();
        lastScore=best;
        ready=true;
        return result;
    }

    public boolean blocked() { return lastScore>=700; }
    private static double sq(double x) {return x*x;}
}
