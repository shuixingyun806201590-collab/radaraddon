package com.yourname.radaraddon.cannon;

import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.BELLY_30;

public final class TurretLaunchTest {
    private static Vec3 ground(Vec3 p,Vec3 v) {
        for (int i=0;i<BELLY_30.lifetime();i++) {
            var next=p.add(v);
            if (next.y<=0) return p.lerp(next,p.y/(p.y-next.y));
            p=next;
            v=CannonFlight.velocity(BELLY_30,v);
        }
        throw new AssertionError("ground missed");
    }

    public static void main(String[] args) {
        double worst=0;
        int n=0;
        for (double distance:new double[]{80,86,100,150,300})
        for (double pitch:new double[]{15,30,54})
        for (double drift:new double[]{0,.09,-.38,.78})
        for (var ammo:CannonAmmo.values()) {
            if (!BELLY_30.accepts(ammo)) continue;
            Vec3 ray=BellyTurretAim.direction(32,(float)pitch);
            Vec3 lens=new Vec3(220,-distance*ray.y,300);
            Vec3 target=lens.add(ray.scale(distance));
            Vec3 muzzle=lens.add(-4,1.25,2), inherited=new Vec3(drift,drift*.05,-drift*.32);
            var bore=BellyTurretAim.sight(ray,target,null,Vec3.ZERO,muzzle,inherited,BELLY_30.speed(ammo));
            var shot=TurretLaunch.velocity(bore,inherited,ammo,0);
            double err=ground(muzzle,shot).distanceTo(target);
            if (!(err<.001)) throw new AssertionError("ground miss "+err);
            double displaced=ground(muzzle,TurretLaunch.velocity(bore,inherited,ammo,13000<<16)).distanceTo(target);
            if (!(displaced>.25)) throw new AssertionError("indicator must follow the launched round");
            worst=Math.max(worst,err);
            n++;
        }
        System.out.println("TurretLaunchTest PASS samples="+n+" slant=80/86/100/150/300 maxError="+worst);
    }
}
