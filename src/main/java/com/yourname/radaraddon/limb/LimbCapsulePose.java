package com.yourname.radaraddon.limb;

/** Scratch FK in the same forward, right, up basis as LimbTentacleIK.
 * Keep the axes of each joint for the contact Jacobian. No arrays created by solve. */
final class LimbCapsulePose {
    final double[][] point, axes;
    private final double[][] delta;
    private double forwardX, forwardZ;

    LimbCapsulePose(int n) {
        point = new double[n+1][3];
        axes = new double[2*n][3];
        delta = new double[n][3];
    }

    void geometry(int facing, int[][] h, double[] grip) {
        double fx = facing == 1 ? -1 : facing == 3 ? 1 : 0;
        double fz = facing == 0 ? 1 : facing == 2 ? -1 : 0;
        double a = Math.toRadians(LimbKinematics.mountYaw(h)), c = Math.cos(a), s = Math.sin(a);
        forwardX = c*fx - s*fz;
        forwardZ = s*fx + c*fz;
        double prevF = 0, prevR = 0, prevU = 0;
        for (int j = 0; j <= h.length; j++) {
            double f, r, u;
            if (j == h.length) {
                // End at the physical claw. The extra grip point is allowed to touch a surface.
                f = (grip[0]-.5)*fx + (grip[2]-.5)*fz - LimbTentacleIK.GRIP_AHEAD;
                r = (grip[2]-.5)*fx - (grip[0]-.5)*fz;
                u = grip[1]-.5;
            } else {
                double half = (h[j][3]-1)*.5;
                f = h[j][0] + half + LimbKinematics.offset(h[j]);
                r = h[j][1] + half;
                u = h[j][2] + half;
            }
            if (j == 0) {
                set(point[0], .5 + forwardX*f - forwardZ*r, .5 + u, .5 + forwardZ*f + forwardX*r);
            } else set(delta[j-1], f-prevF, r-prevR, u-prevU);
            prevF=f; prevR=r; prevU=u;
        }
    }

    void solve(double[] angles) {
        double fx=forwardX, fy=0, fz=forwardZ, rx=-fz, ry=0, rz=fx, ux=0, uy=1, uz=0;
        for (int j=0; j<delta.length; j++) {
            double yaw=Math.toRadians(angles[2*j+1]), pitch=Math.toRadians(angles[2*j]);
            double c=Math.cos(yaw), s=Math.sin(yaw);
            double x=fx*c+rx*s, y=fy*c+ry*s, z=fz*c+rz*s;
            rx=rx*c-fx*s; ry=ry*c-fy*s; rz=rz*c-fz*s;
            set(axes[2*j],rx,ry,rz);
            set(axes[2*j+1],-ux,-uy,-uz);
            c=Math.cos(pitch); s=Math.sin(pitch);
            fx=x*c+ux*s; fy=y*c+uy*s; fz=z*c+uz*s;
            ux=ux*c-x*s; uy=uy*c-y*s; uz=uz*c-z*s;
            double[] p=point[j], d=delta[j];
            set(point[j+1], p[0]+d[0]*fx+d[1]*rx+d[2]*ux,
                    p[1]+d[0]*fy+d[1]*ry+d[2]*uy, p[2]+d[0]*fz+d[1]*rz+d[2]*uz);
        }
    }

    private static void set(double[] p,double x,double y,double z) {
        p[0]=x; p[1]=y; p[2]=z;
    }
}
