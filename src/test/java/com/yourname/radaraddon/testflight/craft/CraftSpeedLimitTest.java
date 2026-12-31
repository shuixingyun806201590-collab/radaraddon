package com.yourname.radaraddon.testflight.craft;

import net.minecraft.nbt.CompoundTag;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class CraftSpeedLimitTest {
    @After public void stopServer() { CraftSpeedLimit.stop(); }

    @Test public void defaultsAndBounds() {
        assertEquals(1000, CraftSpeedLimit.maxSpeed(), 0);
        assertEquals(10, CraftSpeedLimit.clamp(-1), 0);
        assertEquals(1000, CraftSpeedLimit.clamp(1500), 0);
        assertEquals(1000, CraftSpeedLimit.clamp(Double.NaN), 0);
        assertEquals("120.25", CraftSpeedLimit.format(120.25));
    }

    @Test public void savesAreIsolatedAndResetPersists() {
        var data = CraftSpeedLimit.read(new CompoundTag());
        assertEquals(1000, data.save(new CompoundTag()).getDouble("maxSpeed"), 0);
        data.publish(120.25);
        assertTrue(data.isDirty());
        assertEquals(120.25, CraftSpeedLimit.maxSpeed(), 0);
        var tag = data.save(new CompoundTag());
        CraftSpeedLimit.stop();
        assertEquals(1000, CraftSpeedLimit.maxSpeed(), 0);
        var reloaded = CraftSpeedLimit.read(tag);
        assertEquals(120.25, reloaded.save(new CompoundTag()).getDouble("maxSpeed"), 0);
        reloaded.publish(CraftSpeedLimit.DEFAULT_MAX_SPEED);
        assertEquals(1000, reloaded.save(new CompoundTag()).getDouble("maxSpeed"), 0);
    }

    @Test public void liveTargetsOnlySyncWhenLowered() {
        double[] target = {200, 120, 60, -4};
        int[] sync = new int[target.length];
        for (double cap : new double[]{120,120,1000}) {
            for (int i=0; i<target.length; i++) {
                int slot = i;
                CraftSpeedLimit.lowerTarget(target[i],cap,v -> {
                    target[slot]=v;
                    sync[slot]++;
                });
            }
            assertArrayEquals(new double[]{120,120,60,-4},target,0);
            assertArrayEquals(new int[]{1,0,0,0},sync);
        }
    }

    @Test public void throttleTapersAndBothModesBrakeEvenWithoutAssist() {
        assertEquals(.8, FlightLaw.limitedThrottle(.8,118,120), 0);
        assertEquals(.4, FlightLaw.limitedThrottle(.8,119,120), 0);
        assertEquals(0, FlightLaw.limitedThrottle(1,120,120), 0);
        for (boolean auto : new boolean[]{true,false}) {
            double output=FlightLaw.limitedThrottle(1,130,120);
            assertEquals(0,output,0);
            assertEquals(0,FlightLaw.speedBrake(auto,false,120,120,121,0,0),0);
            assertTrue(FlightLaw.speedBrake(auto,false,120,120,130,output,0)>0);
            assertEquals(FlightLaw.brake(120,130,0,1),
                    FlightLaw.speedBrake(auto,true,120,120,130,output,1),0);
        }
        assertTrue(FlightLaw.speedBrake(true,true,60,120,70,0,1)>0);
        assertEquals(0,FlightLaw.speedBrake(false,true,60,120,70,0,1),0);
    }

    @Test public void rotorLimitsAccelerationAlongTravelOnly() {
        assertEquals(0, RotorLaw.speedDrag(0,8,10), 0);
        assertEquals(0, RotorLaw.speedDrag(10,-4,10), 0);
        assertEquals(4, RotorLaw.speedDrag(9,8,10)*9, 1e-9);
        assertEquals(8, RotorLaw.speedDrag(10,8,10)*10, 1e-9);
        assertTrue(RotorLaw.speedDrag(15,8,10)*15>8);
    }
}
