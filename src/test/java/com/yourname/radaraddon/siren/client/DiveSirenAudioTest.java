package com.yourname.radaraddon.siren.client;

import com.yourname.radaraddon.audio.RadarPcmMixer.Pose;
import com.yourname.radaraddon.siren.DiveSirenState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static com.yourname.radaraddon.siren.client.DiveSirenAudioSource.*;
import static org.junit.Assert.*;

public class DiveSirenAudioTest {
    private static final ResourceLocation WORLD = new ResourceLocation("radaraddon", "test");
    private static DiveSirenState state(long id, double x, double vx, float spool) {
        return new DiveSirenState(WORLD, id, new Vec3(x, 0, 0), new Vec3(vx, 0, 0), spool, 1);
    }

    private static DiveSirenAudioSource sample(double distance, double speed, long own) {
        var source = new DiveSirenAudioSource(state(1, distance - speed/20, speed, 1));
        assertTrue(source.advance(Vec3.ZERO, own));
        return source;
    }

    @Test public void nearFarAndCabin() {
        var near = sample(30, -60, 0);
        var far = sample(500, 60, 0);
        var cabin = sample(0, -60, 1);
        assertEquals(1.1, sample(30, 0, 0).pitch, 1e-6);
        assertEquals(.82, near.gain[NEAR], 1e-6);
        assertEquals(0, near.gain[FAR] + near.gain[CABIN], 0);
        assertTrue(far.gain[FAR] > .15 && far.gain[FAR] < near.gain[NEAR]);
        assertEquals(0, far.gain[NEAR] + far.gain[CABIN], 0);
        assertEquals(0, cabin.gain[NEAR] + cabin.gain[FAR], 0);
        assertEquals(.38 * near.gain[NEAR], cabin.gain[CABIN], 1e-6);
        assertEquals(1.1, near.pitch, 1e-6);
        assertEquals(1.1, far.pitch, 1e-6);
        assertEquals(1.1, cabin.pitch, 1e-6);
        System.out.printf("30m gain %.3f pitch %.3f, 500m gain %.3f pitch %.3f, cabin gain %.3f pitch %.3f%n",
                near.gain[NEAR], near.pitch, far.gain[FAR], far.pitch, cabin.gain[CABIN], cabin.pitch);
    }

    @Test public void tailEasesToSilenceWithoutBendingPitch() {
        for (int layer : new int[]{NEAR, FAR, CABIN}) {
            double previous = 1;
            for (int step = 90; step >= 15; --step) {
                float speed = step / 1000f;
                var s = new DiveSirenAudioSource(state(1, layer == FAR ? 500 : 30, 0, speed));
                assertTrue(s.advance(Vec3.ZERO, layer == CABIN ? 1 : 0));
                assertEquals(.58 + .52 * speed, s.pitch, 1e-6);
                assertTrue(s.gain[layer] < previous);
                if (step >= 80 && layer == NEAR) assertEquals(.82 * speed, s.gain[layer], 1e-7);
                if (step == 16) assertTrue(s.gain[layer] < .00001);
                if (step == 15) assertEquals(0, s.gain[layer], 0);
                previous = s.gain[layer];
            }
        }
    }

    @Test public void coastWithThreeTickSnapshotsFallsQuietBeforeStop() {
        for (int phase = 0; phase < 3; phase++) {
            var scene = new DiveSirenAudio();
            for (int tick = 0; tick <= 40; ++tick) {
                float speed = (float)(.0151 * Math.exp((40 - tick) * .05));
                if (tick == 0 || tick % 3 == phase) scene.accept(state(1, 30, 0, speed), Vec3.ZERO, 0);
                scene.advance(Vec3.ZERO, 0);
            }
            var s = scene.sources.get(1L);
            assertTrue(s.gain[NEAR] < .0001);
            assertTrue(s.pitch > .58f);
            scene.accept(state(1, 30, 0, 0), Vec3.ZERO, 0);
            assertSame(s, scene.sources.get(1L));
            drain(scene);
        }
    }

    @Test public void transitionAndTravel() {
        assertEquals(0, sample(120, 0, 0).gain[FAR], 0);
        var overlap = sample(180, 0, 0);
        assertTrue(overlap.gain[NEAR] > 0);
        assertEquals(overlap.gain[FAR], overlap.gain[NEAR], 1e-6);
        assertEquals(0, sample(240, 0, 0).gain[NEAR], 0);
        assertTrue(sample(700, 0, 0).gain[FAR] > .05);
        assertEquals(0, sample(900, 0, 0).gain[FAR], 0);
        assertEquals(1.1, sample(30, -280, 0).pitch, 1e-6);
        assertEquals(1.1, sample(30, 280, 0).pitch, 1e-6);
        var source = new DiveSirenAudioSource(state(1, -10, 120, .5f));
        for (int i=1; i<=3; ++i) {
            assertTrue(source.advance(Vec3.ZERO, 0));
            assertEquals(-10 + 6*i, source.pos.x, 1e-6);
            assertEquals(.84, source.pitch, 1e-6);
            var pose = Pose.spatial(source.pos.x,0,0,1,0,0,source.gain[NEAR],source.pitch);
            assertEquals(i==1 ? -1 : 1, pose.pan(), 1e-6);
        }
    }

    @Test public void volumeAndMountTransition() {
        var scene = new DiveSirenAudio();
        scene.accept(new DiveSirenState(WORLD, 7, new Vec3(30,0,0), Vec3.ZERO, 1, .5f), Vec3.ZERO, 0);
        scene.advance(Vec3.ZERO, 0);
        var s = scene.sources.get(7L);
        assertEquals(.41, s.gain[NEAR], 1e-6);
        scene.advance(Vec3.ZERO, 7);
        assertTrue(s.gain[CABIN] > 0 && s.gain[CABIN] < .41 * .38);
        assertTrue(s.gain[NEAR] > 0 && s.gain[NEAR] < .41);
        assertEquals(.41, s.volumeAt(NEAR, 0), 1e-6);
        assertEquals((.41 + s.gain[NEAR]) / 2, s.volumeAt(NEAR, .5f), 1e-6);
        for (long own : new long[]{7,8}) {
            for (int tick=0; tick<20; ++tick) {
                if (tick%3==0) scene.accept(s.packet, Vec3.ZERO, own);
                scene.advance(Vec3.ZERO, own);
            }
            assertEquals(own == 7 ? .41 * .38 : 0, s.gain[CABIN], 1e-6);
            assertEquals(own == 7 ? 0 : .41, s.gain[NEAR], 1e-6);
        }
    }

    private static void drain(DiveSirenAudio scene) {
        for (int i=0; i<32; ++i) scene.advance(Vec3.ZERO, 0);
        assertTrue(scene.sources.isEmpty());
    }

    @Test public void twoMovingShipsAndNoisySnapshots() {
        Vec3 flight = new Vec3(80,-60,0);
        for (Vec3 listener : new Vec3[]{new Vec3(-80,0,0),new Vec3(0,0,80),new Vec3(100,-60,0)}) {
            var scene = new DiveSirenAudio();
            int audible = 0;
            float min = 1, max = 0;
            for (int tick=0; tick<=80; tick++) {
                double t = (tick-40)/20.;
                Vec3 eye = listener.scale(t);
                Vec3 offset = flight.subtract(listener).cross(new Vec3(0,1,0)).normalize().scale(30);
                Vec3 source = flight.scale(t).add(offset);
                if (tick%3==0 && tick!=18 && tick!=21) {
                    Vec3 packetVelocity = tick==30 ? Vec3.ZERO : tick==48 ? flight.scale(9) : flight;
                    scene.accept(new DiveSirenState(WORLD,1,source,packetVelocity,.85f,1),eye,2);
                }
                scene.advance(eye,2);
                var s = scene.sources.get(1L);
                assertNotNull(s);
                assertEquals(.58+.52*.85,s.pitchAt(.45f),1e-6);
                if (source.distanceTo(eye)<=300) {
                    float gain = s.gain[NEAR] + s.gain[FAR];
                    assertTrue(gain>.40f);
                    min = Math.min(min,gain);
                    max = Math.max(max,gain);
                    audible++;
                }
            }
            assertTrue(audible>=60);
            System.out.printf("listener %s ticks=%d near+far=%.3f..%.3f pitch=%.3f%n",listener,audible,min,max,scene.sources.get(1L).pitch);
        }
    }

    @Test public void briefEndPacketsAndDistanceJitterKeepTheSameVoice() {
        var scene = new DiveSirenAudio();
        scene.accept(state(1,30,0,1),Vec3.ZERO,0);
        scene.advance(Vec3.ZERO,0);
        var s = scene.sources.get(1L);
        scene.accept(state(1,0,0,0),Vec3.ZERO,0);
        for (int tick=0; tick<3; tick++) {
            scene.advance(Vec3.ZERO,0);
            assertEquals(.82,s.gain[NEAR],1e-6);
            assertEquals(30,s.pos.x,1e-6);
        }
        for (int tick=0; tick<24; tick++) {
            Vec3 eye = new Vec3(tick%2==0 ? -209 : -211,0,0);
            if (tick%3==0) scene.accept(state(1,30,0,.25f),eye,0);
            float last = s.pitch;
            scene.advance(eye,0);
            assertSame(s,scene.sources.get(1L));
            assertTrue(s.retain(NEAR));
            assertTrue(s.gain[FAR] > 0);
            assertEquals((last+s.pitch)/2,s.pitchAt(.5f),1e-6);
            assertTrue(last-s.pitch<=.024f && last>=s.pitch);
        }
        assertEquals(.58+.52*.25,s.pitch,1e-4);
    }

    @Test public void stopRangeTimeoutAndBudget() {
        var scene = new DiveSirenAudio();
        var eye = Vec3.ZERO;
        scene.accept(state(1, 30, 0, 1), eye, 0);
        scene.advance(eye, 0);
        var first = scene.sources.get(1L);
        scene.accept(state(1, 31, 0, 1), eye, 0);
        scene.advance(eye, 0);
        assertSame(first, scene.sources.get(1L));
        assertTrue(first.pos.x > 30 && first.pos.x < 31);
        scene.accept(state(1, 31, 0, 0), eye, 0);
        int silent = 0;
        for (int i=0; i<32 && !scene.sources.isEmpty(); ++i) {
            scene.advance(eye,0);
            if (first.gain[NEAR] <= .0001f) silent++;
            if (silent < QUIET_TICKS) assertTrue(first.retain(NEAR));
        }
        assertEquals(QUIET_TICKS, silent);
        assertTrue(scene.sources.isEmpty());
        scene.accept(state(2, 959, 100, 1), eye, 0);
        scene.advance(eye, 0);
        assertTrue(scene.sources.get(2L).ending());
        drain(scene);
        scene.accept(state(3, 961, 0, 1), eye, 0);
        assertTrue(scene.sources.isEmpty());
        for (int i=1; i<=DiveSirenAudio.LIMIT; ++i) scene.accept(state(i, 700-i, 0, 1), eye, 1);
        scene.accept(state(100, 30, 0, 1), eye, 1);
        assertEquals(DiveSirenAudio.LIMIT, scene.sources.size());
        assertTrue(scene.sources.containsKey(1L) && scene.sources.containsKey(100L));
        for (int i=0; i<DiveSirenAudio.TIMEOUT; ++i) scene.advance(eye, 1);
        assertEquals(DiveSirenAudio.LIMIT, scene.sources.size());
        scene.advance(eye, 1);
        assertTrue(scene.sources.get(1L).ending());
        drain(scene);
        scene.accept(state(1, 30, 0, 1), eye, 1);
        scene.clear();
        assertTrue(scene.sources.isEmpty());
    }
}
