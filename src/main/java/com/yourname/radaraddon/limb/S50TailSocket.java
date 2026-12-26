package com.yourname.radaraddon.limb;

/**
 * Narrow phase for the two square spars in the original east-facing S50 tail channel.
 * A circumscribed capsule overlaps each wall by sqrt(4.5)-1.5 blocks before the motor
 * moves. Only replace those contacts with the oriented square section. Other blocks,
 * ships, terrain and the remaining links always keep the usual swept capsules.
 */
final class S50TailSocket {
    private static final double HALF=1.5, LENGTH=8;
    private final double[][] axes=new double[3][3];
    private double x,y,z,extent,dx,dy,dz,ex,ey,ez,gap,nx,ny,nz;

    static boolean matches(int facing,int[][] h) {
        return facing==3 && h.length==15 && LimbKinematics.mountYaw(h)==0
                && joint(h[0],1,-1,3) && joint(h[1],9,-1,3) && joint(h[2],18,0,1);
    }

    // The aft-facing S50 shaft must curl past 180 degrees to face the bow.
    private static final int[] PITCH={10,54,36,23,17,12,7,6,4,5,6,6,7,13,25};

    static double watch(int[][] h,double[] rest,double[] actual,double[] pose,double[] goal,
                        double[][][] samples,LimbTentacleSolid solid,double[][] others) {
        for (int i=0;i<PITCH.length;i++) {
            pose[2*i]=PITCH[i];
            pose[2*i+1]=0;
        }
        if (goal==null) return Double.NaN;
        double[] arc=pose.clone();
        double error=LimbTentacleIK.solveFree(3,h,rest,pose,goal,null,samples,solid,4,
                new LimbIkPosture(arc,actual).space(others),2);
        // A scan may steer a curved tail, not straighten it towards an unreachable point.
        for (int i=0;i<pose.length;i++)
            pose[i]=LimbKinematics.clamp(pose[i],arc[i]-3,arc[i]+3);
        lift(pose);
        return error;
    }

    static double track(int[][] h,double[] rest,double[] actual,double[] pose,double[] goal,double[] axis,
                        double[][][] samples,LimbTentacleSolid solid,double[][] others) {
        System.arraycopy(actual,0,pose,0,actual.length);
        pose[0]=PITCH[0];
        pose[2]=PITCH[1];
        pose[1]=pose[3]=0;
        // With the first thin elbow at its stop the remaining wrist joints must
        // carry the descent. Otherwise the solver spends each tick asking that
        // elbow for a further turn while the real tip stays above the target.
        int free=actual[4]>84 ? 3 : 2;
        LimbIkPosture posture=new LimbIkPosture(null,actual).space(others);
        double error=LimbTentacleIK.solveFree(3,h,rest,pose,goal,axis,samples,solid,10,posture,free);
        if (axis!=null && error>1.4) {
            // At full extension relax only the wrist direction, never the solid sweeps.
            error=LimbTentacleIK.solveFree(3,h,rest,pose,goal,null,samples,solid,6,posture,free);
        }
        return error;
    }

    // P1 can lower the root to 2-5 degrees while curling the thin links high over the deck.
    // Give only the two shafts a centred idle intent. The ordinary spring, joint limits,
    // hull and terrain sweeps still decide how far the arm can actually rise.
    static void lift(double[] desired) {
        // The rear corners of the housing hit the hull just below 12 degrees in the
        // final per-block clearance check. Let the elbow carry the rest of the lift.
        desired[0]=10;
        desired[2]=Math.max(15,desired[2]);
        desired[1]=desired[3]=0;
    }

    private static boolean joint(int[] h,int k,int side,int n) {
        return h[0]==k && h[1]==side && h[2]==side && h[3]==n && LimbKinematics.offset(h)==0;
    }

    // The captured block maps have unique keys. Count plus bounds proves the cuboid is full.
    static boolean member(int j,int x,int y,int z) {
        return x>=-1 && x<=6+j && y>=-1 && y<=1 && z>=-1 && z<=1;
    }

    static boolean slot(int x,int y,int z) {
        return x>=0 && x<=9 && y>=-2 && y<=2 && z>=-2 && z<=2
                && (x==0 || y==-2 || x<=8 && (z==-2 || z==2));
    }

    void prepare(LimbCapsulePose pose,int j) {
        double[] a=pose.point[j], b=pose.point[j+1];
        double[] f=axes[0], u=axes[1], r=axes[2];
        for (int i=0;i<3;i++) {
            f[i]=(b[i]-a[i])/LENGTH;
            r[i]=pose.axes[2*j][i];
        }
        u[0]=r[1]*f[2]-r[2]*f[1]; u[1]=r[2]*f[0]-r[0]*f[2]; u[2]=r[0]*f[1]-r[1]*f[0];
        // The root's rear half is the fixed housing. Carry the next joint's rear half
        // on the incoming spar. The second spar ends at the first small hinge's face.
        extent=j==0 ? 4 : 3.75;
        x=a[0]+f[0]*extent; y=a[1]+f[1]*extent; z=a[2]+f[2]*extent;
    }

    /** Exact 15-axis box test, entirely base-local. No allocations inside a sweep. */
    void test(double x0,double y0,double z0,double x1,double y1,double z1,double[] hit) {
        ex=(x1-x0)*.5; ey=(y1-y0)*.5; ez=(z1-z0)*.5;
        dx=x-(x0+ex); dy=y-(y0+ey); dz=z-(z0+ez);
        gap=-Double.MAX_VALUE;
        double limit=hit[0];
        if (reject(1,0,0,limit) || reject(0,1,0,limit) || reject(0,0,1,limit)) return;
        for (double[] a:axes) {
            if (reject(a[0],a[1],a[2],limit) || reject(0,a[2],-a[1],limit)
                    || reject(-a[2],0,a[0],limit) || reject(a[1],-a[0],0,limit)) return;
        }
        double[] f=axes[0];
        double along=extent-(dx*f[0]+dy*f[1]+dz*f[2]);
        hit[0]=gap; hit[1]=nx; hit[2]=ny; hit[3]=nz;
        hit[4]=Math.max(0,Math.min(2*extent,along))/LENGTH;
    }

    private boolean reject(double i,double j,double k,double limit) {
        double square=i*i+j*j+k*k;
        if (square<1e-16) return false;
        double d=i*dx+j*dy+k*dz;
        double width=ex*Math.abs(i)+ey*Math.abs(j)+ez*Math.abs(k)
                +extent*dot(axes[0],i,j,k)+HALF*(dot(axes[1],i,j,k)+dot(axes[2],i,j,k));
        double scale=1/Math.sqrt(square);
        double g=(Math.abs(d)-width)*scale;
        if (g>=limit) return true;
        if (g>gap) {
            gap=g;
            if (d<0) scale=-scale;
            nx=i*scale; ny=j*scale; nz=k*scale;
        }
        return false;
    }

    private static double dot(double[] v,double i,double j,double k) {
        return Math.abs(v[0]*i+v[1]*j+v[2]*k);
    }
}
