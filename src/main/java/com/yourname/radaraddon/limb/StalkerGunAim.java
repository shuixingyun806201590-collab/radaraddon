package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d;

/** Built-frame limits of a fixed HMG. The final firing gate uses the actual, unclamped lead. */
final class StalkerGunAim {
    static final int RANGE=200;
    // Shared broad phase includes the offset between the hull origin and each mount.
    static final int SEARCH=RANGE+16;
    // An 8 block/tick CBC round takes ~29 ticks to cover 200 blocks with drag.
    static final int FLIGHT_TICKS=40;
    static final int MAX_PATH=RANGE+64; // moving-target lead, not extra acquisition range
    private static final double DOWN_LIMIT_SQ=Math.pow(Math.tan(Math.toRadians(BreadHmgRules.PITCH_DOWN)),2);
    private static final double YAW_LIMIT_SQ=Math.pow(Math.cos(Math.toRadians(BreadHmgRules.YAW_MAX)),2);
    private StalkerGunAim() {}

    static boolean clearOfBelly(double x,double z) {
        return x*x+z*z>=36;
    }

    static boolean inRange(double x,double z,double distanceSq,double rangeSq) {
        return clearOfBelly(x,z) && distanceSq>0 && distanceSq<=rangeSq && rangeSq<=RANGE*RANGE;
    }

    static boolean needsDepression(double yaw,double pitch) {
        return Math.abs(yaw)<=BreadHmgRules.YAW_MAX && pitch < -BreadHmgRules.PITCH_DOWN;
    }

    static boolean belowArc(double flatSq,double y,double forward) {
        return forward>0 && y<0 && y*y>DOWN_LIMIT_SQ*flatSq && forward*forward+1.e-10>=YAW_LIMIT_SQ*flatSq;
    }

    static boolean possible(double x,double y,double z,double forward) {
        // Cheap broad phase only. Allow for a moving hull, lead and the offset muzzle.
        double flat=x*x+z*z;
        return flat+y*y>1 && forward>0 && forward*forward>.05*flat
                && y*y<(y<0 ? .9 : 2.5)*flat;
    }

    static boolean inside(double yaw,double pitch) {
        return Math.abs(yaw)<=BreadHmgRules.YAW_MAX && pitch>=-BreadHmgRules.PITCH_DOWN
                && pitch<=BreadHmgRules.PITCH_UP;
    }

    /** Correct at the pivot. Applying the full muzzle error to the pivot oscillates at short range. */
    static Vec3d correct(Vec3d axis,Vec3d desired,double flight,double arm) {
        return axis.scale(Math.max(0,arm)).add(desired.scale(flight)).normalize();
    }

    /** Fraction of the line from gun-cell centre to muzzle just outside the gun's own voxel. */
    static double exit(float facing,double yaw,double pitch) {
        double[] m=BreadHmgRules.muzzleBuilt(0,facing,yaw,pitch);
        double extent=Math.max(Math.abs(m[0]),Math.max(Math.abs(m[1]-.5),Math.abs(m[2])));
        return .501/extent;
    }
}
