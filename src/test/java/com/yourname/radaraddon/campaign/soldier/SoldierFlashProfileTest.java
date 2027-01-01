package com.yourname.radaraddon.campaign.soldier;

import org.junit.Test;

import static org.junit.Assert.*;

public class SoldierFlashProfileTest {
    @Test public void directExposureAndFalloff() {
        assertEquals(1f, SoldierFlashProfile.intensity(0, 1), 0);
        float previous = SoldierFlashProfile.intensity(12, 1);
        assertEquals(1f, previous, 0);
        assertEquals(80, SoldierFlashProfile.stunTicks(previous));
        assertEquals(.5829904f, SoldierFlashProfile.intensity(20,1),1e-6f);
        assertEquals(.03429355f, SoldierFlashProfile.intensity(28,1),1e-6f);
        assertEquals(47, SoldierFlashProfile.stunTicks(SoldierFlashProfile.intensity(20,1)));
        assertEquals(3, SoldierFlashProfile.stunTicks(SoldierFlashProfile.intensity(28,1)));
        for (int distance = 13; distance < 30; distance++) {
            float strength = SoldierFlashProfile.intensity(distance, 1);
            assertTrue(strength > 0 && strength < previous);
            assertTrue(SoldierFlashProfile.stunTicks(strength) > 0);
            assertTrue(SoldierFlashProfile.stunTicks(strength) < SoldierFlashProfile.stunTicks(previous));
            previous = strength;
        }
        assertEquals(0, SoldierFlashProfile.intensity(30, 1), 0);
        assertEquals(0, SoldierFlashProfile.intensity(31, 1), 0);
        assertEquals(0, SoldierFlashProfile.stunTicks(0));
        assertEquals(0, SoldierFlashProfile.slowTicks(0));
    }

    @Test public void turningAwayStillGivesAWeakBriefEffect() {
        float back = SoldierFlashProfile.intensity(3, -1);
        float side = SoldierFlashProfile.intensity(3, 0);
        float direct = SoldierFlashProfile.intensity(3, 1);
        assertEquals(.18f, back, 1e-6f);
        assertTrue(back < side && side < direct);
        assertTrue(SoldierFlashProfile.slowTicks(back) > 0);
        assertTrue(SoldierFlashProfile.slowTicks(back) < SoldierFlashProfile.slowTicks(direct));
        assertEquals(.18f*SoldierFlashProfile.intensity(20,1), SoldierFlashProfile.intensity(20,-1),1e-6f);
        assertTrue(SoldierFlashProfile.intensity(28, -1) > 0);
        assertEquals(0, SoldierFlashProfile.intensity(Double.NaN, 1), 0);
        assertEquals(0, SoldierFlashProfile.intensity(2, Double.NaN), 0);
    }

    @Test public void partialSmokeDimsTheViewBeforeTheOpaqueCutoff() {
        var smoke = new com.yourname.radaraddon.eo.OpticalSmokeVolume(
                new java.util.UUID(0, 1), net.minecraft.world.phys.Vec3.ZERO, 6, 0, 200, false);
        double thin = Math.exp(-smoke.opticalDepth(new net.minecraft.world.phys.Vec3(-1.5, 0, 0),
                new net.minecraft.world.phys.Vec3(1.5, 0, 0), com.yourname.radaraddon.eo.OpticalChannel.TV, 60));
        assertFalse(SquadSmoke.blocked(thin));
        assertTrue(thin > .2 && thin < .3);
        assertTrue(SquadSmoke.blocked(thin * thin));
    }

    @Test public void interruptedThrowCannotReleaseOrLoseInventory() {
        SoldierGrenadeState action = new SoldierGrenadeState();
        assertTrue(action.provision(true));
        assertTrue(action.begin(100));
        action.cancel(101);
        assertFalse(action.active());
        assertFalse(action.commitRelease(100 + SoldierGrenadePose.RELEASE));
        assertEquals(SoldierGrenadeState.LOADOUT, action.ammo());
        assertTrue(action.ready(101 + SoldierFlashProfile.stunTicks(1)));
    }
}
