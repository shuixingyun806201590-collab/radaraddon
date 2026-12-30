package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Initial state of the actual next round, in game units per tick. */
public record TurretLaunch(Vec3 muzzle, Vec3 velocity) {
    private static final AircraftCannonProfile GUN=AircraftCannonProfile.BELLY_30;

    static int dispersion(RandomSource random, int burst) {
        if (burst==0) return 0;
        double angle=random.nextDouble()*2*Math.PI;
        double radius=1e6*Math.tan(Math.toRadians(GUN.spread(burst)))*Math.sqrt(random.nextDouble());
        return (int)Math.round(Math.cos(angle)*radius)<<16 | ((int)Math.round(Math.sin(angle)*radius)&65535);
    }

    static Vec3 velocity(Vec3 axis, Vec3 inherited, CannonAmmo ammo, int dispersion) {
        if (dispersion!=0) {
            Vec3 side=axis.cross(Math.abs(axis.y)>.98 ? new Vec3(1,0,0) : new Vec3(0,1,0)).normalize();
            axis=axis.add(side.scale((dispersion>>16)*1e-6))
                    .add(side.cross(axis).scale((short)dispersion*1e-6)).normalize();
        }
        return axis.scale(GUN.speed(ammo)).add(inherited);
    }

    // The sight receives hundredths of a degree. Use that same pose for the shot without rounding servo motion.
    static TurretLaunch fromPose(Object ship, Vec3 center, float rest, BellyTurretAim pose,
                                 boolean render, CannonAmmo ammo, int spray) {
        if (!render) pose=BellyTurretAim.unpack(pose.packed());
        float heading=rest+pose.yaw();
        return from(ship,BellyTurretAim.muzzle(center,heading,pose.pitch()),
                BellyTurretAim.direction(heading,pose.pitch()),render,ammo,spray);
    }

    static TurretLaunch from(Object ship, Vec3 origin, Vec3 bore, boolean render, CannonAmmo ammo, int spray) {
        Vec3 muzzle=ship==null ? origin : VsPhysics.pointToWorld(ship,origin,render);
        Vec3 axis=ship==null ? bore : VsPhysics.directionToWorld(ship,bore,render);
        if (muzzle==null || !Double.isFinite(muzzle.lengthSqr()) || !BellyTurretAim.valid(axis)) return null;
        Vec3 v=velocity(axis.normalize(),VsPhysics.pointVelocity(ship,muzzle).scale(.05),ammo,spray);
        return BellyTurretAim.valid(v) ? new TurretLaunch(muzzle,v) : null;
    }

    public Vec3 impact(Level level, long ship, UUID pilot) {
        var space=new CannonFlight.Space() {
            Vec3 hit;
            @Override public boolean loaded(int x,int z) { return level.getChunkSource().getChunkNow(x,z)!=null; }
            @Override public boolean sweep(AutocannonShot unused, Vec3 start, Vec3 end) {
                var result=CannonContact.first(level,start,end,ship,e->CannonContact.target(e,pilot,ship,null));
                if (result.entity()==null && result.block().miss()) return false;
                hit=result.point();
                return true;
            }
        };
        return impact(space,level.getMinBuildHeight()) ? space.hit : null;
    }

    boolean impact(CannonFlight.Space space, int bottom) {
        Vec3 p=muzzle, v=velocity;
        for (int tick=0; tick<GUN.lifetime(); tick++) {
            Vec3 next=p.add(v);
            if (CannonFlight.walk(space,null,p,next)) return true;
            if (next.y<bottom) break;
            p=next;
            v=CannonFlight.velocity(GUN,v);
        }
        return false;
    }
}
