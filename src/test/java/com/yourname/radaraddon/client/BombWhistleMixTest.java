package com.yourname.radaraddon.client;

import com.yourname.radaraddon.bread.BombWhistleTier;
import org.junit.Test;

import static com.yourname.radaraddon.client.BombWhistleMix.*;
import static org.junit.Assert.*;

public class BombWhistleMixTest {
    @Test public void descentRequiresTimeAndVerticalSpeed() {
        for (int age=0;age<=14;age++) assertEquals(0,sampleApproach(age,15),0);
        for (double down : new double[]{-20,0,.3,.75,Double.NaN})
            assertEquals(0,sampleApproach(100,down),0);
        assertEquals(.5,sampleApproach(17,2.2),1e-8);
        assertEquals(.25,sampleApproach(17,1.475),1e-8);
        assertEquals(1,sampleApproach(20,2.2),1e-8);
        double last=0;
        for (int i=0;i<=100;i++) {
            double gain=sampleApproach(20,i*.04);
            assertTrue(gain>=last && gain<=1);
            last=gain;
        }
    }

    @Test public void onlyTheMovingSourceContributes() {
        for (var tier : BombWhistleTier.values()) {
            assertEquals(tier.gain,volume(tier,20,2.2,1,false),1e-7);
            assertEquals(0,volume(tier,100,5,tier.range,false),0);
            assertEquals(0,volume(tier,100,5,240,true),0);
            double outside=volume(tier,100,3,120,false);
            assertEquals(outside*.15,volume(tier,100,3,120,true),1e-8);
            for (int tick=0;tick<12;tick++) assertEquals(0,volume(tier,tick,4,2,false),0);
            double last=0;
            for (int tick=0;tick<=240;tick++) {
                double gain=volume(tier,tick,Math.min(3,tick/40.),tier.range*(1-tick/240.),false);
                assertTrue(gain>=last && gain<=tier.gain);
                last=gain;
            }
        }
    }
}
