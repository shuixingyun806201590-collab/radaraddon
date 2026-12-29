package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.sfx.hit.*;
import static com.yourname.radaraddon.cannon.CannonAmmo.*;
import static com.yourname.radaraddon.cannon.CannonImpact.*;
import static com.yourname.radaraddon.cannon.seat.CannonAudioPacket.*;
import static com.yourname.radaraddon.sfx.hit.HitSfxMaterial.*;
import static com.yourname.radaraddon.sfx.hit.HitSfxKind.*;
import java.util.Set;
import java.util.TreeSet;

public class CannonImpactTest {
    private static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        Set<String> routes = new TreeSet<>();
        for (var gun: AircraftCannonProfile.values()) {
            int mm=gun.caliberMm;
            var c=caliber(mm);
            for (var ammo: new CannonAmmo[]{APDS,API}) {
                for (boolean arm : new boolean[]{true,false}) for (boolean prox : new boolean[]{true,false})
                    check(burst(ammo,arm,prox)==Burst.NONE);
                check(contact(ammo,STEEL,false,.15)==RICOCHET);
                check(contact(ammo,STEEL,false,1)==NONPEN);
                check(contact(ammo,STEEL,true,1)==PENETRATE);
                for (var material : HitSfxMaterial.values()) {
                    if (material!=STEEL) check(contact(ammo,material,false,.1)==SURFACE);
                    for (var k : HitSfxKind.values()) {
                        if ((k==SURFACE)==(material==STEEL)) continue;
                        int cue=cue(k,material);
                        check(kind(cue)==k);
                        for(var layer : new HitSfxLayer[]{HitSfxLayer.NEAR,HitSfxLayer.MID,HitSfxLayer.FAR}) {
                            String name=event(cue,mm,layer);
                            check(name.equals(HitSfxRules.eventName(k,c,material,layer)));
                            check(!name.contains("blast") && !name.contains("explode"));
                            routes.add(name);
                        }
                    }
                }
                check(HitSfxRules.flybyKind(gun.speed(ammo))==FLYBY_SUPER);
            }
            check(contact(APHE,STEEL,true,1)==PENETRATE && burst(APHE,false,false)==Burst.NONE);
            check(burst(APHE,true,false)==Burst.INTERNAL && burst(HEI,false,false)==Burst.CONTACT);
            if(gun.accepts(VT)) check(burst(VT,false,true)==Burst.AIR);
        }
        check(routes.size()==81);
        System.out.println("CannonImpactTest PASS APDS/API blast=NONE, steel penetrate/nonpen/ricochet, wood/earth/concrete/water, flyby_super, 81 routes; APHE contact -> delayed INTERNAL; VT AIR");
    }
}
