package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.rcws.RcwsAimFrame;
import com.yourname.radaraddon.rcws.RcwsAimSolver;
import com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d;
import java.util.function.Function;
import net.minecraft.world.phys.Vec3;

/** Relative yaw is positive to starboard. Positive pitch depresses the bore. */
public record BellyTurretAim(float yaw, float pitch, boolean ready, int mode) {
    public static final int MOUSE=0, AREA=1, PT=2;
    public static final BellyTurretAim PARKED = new BellyTurretAim(0, 0, true, MOUSE);
    public static final double REACH = 650;
    static final double MUZZLE = 34.0/16;
    private static final double TOLERANCE = Math.cos(Math.toRadians(3.5));
    private static final double SETTLED = Math.cos(Math.toRadians(.001));

    public static Vec3 input(int mode, Vec3 assisted, Vec3 manual) {
        return mode == 1 ? assisted : mode == 2 ? manual : null;
    }

    public static boolean valid(Vec3 v) {
        return v != null && Double.isFinite(v.lengthSqr()) && v.lengthSqr()>1e-12;
    }

    public static Vec3 direction(float yaw, float pitch) {
        Vec3d dir = RcwsAimSolver.look(yaw,pitch);
        return new Vec3(dir.x(),dir.y(),dir.z());
    }

    /** The trunnion sits .2 pixels behind the centre of the rotating table. */
    static Vec3 pivot(float heading) {
        return new Vec3(0,-2.8/16,0).add(direction(heading,0).scale(-.2/16));
    }

    static Vec3 muzzle(Vec3 mount, float heading, float pitch) {
        return mount.add(pivot(heading)).add(direction(heading,pitch).scale(MUZZLE));
    }

    public static Vec3 sight(Vec3 mouse, Vec3 ranged, Vec3 lock, Vec3 velocity, Vec3 muzzle,
                             Vec3 inherited, double speed) {
        Vec3 target = lock != null ? lock : ranged;
        if (target == null) return mouse;
        Vec3 r = target.subtract(muzzle);
        if (!valid(r) || r.lengthSqr()>REACH*REACH || !(speed>0)) return null;
        Vec3 v = lock == null ? Vec3.ZERO : velocity;
        // Per step the projectile moves first, then loses speed and drops. Inherited
        // velocity decays with it. Target motion instead follows elapsed time.
        var gun = AircraftCannonProfile.BELLY_30;
        double drag=CannonFlight.drag(gun), scale=1, sum=0, drop=0;
        for (int tick=0; tick<gun.lifetime(); tick++) {
            double s=sum+scale, h=drop+CannonFlight.GRAVITY*sum;
            double x=r.x+v.x*(tick+1)-inherited.x*s;
            double y=r.y+v.y*(tick+1)-inherited.y*s+h;
            double z=r.z+v.z*(tick+1)-inherited.z*s;
            if (x*x+y*y+z*z<=speed*speed*s*s) {
                // Intersect inside this tick, exactly like the swept segment.
                double lo=0, hi=1;
                for (int i=0;i<20;i++) {
                    double f=(lo+hi)*.5, t=tick+f, d=sum+scale*f;
                    x=r.x+v.x*t-inherited.x*d;
                    y=r.y+v.y*t-inherited.y*d+drop+(h-drop)*f;
                    z=r.z+v.z*t-inherited.z*d;
                    if (x*x+y*y+z*z>speed*speed*d*d) lo=f;
                    else hi=f;
                }
                return new Vec3(x,y,z).normalize();
            }
            sum=s;
            scale*=drag;
            drop=h;
        }
        return null;
    }

    public BellyTurretAim follow(Vec3 world, RcwsAimFrame frame, float restYaw, int kind) {
        if (!valid(world)) return new BellyTurretAim(yaw,pitch,false,MOUSE);
        float[] angles = RcwsAimSolver.mount(new Vec3d(world.x,world.y,world.z),frame,restYaw+yaw,
                -90,90,-restYaw,0);
        return angles == null ? new BellyTurretAim(yaw,pitch,false,MOUSE) : step(angles[0],angles[1],kind);
    }

    /** Re-evaluate the requested world direction at the candidate muzzle, including
     * its own point velocity. Every correction starts at this tick's original pose. */
    BellyTurretAim converge(RcwsAimFrame frame, float restYaw, int kind, Function<BellyTurretAim,Vec3> at) {
        BellyTurretAim candidate=follow(at.apply(this),frame,restYaw,kind);
        for (int i=0; i<3 && candidate.ready; i++) {
            Vec3 target=at.apply(candidate);
            if (!valid(target)) break;
            Vec3d axis=frame.dirToWorld(RcwsAimSolver.look(restYaw+candidate.yaw,candidate.pitch));
            if (axis==null || !(axis.lengthSqr()>1e-12)) break;
            Vec3 bore=new Vec3(axis.x(),axis.y(),axis.z()).normalize();
            if (bore.dot(target.normalize())>=SETTLED) return candidate;
            if (i<2) candidate=follow(target,frame,restYaw,kind);
        }
        return new BellyTurretAim(candidate.yaw,candidate.pitch,false,kind);
    }

    public BellyTurretAim step(float wantYaw, float wantPitch, int kind) {
        if (!Float.isFinite(wantYaw) || !Float.isFinite(wantPitch)) return new BellyTurretAim(yaw,pitch,false,MOUSE);
        float y = Math.max(-110,Math.min(110,wantYaw));
        float p = Math.max(-11,Math.min(60,wantPitch));
        // Do not take a wrap-around shortcut across the rear stop.
        float nextY = yaw + Math.max(-6,Math.min(6,y-yaw));
        float nextP = pitch + Math.max(-4.5f,Math.min(4.5f,p-pitch));
        boolean aligned = y==wantYaw && p==wantPitch &&
                direction(nextY,nextP).dot(direction(wantYaw,wantPitch)) >= TOLERANCE;
        return new BellyTurretAim(nextY,nextP,aligned,kind);
    }

    public int packed() {
        return Math.round((yaw+110)*100) | (Math.round((pitch+11)*100)<<15)
                | (ready ? 1<<28 : 0) | (mode<<29);
    }
    public static BellyTurretAim unpack(int code) {
        int mode = code>>>29;
        return new BellyTurretAim(Math.min(110,(code&32767)*.01f-110),Math.min(60,((code>>>15)&8191)*.01f-11),
                (code & (1<<28))!=0, mode<=PT ? mode : MOUSE);
    }
}
