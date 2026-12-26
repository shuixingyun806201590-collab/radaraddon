package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d;

/** Built-frame limits of a fixed HMG. The final firing gate uses the actual, unclamped lead. */
final class StalkerGunAim {
    private StalkerGunAim() {}

    static boolean possible(double x,double y,double z,double forward) {
        // Cheap broad phase only. Allow for a moving hull, lead and the offset muzzle.
        double flat=x*x+z*z;
        return flat+y*y>1 && forward>0 && forward*forward>.05*flat
                && y*y<(y<0 ? .4 : 2.5)*flat;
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
