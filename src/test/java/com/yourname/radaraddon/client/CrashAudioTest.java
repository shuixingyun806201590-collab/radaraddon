package com.yourname.radaraddon.client;

import com.yourname.radaraddon.testflight.craft.FlightEffect;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrashAudioTest {
    @Test public void audibleAtMidrangeAndSilentAtBoundary(){
        for(double range:new double[]{FlightEffect.LAUNCH_RANGE,CrashAudio.FALL_RANGE,FlightEffect.IMPACT_RANGE}){
            assertEquals(1,CrashAudio.gain(0,range),0);
            assertTrue(CrashAudio.gain(.5*range,range)>.5);
            assertEquals(0,CrashAudio.gain(range,range),0);
            assertEquals(0,CrashAudio.gain(range+1,range),0);
            for(int i=1;i<=100;i++)
                assertTrue(CrashAudio.gain(i*range/100,range)<CrashAudio.gain((i-1)*range/100,range));
        }
    }

    @Test public void preservePropagationDelayAndFallPitchLimits(){
        assertEquals(20,CrashAudio.delay(340));
        assertEquals(70,CrashAudio.delay(2800));
        assertEquals(.82,CrashFallLoop.pitch(Vec3.ZERO,new Vec3(0,2,0)),1e-6);
        assertEquals(.97,CrashFallLoop.pitch(new Vec3(0,3,0),Vec3.ZERO),1e-6);
        assertEquals(1.12,CrashFallLoop.pitch(new Vec3(0,10,0),Vec3.ZERO),1e-6);
    }
}
