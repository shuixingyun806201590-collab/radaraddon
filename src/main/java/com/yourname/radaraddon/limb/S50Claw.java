package com.yourname.radaraddon.limb;

/** One pursuit in world coordinates. Progress is measured at the real claw, never at the IK target. */
final class S50Claw {
    static final double REACH=1.75;
    static final int RECOVER=18;
    private boolean diving,ingress,tested;
    private double xOffset,zOffset;
    private double best=Double.POSITIVE_INFINITY;
    private int stalled;
    double x,y,z;

    static boolean captures(double dx,double dy,double dz,double width,double height) {
        double column=Math.min(1.25,.65+width*.5);
        return dx*dx+dz*dz+dy*dy<=REACH*REACH
                || dy>=0 && dy<=height*.5+2 && dx*dx+dz*dz<=column*column;
    }

    static double leadTicks(double speed) {
        return Math.min(6,2.4/Math.max(.001,speed));
    }

    static double apex(double baseY,double targetY,double reach) {
        return Math.max(targetY+4,baseY+Math.min(10,reach*.23));
    }

    boolean diving() {return diving;}
    boolean descending() {return diving && !ingress;}

    boolean survey(double acrossSq,double height) {
        return !diving && !tested && acrossSq<25 && height>2;
    }

    void entrance(double dx,double dz) {
        tested=true;
        xOffset=dx;
        zOffset=dz;
        best=Double.POSITIVE_INFINITY;
    }

    /** Return false after 18 ticks without progress on the current leg of the route. */
    boolean advance(double tipX,double tipY,double tipZ,double gx,double gy,double gz,double apex) {
        x=gx+xOffset;
        z=gz+zOffset;
        double across=Math.hypot(x-tipX,z-tipZ);
        if (!diving && across<=1.75 && tipY>=Math.min(apex-1.25,gy+4)) {
            diving=true;
            best=Double.POSITIVE_INFINITY;
        }
        if (diving && !ingress && (xOffset!=0 || zOffset!=0) && tipY<=gy+1.05) {
            ingress=true;
            best=Double.POSITIVE_INFINITY;
        }
        if (ingress) {x=gx;z=gz;}
        y=diving ? gy : apex;
        double miss=Math.hypot(Math.hypot(x-tipX,z-tipZ),y-tipY);
        if (miss<best-.28) {best=miss;stalled=0;}
        else stalled++;
        // Do not skim the roof when starting with the claw still below deck.
        if (!diving && tipY<apex-2 && across>3) {
            x=tipX+(x-tipX)*3/across;
            z=tipZ+(z-tipZ)*3/across;
        }
        return stalled<RECOVER;
    }
}
