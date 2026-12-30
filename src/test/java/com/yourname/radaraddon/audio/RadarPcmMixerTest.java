package com.yourname.radaraddon.audio;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.yourname.radaraddon.audio.RadarPcmMixer.*;

public class RadarPcmMixerTest {
    private final RadarPcmMixer mixer = new RadarPcmMixer();
    private final byte[] pcm = new byte[BLOCK*4];
    private final short[] samples = new short[RATE*5];
    private static final Pose CENTER = new Pose(0,0,1,1);
    private int sample(int frame, int side) {
        int i = 4*frame + 2*side;
        return (short)((pcm[i]&255) | (pcm[i+1]<<8));
    }
    private Handle add(Group group, Pose p) {
        Handle h = new Handle(group, group == Group.LOOP, false, 0, p);
        mixer.play(h, samples, 1, 1, 100, 0);
        return h;
    }

    @Test(timeout=15000) public void bombardment() {
        Arrays.fill(samples, Short.MAX_VALUE);
        Handle[] shots = new Handle[300], loops = new Handle[32];
        for (int i=0; i<shots.length; i++) {
            shots[i] = add(Group.COMBAT, new Pose(i%100, 0, 1, 1));
            assertTrue(mixer.voices() <= MAX_VOICES);
        }
        for (int i=0; i<loops.length; i++) loops[i] = add(Group.LOOP, CENTER);
        assertEquals(MAX_VOICES, mixer.voices());
        assertEquals(96, Arrays.stream(shots).filter(Handle::active).count());
        assertFalse(shots[99].active());
        assertTrue(shots[200].active());
        for (Handle h : loops) assertTrue(h.active());
        mixer.render(pcm, BLOCK);
        for (int i=0; i<BLOCK; i++) {
            assertTrue(sample(i,0) > 0);
            assertEquals(sample(i,0), sample(i,1));
        }
        assertTrue(sample(255,0) > 32000);
        assertEquals(29000, limit(29000));
        assertTrue(limit(40000) > 29000 && limit(40000) < 32767);
        assertEquals(-limit(40000), limit(-40000));
        assertEquals(32767, limit(Double.MAX_VALUE));
        assertEquals(-32767, limit(-Double.MAX_VALUE));
        Handle alert = add(Group.ALERT, new Pose(90,0,.1,1));
        for (int n=0; n<300; n++) add(Group.COMBAT, CENTER);
        assertTrue(alert.active());
        for (Handle h : loops) assertTrue(h.active());

        // All 128 voices remain live throughout warmup and measurement.
        for (int i=0; i<samples.length; i++) samples[i] = (short)(30000*Math.sin(i*.039));
        for (int n=0; n<160; n++) mixer.render(pcm, BLOCK);
        long[] times = new long[500];
        for (int n=0; n<times.length; n++) {
            for (Handle h : loops) h.updatePose(new Pose(n%80, Math.sin(n*.1), .8, .9+n%5*.05));
            long before = System.nanoTime();
            mixer.render(pcm, BLOCK);
            times[n] = System.nanoTime()-before;
            assertEquals(MAX_VOICES, mixer.voices());
            for (int i=0; i<BLOCK; i++) {
                assertTrue(Math.abs(sample(i,0)) <= 32767);
                assertTrue(Math.abs(sample(i,1)) <= 32767);
            }
        }
        Arrays.sort(times);
        double mean = Arrays.stream(times).average().orElseThrow();
        System.out.printf(Locale.ROOT,"128 voices / 256 frames: mean %.3f ms, p99 %.3f ms, max %.3f ms%n",
                mean/1e6, times[494]/1e6, times[499]/1e6);
        assertTrue(mean < BLOCK*1e9/RATE);
        assertTrue(times[494] < BLOCK*1e9/RATE);
    }

    @Test public void interpolationLoopWrapAndRecordingResume() {
        Handle loop = new Handle(Group.LOOP,true,false,0,new Pose(0,-1,1,.5));
        mixer.play(loop,new short[]{0,10000},1,1,0,0);
        mixer.render(pcm,BLOCK);
        assertEquals(0, sample(252,0));
        assertEquals(5000, sample(253,0));
        assertEquals(10000, sample(254,0));
        assertEquals(5000, sample(255,0));
        mixer.clear();
        for (int i=0; i<2048; i++) samples[i]=(short)i;
        Pose p = new Pose(0,-1,1,1);
        Handle first = new Handle(Group.LOOP,false,false,0,p);
        first.recording(null);
        mixer.play(first,samples,1,1,0,0);
        mixer.render(pcm,BLOCK);
        assertEquals(1,sample(1,0));
        first.stop();
        mixer.render(pcm,BLOCK);
        Handle resumed = new Handle(Group.LOOP,false,false,0,p);
        resumed.recording(first);
        mixer.play(resumed,samples,1,1,0,0);
        mixer.render(pcm,BLOCK);
        assertEquals(BLOCK+RAMP-1+255,sample(255,0));
    }

    @Test public void sirenLoopsKeepPhaseAcrossMutedWrapWithoutExtraDoppler() throws Exception {
        Path root = Path.of("src/main/resources/assets/radaraddon");
        var files = new RadarSoundCatalog((ns, path) -> Files.newInputStream(root.resolve(path)), new Random(9));
        for (String layer : List.of("near", "far", "cockpit")) {
            String id = "dive_whistle_" + layer + "_loop";
            var clip = files.load(id, false);
            assertEquals(id, 1, clip.pitch(), 0);
            assertTrue(id, clip.samples().length > 4 * BLOCK);
            // The source already supplies a shifted pitch. The mixer must ignore its own flyby flag.
            Pose live = new Pose(3, -1, .5, 1);
            Handle loop = new Handle(Group.LOOP, true, true, 0, live);
            mixer.play(loop, clip.samples(), clip.volume(), clip.pitch(), 0, 0);
            for (int i=0; i<3; i++) mixer.render(pcm, BLOCK);
            byte[] reference = pcm.clone();
            assertFalse(id, Arrays.equals(reference, new byte[pcm.length]));
            for (int left=clip.samples().length - 4*BLOCK; left>0; left-=BLOCK)
                mixer.render(pcm, Math.min(BLOCK, left));

            // Mute from one block before the seam through the first block of the second pass.
            loop.updatePose(new Pose(20, -1, 0, 1));
            mixer.render(pcm, BLOCK);
            mixer.render(pcm, BLOCK);
            assertArrayEquals(id, new byte[pcm.length], pcm);
            assertTrue(id, loop.active());
            assertEquals(id, 1, mixer.voices());
            loop.updatePose(live);
            mixer.render(pcm, BLOCK);
            mixer.render(pcm, BLOCK);
            assertArrayEquals(id, reference, pcm);

            loop.updatePose(new Pose(25, -1, .5, 1.1));
            mixer.render(pcm, BLOCK);
            assertEquals(id, 1.1, mixer.pitch(loop), 1e-9);
            loop.stop();
            mixer.render(pcm, BLOCK);
            assertFalse(id, mixer.active());
        }
    }

    @Test public void invalidInputsAndUpdates() {
        Arrays.fill(samples,(short)10000);
        var good = add(Group.LOOP, CENTER);
        for (double bad : new double[]{ Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY }) {
            for (Pose p : new Pose[]{ Pose.spatial(bad,0,0,1,0,0,1,1), Pose.spatial(0,bad,0,1,0,0,1,1),
                    Pose.spatial(0,0,bad,1,0,0,1,1), new Pose(0,0,bad,1), new Pose(0,0,1,bad), new Pose(0,bad,1,1) }) {
                assertFalse(add(Group.COMBAT, p).active());
                good.updatePose(p);
            }
        }
        mixer.render(pcm, BLOCK);
        assertEquals(1, mixer.voices());
        assertEquals(7071, sample(255,0));
        assertEquals(1, mixer.pitch(good), 0);
    }

    @Test public void followShipAndFlyby() {
        Handle ship = add(Group.LOOP, new Pose(12,0,1,1.17));
        Handle pass = new Handle(Group.COMBAT,false,true,0,CENTER);
        mixer.play(pass, samples, 1, 1, 0, 0);
        for (int n=0; n<200; n++) {
            double camera = n * 120.0 * BLOCK / RATE;
            ship.updatePose(Pose.spatial(camera+12-camera,0,0,1,0,0,1,1.17));
            pass.updatePose(new Pose(n%2==0 ? 200 : 1,0,1,1));
            mixer.render(pcm,BLOCK);
            assertEquals(1.17, mixer.pitch(ship), 0);
            if (n>0) assertEquals(n%2==0 ? .65 : 1.45, mixer.pitch(pass), 0);
        }
        assertEquals(1, doppler(0), 0);
        assertEquals(1.25, doppler(20), 1e-12);
    }

    @Test public void delayPausePanStopAndWorldClear() {
        Arrays.fill(samples,(short)10000);
        Handle h = new Handle(Group.LOOP,true,false,0,new Pose(5,-1,1,1));
        mixer.play(h, samples,1,1,10, RATE/20);
        mixer.pause(true);
        for (int n=0; n<10; n++) mixer.render(pcm,BLOCK);
        assertEquals(0, mixer.frame());
        assertEquals(0, mixer.voices());
        mixer.pause(false);
        for (int n=0; n<9; n++) mixer.render(pcm,BLOCK);
        assertEquals(0, sample(156,0));
        assertTrue(sample(157,0)>0);
        mixer.render(pcm,BLOCK);
        assertEquals(5000,sample(255,0));
        assertEquals(0,sample(255,1));
        h.updatePose(new Pose(5,1,1,2));
        mixer.render(pcm,1);
        assertTrue(mixer.pitch(h)>1 && mixer.pitch(h)<1.01);
        mixer.render(pcm,BLOCK);
        assertEquals(5000,sample(255,1));
        h.stop();
        mixer.render(pcm,BLOCK);
        assertFalse(mixer.active());
        assertEquals(0,sample(255,1));
        Handle loop = add(Group.LOOP, CENTER);
        Handle future = new Handle(Group.COMBAT,false,false,0,CENTER);
        mixer.play(future, samples,1,1,10,100);
        mixer.clear();
        assertFalse(loop.active());
        assertFalse(future.active());
        mixer.render(pcm,BLOCK);
        assertArrayEquals(new byte[BLOCK*4], pcm);
    }
}
