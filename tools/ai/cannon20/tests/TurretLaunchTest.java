package com.yourname.radaraddon.cannon;

import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.BELLY_30;

public final class TurretLaunchTest {
    private static final class Ground implements CannonFlight.Space {
        Vec3 hit;
        int sweeps;
        public boolean loaded(int x,int z) { return true; }
        public boolean sweep(AutocannonShot shot,Vec3 start,Vec3 end) {
            sweeps++;
            if (end.y>0) return false;
            hit=start.lerp(end,start.y/(start.y-end.y));
            return true;
        }
    }

    // The sight and the server see the same loaded ground plane and launch state.
    private static Vec3 ground(Vec3 muzzle,Vec3 velocity,CannonAmmo ammo,boolean expectHit) {
        var predicted=new Ground();
        var actual=new Ground();
        var launch=new TurretLaunch(muzzle,velocity);
        if (launch.impact(predicted,-64)!=expectHit) throw new AssertionError("unexpected sight result");
        var manager=new AutocannonBallisticsManager(null);
        var shot=manager.launch(muzzle,velocity,0,null,BELLY_30,ammo,true);
        if (shot==null) throw new AssertionError("launch rejected");
        while (manager.advance(actual,-64)!=0)
            if (shot.tickCount>=BELLY_30.lifetime()) throw new AssertionError("shot outlived sight");
        if (predicted.sweeps!=shot.tickCount || actual.sweeps!=shot.tickCount ||
                (actual.hit!=null)!=expectHit || expectHit && !actual.hit.equals(predicted.hit))
            throw new AssertionError("sight "+predicted.hit+" vs server "+actual.hit);
        return actual.hit;
    }

    private static void synchronizedPose() {
        Vec3 center=new Vec3(221,95,-300);
        for (float rest : new float[]{0,90,-90,180}) {
            var pose=new BellyTurretAim(-36.764f,15.438f,true,BellyTurretAim.MOUSE);
            var received=BellyTurretAim.unpack(pose.packed());
            if (received.equals(pose)) throw new AssertionError("unquantized fixture");
            for (int spray : new int[]{0,13000<<16 | 7000}) {
                var server=TurretLaunch.fromPose(null,center,rest,pose,false,CannonAmmo.APDS,spray);
                var sight=TurretLaunch.fromPose(null,center,rest,received,true,CannonAmmo.APDS,spray);
                if (server==null || !server.equals(sight)) throw new AssertionError("different muzzle or velocity");
            }
        }
        System.out.println("TurretLaunchTest PASS synchronized pose: 4 headings x 2 dispersion states");
    }

    public static void main(String[] args) {
        synchronizedPose();
        // A horizontal launch drops 5.056, 5.229 and 5.405 blocks by ticks 59, 60 and 61.
        Vec3 horizontal=new Vec3(BELLY_30.speed(CannonAmmo.HEI),0,0);
        ground(new Vec3(0,5.15,0),horizontal,CannonAmmo.HEI,true);
        ground(new Vec3(0,5.30,0),horizontal,CannonAmmo.HEI,false);
        double worst=0;
        int n=0;
        for (double distance:new double[]{80,86,100,150,300,600})
        for (double pitch:new double[]{15,30,54})
        for (double drift:new double[]{0,.09,-.38,.78,-12.5,12.5})
        for (var ammo:CannonAmmo.values()) {
            if (!BELLY_30.accepts(ammo)) continue;
            Vec3 ray=BellyTurretAim.direction(32,(float)pitch);
            Vec3 lens=new Vec3(220,-distance*ray.y,300);
            Vec3 target=lens.add(ray.scale(distance));
            Vec3 muzzle=lens.add(-4,1.25,2);
            Vec3 inherited=Math.abs(drift)==12.5 ? new Vec3(drift,0,0) : new Vec3(drift,drift*.05,-drift*.32);
            var bore=BellyTurretAim.sight(ray,target,null,Vec3.ZERO,muzzle,inherited,BELLY_30.speed(ammo));
            var shot=TurretLaunch.velocity(bore,inherited,ammo,0);
            double err=ground(muzzle,shot,ammo,true).distanceTo(target);
            if (!(err<.001)) throw new AssertionError("ground miss "+err);
            double displaced=ground(muzzle,TurretLaunch.velocity(bore,inherited,ammo,13000<<16),ammo,true).distanceTo(target);
            if (!(displaced>.25)) throw new AssertionError("indicator must follow the launched round");
            worst=Math.max(worst,err);
            n++;
        }
        System.out.println("TurretLaunchTest PASS sight/server matches="+(2*n+2)+" slant=80/86/100/150/300/600 maxTargetError="+worst);
    }
}
