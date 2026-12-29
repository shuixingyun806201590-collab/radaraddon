package com.yourname.radaraddon.cannon;

import net.minecraft.world.phys.Vec3;

/** One integration per game tick. Both ends of a crossed column are tested at the actual border. */
public final class CannonFlight {
    private CannonFlight() {}

    static final double GRAVITY = .003;

    static double drag(AircraftCannonProfile gun) {
        return gun.sliding() ? .9992 : gun == AircraftCannonProfile.SINGLE_30 ? .9988 : .998;
    }

    public static Vec3 velocity(AircraftCannonProfile gun, Vec3 velocity) {
        return velocity.scale(drag(gun)).add(0, -GRAVITY, 0);
    }

    interface Space {
        boolean loaded(int chunkX, int chunkZ);
        boolean sweep(AutocannonShot shot, Vec3 start, Vec3 end);
    }

    /** No objects are allocated for empty columns. Skip only the missing part of a mixed segment. */
    static boolean walk(Space space, AutocannonShot shot, Vec3 from, Vec3 to) {
        int x=(int)Math.floor(from.x/16), z=(int)Math.floor(from.z/16);
        int endX=(int)Math.floor(to.x/16), endZ=(int)Math.floor(to.z/16);
        if (x==endX && z==endZ) return space.loaded(x,z) && space.sweep(shot,from,to);
        int sx=Integer.compare(endX,x), sz=Integer.compare(endZ,z);
        double dx=to.x-from.x, dz=to.z-from.z;
        double tx=sx==0 ? Double.POSITIVE_INFINITY : ((x+(sx>0 ? 1 : 0))*16.-from.x)/dx;
        double tz=sz==0 ? Double.POSITIVE_INFINITY : ((z+(sz>0 ? 1 : 0))*16.-from.z)/dz;
        double begin=0, run=-1;
        while (true) {
            boolean loaded=space.loaded(x,z);
            if (loaded && run<0) run=begin;
            double end=Math.min(1,Math.min(tx,tz));
            if (run>=0 && (!loaded || end>=1)) {
                double until=loaded ? end : begin;
                if (until>run && space.sweep(shot,run==0 ? from : from.lerp(to,run),
                        until==1 ? to : from.lerp(to,until))) return true;
                run=-1;
            }
            if (end>=1) return false;
            if (tx<=end) { x+=sx; tx+=16/Math.abs(dx); }
            if (tz<=end) { z+=sz; tz+=16/Math.abs(dz); }
            begin=end;
        }
    }
}
