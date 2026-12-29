package com.yourname.radaraddon.audio;

import java.util.Arrays;
import java.util.Locale;
import org.junit.Test;
import static com.yourname.radaraddon.audio.RadarPcmMixer.*;
import static com.yourname.radaraddon.audio.RadarPcmMixer.Bus.*;
import static org.junit.Assert.*;

/** Deterministic DSP probes. No audio device, resource loading or game tick clock. */
public class BattleMixerTest {
    @Test public void shuffleBagDoesNotRepeatAcrossRefills() throws Exception {
        var fixture="{\"chain.test\":{\"sounds\":[\"radaraddon:a\",\"radaraddon:b\",\"radaraddon:c\"]}}";
        var catalog=new RadarSoundCatalog((ns,path)->new java.io.ByteArrayInputStream(
                fixture.getBytes(java.nio.charset.StandardCharsets.UTF_8)),new java.util.Random(11));
        String previous="";
        for (int n=0; n<100; n++) {
            var seen=new java.util.HashSet<String>();
            for (int k=0; k<3; k++) {
                String name=catalog.choose("radaraddon:chain.test").name();
                org.junit.Assert.assertNotEquals(previous,name);
                org.junit.Assert.assertTrue(seen.add(name));
                previous=name;
            }
        }
    }

    private final RadarPcmMixer mixer = new RadarPcmMixer();
    private final byte[] pcm = new byte[4*BLOCK];

    private static short[] constant(int level) {
        short[] a = new short[BLOCK];
        Arrays.fill(a, (short)level);
        return a;
    }

    // 11025 Hz, an integer number of cycles per render block.
    private static short[] high() {
        short[] a = new short[BLOCK];
        for (int i=0; i<BLOCK; i+=4) {
            a[i+1] = 12000;
            a[i+3] = -12000;
        }
        return a;
    }

    private int sample(int i, int side) {
        int p = 4*i + 2*side;
        return (short)((pcm[p] & 255) | (pcm[p+1] << 8));
    }

    private double rms(int side) {
        double energy = 0;
        for (int i=0; i<BLOCK; i++) {
            double s = sample(i,side);
            energy += s*s;
        }
        return Math.sqrt(energy/BLOCK);
    }

    private void render(int blocks) {
        for (int i=0; i<blocks; i++) mixer.render(pcm,BLOCK);
    }

    private Handle play(short[] source, Bus bus, int priority, double pan, double distance, boolean blast) {
        var h = new Handle(Group.COMBAT,true,false,0,new Pose(distance,pan,1,1)).route(bus,priority,blast);
        mixer.play(h,source,1,1,0,0);
        return h;
    }

    @Test public void priorityAndHeadroom() {
        short[] source = constant(32767);
        Handle[] bed = new Handle[MAX_VOICES];
        for (int i=0; i<bed.length; i++) bed[i] = play(source,AMBIENT_BED,3,0,0,false);
        var pilot = play(source,WEAPON_CORE,0,0,0,false);
        var impact = play(source,EXPLOSION_IMPACT,1,0,0,false);
        for (int i=0; i<512; i++) {
            play(source,TAIL_REVERB,2,0,0,false);
            assertEquals(128,mixer.voices());
        }
        assertTrue(pilot.active() && impact.active());
        for (var h : bed) assertFalse(h.active());
        assertFalse(play(source,AMBIENT_BED,3,0,0,false).active());
        pilot.acoustics(Double.NaN,1);
        impact.acoustics(1100,Double.POSITIVE_INFINITY);
        pilot.updatePose(0,0,1,Double.NEGATIVE_INFINITY);
        render(3);
        for (int i=0; i<BLOCK; i++) {
            assertTrue(sample(i,0) >= 32000 && sample(i,0) < 32767);
            assertEquals(sample(i,0),sample(i,1));
        }
        assertTrue(Double.isFinite(mixer.pitch(pilot)));
        assertEquals(0,limit(Double.NaN));
        assertEquals(0,limit(Double.POSITIVE_INFINITY));
        System.out.printf("PCM 642 requests: voices=%d priority 0/1 retained, peak=%d%n",mixer.voices(),sample(0,0));
    }

    private double energy(double distance, double hz, double rear) {
        mixer.clear();
        Handle h = new Handle(Group.COMBAT,true,false,0,new Pose(distance,0,1,1));
        h.acoustics(hz,rear);
        mixer.play(h,high(),1,1,0,0);
        render(4);
        return rms(0);
    }

    @Test public void distanceEnclosureAndRearShelf() {
        assertEquals(20000,cutoff(29),0);
        assertEquals(3500,cutoff(150),1e-9);
        assertEquals(1200,cutoff(400),0);
        double near = energy(15,20000,0), mid = energy(150,20000,0);
        double far = energy(400,20000,0), cabin = energy(3,1100,0);
        assertTrue(near > mid && mid > far && far > cabin && cabin > 0);
        double rear = 20*Math.log10(energy(15,20000,1)/near);
        assertTrue(rear <= -2 && rear >= -3);
        mixer.clear();
        var h = play(high(),WEAPON_CORE,1,0,15,false);
        render(2);
        h.acoustics(1100,0);
        render(1);
        double first = rms(0);
        render(4);
        double middle = rms(0);
        render(7);
        assertTrue(first > .85*near && first > middle && middle > rms(0));
        assertEquals(cabin,rms(0),1);
        h.acoustics(20000,0);
        render(12);
        assertEquals(near,rms(0),1);
        System.out.printf(Locale.ROOT,"PCM high RMS near/mid/far/cover %.0f > %.0f > %.0f > %.0f, rear %.2f dB%n",
                near,mid,far,cabin,rear);
    }

    private double duck(Bus target, double distance, Bus trigger) {
        mixer.clear();
        play(constant(10000),target,target==AMBIENT_BED ? 3 : 2,-1,distance,false);
        render(4);
        double before = rms(0);
        var pulse = play(constant(22000),trigger,0,1,0,false);
        render(12);
        double during = rms(0);
        pulse.stop();
        render(55);
        double halfway = rms(0);
        render(260);
        assertTrue(during < halfway && halfway < .9*before);
        assertEquals(before,rms(0),.01*before);
        return 20*Math.log10(during/before);
    }

    @Test public void sidechainAttackReleaseAndTail() {
        double bed = duck(AMBIENT_BED,2,WEAPON_CORE);
        double distant = duck(TAIL_REVERB,260,EXPLOSION_IMPACT);
        assertTrue(bed <= -6 && bed >= -12 && distant <= -6 && distant >= -12);
        mixer.clear();
        play(constant(10000),TAIL_REVERB,2,-1,10,false);
        play(constant(22000),WEAPON_CORE,0,1,0,false);
        render(12);
        assertEquals(10000,rms(0),0);
        System.out.printf(Locale.ROOT,"PCM sidechain bed %.2f dB, distant %.2f dB, local tail unchanged%n",bed,distant);
    }

    @Test public void blastMufflesThenRestoresAndAllowsIdle() {
        play(high(),TAIL_REVERB,1,-1,0,false);
        render(4);
        double before = rms(0);
        var pulse = play(constant(24000),EXPLOSION_IMPACT,0,1,10,true);
        render(2);
        pulse.stop();
        render(85);
        assertTrue(rms(0) < .5*before);
        render(94);
        assertEquals(before,rms(0),1);
        mixer.clear();
        pulse = play(constant(24000),EXPLOSION_IMPACT,0,1,10,true);
        render(16);
        pulse.stop();
        render(1);
        assertFalse(mixer.active());
        assertTrue(mixer.releasing());
        int blocks = 0;
        while (blocks*BLOCK < 1.5*RATE && mixer.releasing()) {
            render(1);
            blocks++;
        }
        assertTrue(blocks*BLOCK <= 1.5*RATE);
        assertFalse(mixer.releasing());
        System.out.printf(Locale.ROOT,"PCM transient recovery %.3f s, writer can park%n",blocks*BLOCK/(double)RATE);
    }

    @Test public void oppositeEarDelayAndShadowMirror() {
        short[] tap = new short[3*BLOCK];
        tap[BLOCK+16] = 20000;
        play(tap,WEAPON_CORE,1,.5,0,false);
        render(2);
        int[] left = new int[BLOCK], right = new int[BLOCK];
        for (int i=0; i<BLOCK; i++) {
            left[i] = sample(i,0);
            right[i] = sample(i,1);
            if (i<16) assertEquals(0,right[i]);
            if (i<29) assertEquals(0,left[i]);
        }
        assertEquals(20000*Math.sin(.375*Math.PI),right[16],1);
        assertTrue(left[29] > 0 && left[29] < 20000*Math.cos(.375*Math.PI));
        mixer.clear();
        play(tap,WEAPON_CORE,1,-.5,0,false);
        render(2);
        for (int i=0; i<BLOCK; i++) {
            assertEquals(left[i],sample(i,1));
            assertEquals(right[i],sample(i,0));
        }
        System.out.println("PCM ITD pan +/-0.5: opposing ear delayed 13 samples, mirror exact");
    }

    @Test public void sampleAccurateArrivalAndLoopPitch() {
        assertEquals(22050,delayFrames(170));
        assertEquals(0,delayFrames(-1));
        assertEquals(0,delayFrames(Double.NaN));
        Handle h = new Handle(Group.LOOP,true,true,0,new Pose(170,-1,1,1.17));
        mixer.play(h,constant(10000),1,1,0,delayFrames(170));
        for (int i=0; i<86; i++) {
            render(1);
            assertEquals(0,rms(0),0);
        }
        render(1);
        for (int i=0; i<34; i++) assertEquals(0,sample(i,0));
        assertTrue(sample(34,0)>0);
        for (int i=0; i<100; i++) {
            h.updatePose(i%2==0 ? 1000 : 1,0,1,1.17);
            render(1);
            assertEquals(1.17,mixer.pitch(h),0);
        }
        System.out.println("PCM 170 m onset at frame 22050, moving loop pitch 1.17");
    }

    @Test public void specialRecordingRemainsSampleExact() {
        short[] source = high();
        Handle h = new Handle(Group.LOOP,false,false,0,new Pose(0,.25,.012,1));
        h.recording(null);
        h.acoustics(900,1);
        mixer.play(h,source,1,1,0,0);
        render(1);
        for (int i=0; i<source.length; i++) {
            assertEquals(Math.round(source[i]*(.012*Math.cos(1.25*Math.PI/4))),sample(i,0));
            assertEquals(Math.round(source[i]*(.012*Math.sin(1.25*Math.PI/4))),sample(i,1));
        }
        assertTrue(h.began());
        assertFalse(h.active());
    }
}
