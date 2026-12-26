package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigMath;

/** Position the wrist first. Resolve the last joint in its parent frame, never by
 * changing the direction of the effect. Coordinates are relative to the base. */
public final class LimbToolPose {
    private int choice;
    private boolean ready, holding;
    private double[] last;
    private double lastScore;
    private int stalled;
    public boolean unreachable(){return stalled>=8;}
    /** Final two channels are solved against this tick's moving parents, before collision sweep. */
    public static void follow(int f,int[][] hinges,double[] rest,double[] goal,double[] current,double[] out,double speed){
        if(goal==null || hinges.length==0 || out.length!=2*hinges.length)return;
        int k=hinges.length-1;
        double[][] points=new double[k+1][],pre=new double[k+1][];
        double[] forward=LimbKinematics.forward(f),right=LimbKinematics.right(f);
        double[] pivot=LimbKinematics.pivot(f,hinges[k]);
        // A wide joint or an offset end block need not be centred on its pivot.
        double rx=rest[0]-pivot[0],rz=rest[2]-pivot[2];
        double off=rx*right[0]+rz*right[2],up=rest[1]-pivot[1];
        double step=speed*.05;
        LimbTentacleIK.forward(f,hinges,out,rest,points,pre);
        double[] p=points[k];
        double[] g=CraneRigMath.unrotate(pre[k],goal[0]-p[0],goal[1]-p[1],goal[2]-p[2]);
        double a=g[0]*forward[0]+g[2]*forward[2],b=g[0]*right[0]+g[2]*right[2];
        double length=Math.hypot(a,b);
        double y=length<1e-6 ? out[2*k+1] : Math.toDegrees(Math.atan2(b,a)-Math.asin(LimbKinematics.clamp(off/length,-1,1)));
        double horizontal=Math.sqrt(Math.max(0,length*length-off*off));
        double pitch=Math.toDegrees(Math.atan2(g[1],horizontal)-Math.asin(LimbKinematics.clamp(up/Math.max(1e-6,Math.hypot(g[1],horizontal)),-1,1)));
        out[2*k]=LimbKinematics.clamp(LimbKinematics.clamp(pitch,current[2*k]-step,current[2*k]+step),
                LimbKinematics.pitchMin(hinges[k]),LimbKinematics.pitchMax(hinges[k]));
        out[2*k+1]=yaw(LimbKinematics.clamp(y,current[2*k+1]-step,current[2*k+1]+step));
    }
    private static final double[][] PROBES={{0,0,0},{0,-.54,0},{0,.48,0},{.46,0,0},{-.46,0,0},{0,0,.46},{0,0,-.46}};

    // Check lateral separation at the cursor as well as angle, so distant beams cannot drift several blocks.
    public static boolean aligned(double dot,double distance,boolean emitting) {
        double tolerance=emitting?.50:.30;
        return distance>.05 && dot>=Math.cos(Math.toRadians(emitting?7:3.5))
                && distance*distance*Math.max(0,1-dot*dot)<=tolerance*tolerance;
    }

    private static double yaw(double value) {
        return LimbKinematics.clamp(value,-LimbKinematics.YAW_MAX,LimbKinematics.YAW_MAX);
    }

    // Aim the whole chain. In each parent frame compute the angular residual at the
    // tool pivot, then spread it across hinges that can still move in that direction.
    private static void aim(int f,int[][] h,double[] rest,double[] v,double[] goal,double[][] pivots,double[][] pre) {
        int k=h.length-1;
        double[] forward=LimbKinematics.forward(f), right=LimbKinematics.right(f);
        for(int round=0;round<6;round++) {
            LimbTentacleIK.forward(f,h,v,rest,pivots,pre);
            double[] p=pivots[k];
            double[] g=CraneRigMath.unrotate(pre[k],goal[0]-p[0],goal[1]-p[1],goal[2]-p[2]);
            double a=g[0]*forward[0]+g[2]*forward[2], b=g[0]*right[0]+g[2]*right[2];
            double y=Math.toDegrees(Math.atan2(b,a));
            double pitch=Math.toDegrees(Math.atan2(g[1],Math.hypot(a,b)));
            v[2*k+1]=yaw(y);
            v[2*k]=LimbKinematics.clamp(pitch,LimbKinematics.pitchMin(h[k]),LimbKinematics.pitchMax(h[k]));
            if (round==5 || k==0) break;
            double dy=y-v[2*k+1], dp=pitch-v[2*k];
            if (Math.abs(dy)+Math.abs(dp)<.001) break;
            double distance=Math.max(1,Math.sqrt(a*a+b*b+g[1]*g[1]));
            boolean moved=false;
            for(int j=k-1;j>=0;j--) {
                double leverage=1+Math.max(0,h[k][0]-h[j][0])/distance;
                double oldYaw=v[2*j+1], oldPitch=v[2*j];
                double step=1.08/((j+1)*leverage);
                v[2*j+1]=yaw(oldYaw+dy*step);
                v[2*j]=LimbKinematics.clamp(oldPitch+dp*step,LimbKinematics.pitchMin(h[j]),LimbKinematics.pitchMax(h[j]));
                dy-=(v[2*j+1]-oldYaw)*leverage;
                dp-=(v[2*j]-oldPitch)*leverage;
                moved|=Math.abs(v[2*j+1]-oldYaw)+Math.abs(v[2*j]-oldPitch)>.0001;
            }
            if(!moved) break;
        }
    }

    // Prevent a folded tool from cutting through an earlier link. Exclude the
    // common knuckle, but test the rest of the tool against all previous links.
    static boolean foldedAt(int f,int[][] h,double[] angles,double[] rest) {
        double bend=0;
        for(int i=2;i<angles.length;i++) bend+=Math.abs(angles[i]);
        if (bend<85) return false;
        double[][] joints=new double[h.length][];
        double[] tip=LimbTentacleIK.forward(f,h,angles,rest,joints,null);
        return folded(joints,tip);
    }

    static boolean folded(double[][] joints,double[] tip) {
        int k=joints.length-1;
        double[] root=joints[k];
        double dx=tip[0]-root[0],dy=tip[1]-root[1],dz=tip[2]-root[2];
        int steps=(int)Math.ceil(2*Math.sqrt(dx*dx+dy*dy+dz*dz));
        for(int n=3;n<=steps;n++) {
            double u=(double)n/steps;
            for(int j=0;j<k;j++) {
                double[] p=joints[j],q=joints[j+1];
                double x=root[0]+dx*u-p[0],y=root[1]+dy*u-p[1],z=root[2]+dz*u-p[2];
                double a=q[0]-p[0],b=q[1]-p[1],c=q[2]-p[2];
                double t=LimbKinematics.clamp((x*a+y*b+z*c)/Math.max(.0001,a*a+b*b+c*c),0,1);
                if (sq(x-t*a)+sq(y-t*b)+sq(z-t*c)<1.05*1.05) return true;
            }
        }
        return false;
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
            double[] root=LimbKinematics.root(f,h);
            double distance=goal==null?100:Math.sqrt(sq(goal[0]-root[0])+sq(goal[1]-root[1])+sq(goal[2]-root[2]));
            double span=Math.max(1,h[count-1][0]-h[0][0]);
            double close=Math.max(0,Math.min(1,1-distance/(span+4)));
            double[] ahead=LimbKinematics.rotateYaw(LimbKinematics.forward(f),LimbKinematics.mountYaw(h));
            double[] right={-ahead[2],0,ahead[0]};
            double xz=goal==null?0:Math.toDegrees(Math.atan2((goal[0]-root[0])*right[0]+(goal[2]-root[2])*right[2],
                    (goal[0]-root[0])*ahead[0]+(goal[2]-root[2])*ahead[2]));
            double lift=switch(route) {case 1->65; case 4->80; case 3->12; default->32;};
            lift=Math.min(84,lift+close*24);
            for(int j=0;j<count-1;j++) {
                double pitch=j==0?lift:(j==1 ? -lift*(route==4?1.08:route==1?1:.72):0);
                if (route==4 && j==2) pitch=-26;
                v[2*j]=LimbKinematics.clamp(pitch,LimbKinematics.pitchMin(h[j]),LimbKinematics.pitchMax(h[j]));
                double bias=(route==2?1:route==3?-1:0)*Math.min(10,30.0/count);
                v[2*j+1]=yaw(xz/count + (j==0?bias:-bias/Math.max(1,count-2)));
            }
            int k=count-1;
            if (goal!=null) aim(f,h,rest,v,goal,pivots,pre);
            else v[2*k]=LimbKinematics.clamp(14,LimbKinematics.pitchMin(h[k]),LimbKinematics.pitchMax(h[k]));
            double[] tip=LimbTentacleIK.forward(f,h,v,rest,pivots,null);
            double[] p=pivots[k];
            if (folded(pivots,tip)) {
                if(attempts==1) attempts=5;
                continue;
            }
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
            if (cost>=700 && !trapped && attempts==1 && lastScore<700) attempts=5;
            if (cost<best) { best=cost; result=v; selected=route; }
            if (pass==0 && !trapped && cost<.01) break;
        }
        if(result==null || best>=700) result=current.clone();
        if(goal!=null && best<700){
            double[] tip=LimbTentacleIK.forward(f,h,result,rest,null,null);
            double dot=0,d2=0;
            for(int i=0;i<3;i++){
                double delta=goal[i]-tip[i];dot+=tip[i+3]*delta;d2+=delta*delta;
            }
            double dist=Math.sqrt(d2);
            stalled=!aligned(dot/Math.max(.0001,dist),dist,true)?Math.min(8,stalled+1):0;
        }else stalled=0;
        choice=selected;
        last=result.clone();
        lastScore=best;
        ready=true;
        return result;
    }

    public boolean blocked() { return lastScore>=700; }
    private static double sq(double x) {return x*x;}
}
