package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.cannon.CannonAmmo;
import com.yourname.radaraddon.radionet.AirSupportCatalog;
import com.yourname.radaraddon.radionet.AirdropCatalog;
import org.junit.Test;
import static org.junit.Assert.*;

public class EventRepairTest {
    @Test public void intactSkinStillTakesDamage() {
        burst(AircraftCannonProfile.SINGLE_20,9,17,28,CannonAmmo.HEI);
        burst(AircraftCannonProfile.ROTARY_20,11,22,36,CannonAmmo.API);
        burst(AircraftCannonProfile.SINGLE_20,10,19,31,CannonAmmo.HEI,CannonAmmo.API);
        burst(AircraftCannonProfile.SINGLE_30,4,8,13,CannonAmmo.HEI);
        burst(AircraftCannonProfile.HEAVY,5,10,17,CannonAmmo.APDS);
        burst(AircraftCannonProfile.BELLY_30,5,9,15,CannonAmmo.HEI,CannonAmmo.API);
    }

    private static void burst(AircraftCannonProfile profile,int light,int heavy,int killed,CannonAmmo... belt) {
        var h=new AirframeHealth();
        for(int i=1;i<=killed;i++){
            h.cannonHit(i,profile.airframeDamage(belt[(i-1)%belt.length]));
            h.sample(i,12000,false);
            assertEquals(i>=light && i<heavy,h.light());
            assertEquals(i>=heavy && i<killed,h.heavy());
            assertEquals(i==killed,h.destroyed());
            if(i<heavy)assertEquals(1,h.thrustScale(),0);
            else if(i<killed)assertTrue(h.thrustScale()>=.55 && h.thrustScale()<=.75);
        }
    }

    @Test public void nativeTransportsReachBothSmokeStagesBeforeLoss() {
        String lift=AirSupportCatalog.model(AirSupportCatalog.SHUTTLE);
        for(String key:new String[]{AirdropCatalog.BLUEPRINT,lift,lift+"-2",AirSupportCatalog.BLUEPRINTS.get(AirSupportCatalog.SHUTTLE)}){
            double scale=AiAirframes.cannonScale(key);
            assertEquals(.5,scale,0);
            assertEquals(scale,AiAirframes.cannonScale("default:"+key),0);
            var h=new AirframeHealth();
            double amount=AircraftCannonProfile.TWIN.airframeDamage(CannonAmmo.HEI)*scale;
            for(int i=1;i<=26;i++){
                h.cannonHit(i,amount);
                assertEquals(i>=8 && i<16,h.light());
                assertEquals(i>=16 && i<26,h.heavy());
                assertEquals(i==26,h.destroyed());
            }
        }
        assertEquals(1,AiAirframes.cannonScale(""),0);
        assertEquals(1,AiAirframes.cannonScale(lift+"-escort"),0);
        assertEquals(1,AiAirframes.cannonScale("other:"+lift),0);
    }

    @Test public void burstBanksOnlyTheLargestEstimate() {
        var h=new AirframeHealth();
        h.restore(1000);
        h.cannonHit(1,.30);
        h.damage(1,false,5);
        h.damage(1,true,.09);
        h.sample(2,910,false);
        assertTrue(h.light());
        assertEquals(.70,h.hp(),1e-9);
        h.damage(9,false,1);
        h.cannonHit(9,.01);
        assertEquals(.66,h.hp(),1e-9);
        h.cannonHit(10,.29);
        assertTrue(h.heavy());
        h.restore(1000);
        assertEquals(1,h.hp(),0);
        assertFalse(h.light());
    }

    @Test public void serviceResetsBothActualAndSimulatedLoss() {
        var d=new DistressWindow();
        d.sample(10,1000);
        d.damage(11,.56);
        assertTrue(d.sample(11,400));
        d.clear();
        assertFalse(d.recent(11));
        d.damage(12,.01);
        assertFalse(d.sample(12,400));
        d.damage(13,.55);
        assertTrue(d.sample(13,400));
    }
}
