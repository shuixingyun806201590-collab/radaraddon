package com.yourname.radaraddon.tank.client;

import static org.junit.Assert.*;
import static com.yourname.radaraddon.tank.client.TankPlume.*;
import com.yourname.radaraddon.tank.TankGunSpec;
import org.junit.Test;

public class TankPlumeTest {
    @Test public void forwardOnlyAndShortLived() {
        for(int bore:new int[]{105,120,125}) {
            double r=TankGunSpec.of(bore).fireballDiameter()*.5;
            for(int i=0;i<=360;i++) {
                double t=Math.toRadians(i);
                double start=bellCenter(r)-bellHalfWidth(r,Math.abs(Math.cos(t)))*Math.abs(Math.sin(t));
                assertTrue(start>=-1e-8);
            }
            assertTrue(glintLength(bore)>=1.8 && glintLength(bore)<=3.2);
        }
        assertTrue(FLASH_TICKS>=2 && FLASH_TICKS<=3 && JET_TICKS>=1 && JET_TICKS<=2);
        assertTrue(SMOKE_TICKS>=25 && SMOKE_TICKS<=45);
    }

    @Test public void transparentEdgesAndNoWhiteHotClipping() {
        for(int tile=0;tile<METAL;tile++) {
            int lit=0,dark=0,orange=0;
            for(int x=0;x<SIDE;x++) for(int y=0;y<SIDE;y++) {
                int c=argb(tile,x/(SIDE-1.),y/(SIDE-1.));
                if(x==0 || y==0 || x==SIDE-1 || y==SIDE-1) assertEquals(0,c>>>24);
                if((c>>>24)<90) continue;
                lit++;
                if(tile==BELL || tile==JET || tile==FLAME) {
                    assertTrue((c&255)<=200 && (c>>8&255)<=246);
                    if((c>>16&255)<200) dark++;
                    if((c>>8&255)>90 && (c>>8&255)<170) orange++;
                }
            }
            assertTrue("empty tile "+tile,lit>30);
            if(tile==BELL) assertTrue(dark>90 && orange>500);
        }
    }

    @Test public void dimmedCoreAndIndependentTumble() {
        assertEquals(.65,CORE_OPACITY,0);
        assertTrue(PETAL_LENGTH<=.20 && PETAL_WIDTH<=.05);
        for(int seed=0;seed<500;seed++) for(int a=0;a<3;a++) {
            double omega=spin(seed+a);
            assertTrue(Math.abs(omega)*20>=2*Math.PI);
            assertTrue(omega!=spin(seed+17+a) && omega!=spin(seed+34+a));
        }
    }

    @Test public void smallPetalsAndBouncingSparks() {
        assertEquals(.22/3,PETAL_LENGTH,0);
        assertEquals(.06/3,PETAL_WIDTH,0);
        assertEquals(.04/3,PETAL_DEPTH,0);
        assertTrue(SPARKS>=18 && SPARKS<=28);
        double touch=Math.sqrt(2/.083);
        assertEquals(-1,sparkHeight(touch,0,-1),1e-8);
        assertTrue(sparkHeight(touch+.7,0,-1)>-1);
        for(int i=0;i<100;i++) assertTrue(sparkHeight(i*.2,-.13,-1)>=-1);
    }

    @Test public void needleHasTwoSharpTipsAndFaintWake() {
        assertEquals(0,needleProfile(0),0);
        assertEquals(0,needleProfile(1),1e-9);
        assertEquals(1,needleProfile(.36),1e-9);
        assertTrue(NEEDLE_WIDTH>0 && NEEDLE_WIDTH<=.05 && WAKE_OPACITY<=.16);
        for(int bore:new int[]{105,120,125})
            assertTrue(glintLength(bore)>=2 && glintLength(bore)<=3);
        for(int i=0;i<=100;i++) assertTrue(needleProfile(i/100.)*NEEDLE_WIDTH<=.05);
    }

    @Test public void dartContactIsBriefAndStreaksAreVelocityStretched() {
        assertTrue(DART_STREAKS>=36 && DART_STREAKS<=52);
        assertTrue(CONTACT_DIAMETER>=.6 && CONTACT_DIAMETER<=.9);
        assertEquals(.25,SCAR_DIAMETER,0);
        assertEquals(1,contactOpacity(0),0);
        assertTrue(contactOpacity(1)>0 && contactOpacity(1)<1);
        assertEquals(0,contactOpacity(2),0);
        assertEquals(0xffffff,streakColor(0));
        assertEquals(0xffcf45,streakColor(.38));
        assertEquals(0xc44a0c,streakColor(1));
        for(int i=0;i<1000;i++) {
            double w=streakWidth(i);
            assertTrue(w>=.015 && w<=.025);
            for(double speed:new double[]{.08,.5,1.,1.8}) assertTrue(streakLength(speed,w)>=10*w);
            assertTrue(streakLength(1.5,w)>streakLength(.75,w));
        }
    }
}
