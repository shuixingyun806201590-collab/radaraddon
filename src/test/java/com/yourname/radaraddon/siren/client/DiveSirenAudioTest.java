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
        assertTrue(source.advance(Vec3.ZERO, Vec3.ZERO, own));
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
        assertEquals(1.1 * 260/200, near.pitch, 1e-6);
        assertEquals(1.1 * 260/320, far.pitch, 1e-6);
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
                assertTrue(s.advance(Vec3.ZERO, Vec3.ZERO, layer == CABIN ? 1 : 0));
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
                scene.advance(Vec3.ZERO, Vec3.ZERO, 0);
            }
            var s = scene.sources.get(1L);
            assertTrue(s.gain[NEAR] < .0001);
            assertTrue(s.pitch > .58f);
            scene.accept(state(1, 30, 0, 0), Vec3.ZERO, 0);
            assertTrue(scene.sources.isEmpty());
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
        assertEquals(1.1 * 1.48, sample(30, -280, 0).pitch, 1e-6);
        assertEquals(1.1 * .62, sample(30, 280, 0).pitch, 1e-6);
        var source = new DiveSirenAudioSource(state(1, -10, 120, .5f));
        for (int i=1; i<=3; ++i) {
            assertTrue(source.advance(Vec3.ZERO, new Vec3(120, 0, 0), 0));
            assertEquals(-10 + 6*i, source.pos.x, 1e-6);
            assertEquals(.84, source.pitch, 1e-6);
            var pose = Pose.spatial(source.pos.x,0,0,1,0,0,source.gain[NEAR],source.pitch);
            assertEquals(i==1 ? -1 : 1, pose.pan(), 1e-6);
        }
    }

    @Test public void volumeAndMountTransition() {
        var scene = new DiveSirenAudio();
        scene.accept(new DiveSirenState(WORLD, 7, new Vec3(30,0,0), Vec3.ZERO, 1, .5f), Vec3.ZERO, 0);
        scene.advance(Vec3.ZERO, Vec3.ZERO, 0);
        var s = scene.sources.get(7L);
        assertEquals(.41, s.gain[NEAR], 1e-6);
        scene.advance(Vec3.ZERO, Vec3.ZERO, 7);
        assertEquals(.41 * .38, s.gain[CABIN], 1e-6);
        assertEquals(0, s.gain[NEAR] + s.gain[FAR], 0);
        scene.advance(Vec3.ZERO, Vec3.ZERO, 8);
        assertEquals(.41, s.gain[NEAR], 1e-6);
        assertEquals(0, s.gain[CABIN], 0);
    }

    @Test public void stopRangeTimeoutAndBudget() {
        var scene = new DiveSirenAudio();
        var eye = Vec3.ZERO;
        scene.accept(state(1, 30, 0, 1), eye, 0);
        scene.advance(eye, eye, 0);
        var first = scene.sources.get(1L);
        scene.accept(state(1, 31, 0, 1), eye, 0);
        scene.advance(eye, eye, 0);
        assertSame(first, scene.sources.get(1L));
        assertTrue(first.pos.x > 30 && first.pos.x < 31);
        scene.accept(state(1, 31, 0, 0), eye, 0);
        assertTrue(scene.sources.isEmpty());
        scene.accept(state(2, 959, 100, 1), eye, 0);
        scene.advance(eye, eye, 0);
        assertTrue(scene.sources.isEmpty());
        scene.accept(state(3, 961, 0, 1), eye, 0);
        assertTrue(scene.sources.isEmpty());
        for (int i=1; i<=DiveSirenAudio.LIMIT; ++i) scene.accept(state(i, 700-i, 0, 1), eye, 1);
        scene.accept(state(100, 30, 0, 1), eye, 1);
        assertEquals(DiveSirenAudio.LIMIT, scene.sources.size());
        assertTrue(scene.sources.containsKey(1L) && scene.sources.containsKey(100L));
        for (int i=0; i<DiveSirenAudio.TIMEOUT; ++i) scene.advance(eye, eye, 1);
        assertEquals(DiveSirenAudio.LIMIT, scene.sources.size());
        scene.advance(eye, eye, 1);
        assertTrue(scene.sources.isEmpty());
        scene.accept(state(1, 30, 0, 1), eye, 1);
        scene.clear();
        assertTrue(scene.sources.isEmpty());
    }
}
