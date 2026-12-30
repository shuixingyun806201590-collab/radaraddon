package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.sfx.hit.HitSfxLayer;
import com.yourname.radaraddon.tank.TankAmmoKind;
import java.util.HashSet;
import java.util.Locale;

import static com.yourname.radaraddon.cannon.seat.CannonAudioPacket.*;

public final class BlastProfileTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        int[] mm = {12,20,30,40,57,75,105,120,125};
        int[] ranges = {80,200,320,380,460,560,720,810,900};
        var names = new HashSet<String>();
        for (int i=0; i<mm.length; i++) {
            var p=BlastProfile.of(mm[i]);
            check(names.add(p.event) && p.event.equals("cannon_mix.blast."+(i==0 ? 127 : mm[i])), "bank "+p);
            check(p.reach==ranges[i] && p.volume(0)>p.volume(p.reach*.5)
                    && p.volume(p.reach*.5)>p.volume(p.reach*.9) && p.volume(p.reach*.9)>0
                    && p.volume(p.reach)==0 && p.volume(Double.NaN)==0, "hearing "+p);
            check(p.pulse(0)==p.shake && p.pulse(p.range)==0 && p.shakeTicks<=10,"pulse "+p);
            if (i>0) {
                var last=BlastProfile.of(mm[i-1]);
                check(p.radius>last.radius && p.smokeDiameter>last.smokeDiameter && p.smokeTicks>last.smokeTicks
                        && p.sparks>last.sparks && p.speed>last.speed && p.pulse(0)>last.pulse(0)
                        && p.volume(0)>last.volume(0) && p.volume(70)>last.volume(70),"scale "+p);
            }
            if (mm[i]>=105) check(p.radius>=3.5 && p.radius*2>=5 && p.radius*2<=9 && p.smokeTicks>=60
                    && p.volume(500)>0,"heavy "+p);
            else check(CannonImpact.event(BLAST,mm[i],HitSfxLayer.NEAR).equals(p.event),"audio "+p);
            System.out.printf(Locale.ROOT,"%s R=%.2f smokeD=%.2f life=%d sparks=%d shake=%.2f gain=%.2f reach=%d%n",
                    p.event,p.radius,p.smokeDiameter,p.smokeTicks,p.sparks,p.shake,p.gain,p.reach);
        }
        for (var gun : AircraftCannonProfile.values()) {
            var fx=CannonVisuals.of(gun);
            var p=BlastProfile.of(gun.caliberMm);
            check(fx.burstFlash(CannonAmmo.HEI)==p.radius && fx.burstSmoke(CannonAmmo.HEI)*2==p.smokeDiameter
                    && fx.fragmentSpeed(CannonAmmo.HEI)==p.speed,"visual "+gun);
            for (var ammo : new CannonAmmo[]{CannonAmmo.API,CannonAmmo.APDS})
                check(CannonImpact.burst(ammo,true,true)==CannonImpact.Burst.NONE
                        && fx.burstFlash(ammo)==0 && fx.burstSmoke(ammo)==0,"kinetic "+gun);
        }
        var light=BlastProfile.LIGHT;
        check(light.radius>=.35 && light.radius<=.5 && light.flashTicks>=2 && light.flashTicks<=3
                && light.sparks-2>=6 && light.sparks+2<=10 && light.smokeDiameter<=.8 && light.shake==0,"light");
        check(CannonImpact.event(IGNITE,12,HitSfxLayer.NEAR).equals("cannon_mix.kinetic.127"),"incendiary");
        for (int n=20; n<=25; n++) {
            var p=BlastProfile.of(n);
            check(p.radius>=.9 && p.radius<=1.3 && p.smokeDiameter>=1.4 && p.smokeDiameter<=1.8,"compact "+n);
        }
        check(BlastProfile.MEDIUM.radius>=1.6 && BlastProfile.MEDIUM.radius<=2.2
                && BlastProfile.MEDIUM.smokeDiameter>=2.2 && BlastProfile.MEDIUM.smokeDiameter<=3,"medium");
        for (var kind:TankAmmoKind.values()) {
            boolean explosive=kind!=TankAmmoKind.APFSDS;
            check(kind.explosionFlash()==explosive && kind.explosionSfx()==explosive,"tank "+kind);
        }
        System.out.println("BlastProfileTest PASS 9 banks, 10 airborne models, 4 ground payloads, no kinetic blast");
    }
}
