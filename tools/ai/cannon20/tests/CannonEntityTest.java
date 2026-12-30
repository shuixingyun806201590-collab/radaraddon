package com.yourname.radaraddon.cannon;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.cannon.CannonSoundRules.*;

/** Worldless lifecycle and wire regression for the data shots that replaced shell entities. */
public final class CannonEntityTest implements CannonFlight.Space {
    private static final Vec3 MUZZLE = new Vec3(91.4,123,-183);
    private static final ResourceLocation DIMENSION = new ResourceLocation("minecraft","overworld");

    @Override public boolean loaded(int x, int z) { return false; }
    @Override public boolean sweep(AutocannonShot shot, Vec3 start, Vec3 end) {
        throw new AssertionError("unloaded column swept");
    }

    private static void check(boolean value) { if (!value) throw new AssertionError(); }

    private static void wire(AircraftCannonProfile gun, CannonAmmo ammo, Vec3 velocity) {
        // Include non-tracers and a full burst; a vanilla velocity packet would truncate these speeds.
        var list = new ArrayList<CannonTracePacket.Trace>();
        for (int i=0;i<gun.volley;i++) {
            list.add(new CannonTracePacket.Trace(101+i, MUZZLE.add(0,0,i*.0625), velocity, ammo, i==0));
        }
        var packet = new CannonTracePacket(DIMENSION,gun,list,4624871230L);
        list.clear();
        check(packet.traces().size()==gun.volley);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            CannonTracePacket.encode(packet,buf);
            var copy = CannonTracePacket.decode(buf);
            check(copy.equals(packet) && buf.readableBytes()==0);
            var launch = copy.traces().get(0);
            check(launch.muzzle().equals(MUZZLE) && launch.velocity().equals(velocity)
                    && launch.ammo()==ammo && launch.tracer());
        } finally {
            buf.release();
        }
        try {
            new CannonTracePacket(DIMENSION,gun,List.of());
            throw new AssertionError("empty volley");
        } catch (IllegalArgumentException expected) {
            // No empty network bursts.
        }
    }

    private void lifecycle(AircraftCannonProfile gun, CannonAmmo ammo, AutocannonShot shot,
                           Vec3 velocity, AutocannonBallisticsManager manager) {
        check(shot != null && !shot.isRemoved() && shot.tickCount==0);
        check(shot.position().equals(MUZZLE) && shot.previous().equals(MUZZLE));
        check(shot.getDeltaMovement().equals(velocity) && shot.ammoType()==ammo && shot.profile()==gun);
        check(shot.caliberMm()==gun.caliberMm && shot.baseDamage()==gun.direct(ammo,false));
        check(shot.armorMult()==gun.penetration(ammo) && shot.splashRadiusOuter()==gun.radius(ammo));
        check(shot.splashRadiusFull()==gun.fullRadius(ammo) && shot.armingDistance()==(ammo==CannonAmmo.VT?12:0));
        int life=switch(gun) {
            case ROTARY_20, HMG_127, HEAVY, TWIN -> 40;
            case SINGLE_20, SINGLE_30 -> 45;
            case BELLY_30, SINGLE_40, SINGLE_57, SINGLE_75 -> 60;
        };
        check(shot.maxAge()==life);
        Vec3 pos=MUZZLE;
        double drag=switch(gun) {
            case HMG_127 -> .9965;
            case SINGLE_30 -> .9988;
            case BELLY_30, SINGLE_40, SINGLE_57, SINGLE_75 -> .9992;
            default -> .998;
        };
        for (int age=1;age<=life;age++) {
            int left=manager.advance(this,-64);
            check(shot.tickCount==age && shot.previous().distanceToSqr(pos)<1e-18);
            pos=pos.add(velocity);
            check(shot.position().distanceToSqr(pos)<1e-18);
            velocity=velocity.scale(drag).add(0,-.003,0);
            if (age<life) check(left==1 && !shot.isRemoved() && shot.getDeltaMovement().distanceToSqr(velocity)<1e-18);
            else check(left==0 && shot.isRemoved());
        }
        check(manager.advance(this,-64)==0 && shot.tickCount==life);
    }

    private static void audio(AircraftCannonProfile gun) {
        for (int d=0;d<=range(gun);d++) {
            double w=0;
            for (int layer=0; layer<=FAR; layer++) {
                float factor=weight(layer,false,d);
                w+=factor*factor;
                check(weight(layer,true,d)==(layer==CAB?1:0));
            }
            check(Math.abs(w-1)<1e-6 && gain(gun,false,d)>=gain(gun,false,d+1));
        }
        check(gain(gun,false,range(gun))==0 && gain(gun,true,1)==gain(gun,true,50));
        check(gain(gun,false,Double.NaN)==0 && gain(gun,false,-1)==0);
    }

    public static void main(String[] args) {
        var space=new CannonEntityTest();
        var manager=new AutocannonBallisticsManager(null);
        int checks=0;
        for (var gun:AircraftCannonProfile.values()) {
            check(gun.penetration(CannonAmmo.HEI)==.8);
            for (var ammo:CannonAmmo.values()) {
                Vec3 velocity=new Vec3(gun.speed(ammo),0,0);
                var shot=manager.launch(MUZZLE,velocity,0,null,gun,ammo,true);
                if (!gun.accepts(ammo)) {
                    check(shot==null && manager.advance(space,-64)==0);
                    continue;
                }
                wire(gun,ammo,velocity);
                space.lifecycle(gun,ammo,shot,velocity,manager);
                checks++;
            }
            audio(gun);
        }
        check(checks==43);
        var gun=AircraftCannonProfile.ROTARY_20;
        var ammo=CannonAmmo.APDS;
        var inherited=new Vec3(gun.speed(ammo)+250./20,0,0);
        check(inherited.x==65);
        wire(gun,ammo,inherited);
        space.lifecycle(gun,ammo,manager.launch(MUZZLE,inherited,0,null,gun,ammo,true),inherited,manager);
        System.out.println("PASS server launch and trace packet 52.5 + 12.5 = 65 blocks/tick, 40 steps");
        check(cabin(1,1,true) && !cabin(1,1,false) && !cabin(1,2,true) && !cabin(0,0,true));
        System.out.println("CannonEntityTest PASS payloads="+checks+
                " trace roundtrip, muzzle, per-tick trajectory, maxAge=40/45/60, removal, cabin, distance crossfades");
    }
}
