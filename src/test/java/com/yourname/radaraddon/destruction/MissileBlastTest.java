package com.yourname.radaraddon.destruction;

import org.junit.Test;
import static org.junit.Assert.*;

import com.yourname.radaraddon.munitions.MissileBlast;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

public class MissileBlastTest {
    @Test public void directAndCloseHitsUseHullNotShipCentre() {
        AABB wing = new AABB(10, 10, 10, 90, 14, 18);
        for (double power : new double[]{2, 2.5, 6, 8, 16, 18, 40}) {
            assertEquals(1, MissileBlast.hullDamage(power, wing, new Vec3(11, 12, 13)), 0);
            assertEquals(1, MissileBlast.hullDamage(power, wing, new Vec3(9, 9, 9)), 0);
        }
        assertEquals(0, MissileBlast.hullDamage(2.5, wing, new Vec3(2.5, 12, 13)), 0);
    }

    @Test public void largerWarheadsReachFurtherAndFragmentsFade() {
        assertTrue(MissileBlast.damage(8, 5) > MissileBlast.damage(2.5, 5));
        assertTrue(MissileBlast.damage(8, 5) > MissileBlast.damage(8, 7));
        for (double p : new double[]{2, 2.5, 8, 16, 22, 40}) {
            double old = 1;
            for (int i = 1; i <= 400; i++) {
                double value = MissileBlast.damage(p, i / 10.0);
                assertTrue(value >= 0 && value <= old);
                old = value;
            }
            assertEquals(0, old, 0);
        }
        assertEquals(0, MissileBlast.damage(Double.NaN, 0), 0);
        assertEquals(0, MissileBlast.damage(8, Double.NaN), 0);
    }

    private static DestructionJob shot() {
        return new DestructionJob(new DestructionRequest(UUID.randomUUID(), UUID.randomUUID(), null, 1,
                Vec3.ZERO, Vec3.ZERO, WarheadDestructionProfile.he(8)), 10);
    }

    @Test public void receiptIsPerRoundAndTargetAndSurvivesBothSaveFormats() {
        DestructionJob shot = shot();
        assertTrue(shot.recordMissileHit(41));
        assertFalse(shot.recordMissileHit(41));
        assertTrue(shot.recordMissileHit(42));
        assertTrue(shot().recordMissileHit(41));
        for (int ray : new int[]{0, 1}) {
            shot.ray = ray;
            DestructionJob resumed = DestructionJob.load(shot.save(), null);
            assertTrue(resumed.airframeSettled(41));
            assertTrue(resumed.airframeSettled(42));
            assertFalse(resumed.airframeSettled(43));
        }
    }
}
