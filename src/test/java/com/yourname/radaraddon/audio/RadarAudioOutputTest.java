package com.yourname.radaraddon.audio;

import java.io.*;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import javax.sound.sampled.SourceDataLine;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.yourname.radaraddon.audio.RadarPcmMixer.*;

public class RadarAudioOutputTest {
    private static final String GROUND = "whistle_ground_light_pcm";
    private static final Path ROOT = Path.of("src/main/resources/assets/radaraddon");
    private static final RadarSoundCatalog.Resources FILES = (ns,path) -> Files.newInputStream(ROOT.resolve(path));

    @Test public void catalogAndAliases() throws Exception {
        RadarSoundCatalog catalog = new RadarSoundCatalog((ns,path) -> new ByteArrayInputStream(
                (ns.equals("radaraddon") ? """
                 {"test":{"subtitle":"ignored","sounds":["radaraddon:a",
                   {"name":"radaraddon:b","weight":3,"stream":true,"volume":0.5,"pitch":1.2,"attenuation_distance":32}]},
                 "forward":{"sounds":[{"type":"event","name":"foreign:ref","pitch":0.5}]},
                 "cycle":{"sounds":[{"type":"event","name":"radaraddon:cycle"}]}}
                """ : """
                 {"ref":{"sounds":[{"name":"foreign:c","pitch":1.2}]}}
                """).getBytes(StandardCharsets.UTF_8)), new Random(11));
        int b = 0;
        for (int i=0; i<10000; i++) {
            var v = catalog.choose("radaraddon:test");
            if (v.name().equals("radaraddon:b")) {
                b++;
                assertTrue(v.stream());
                assertEquals(.5,v.volume(),0);
                assertEquals(1.2,v.pitch(),0);
                assertEquals(32,v.range(),0);
            } else {
                assertFalse(v.stream());
                assertEquals(1,v.pitch(),0);
                assertEquals(1,v.volume(),0);
            }
        }
        assertTrue(b>7300 && b<7700);
        assertEquals(.6,catalog.choose("radaraddon:forward").pitch(),0);
        assertThrows(IOException.class, () -> catalog.choose("radaraddon:cycle"));
        assertArrayEquals(new short[]{0,500,1000,1000}, OggPcmDecoder.resample(new short[]{0,1000},22050));
    }

    @Test public void lruRespectsDecodedByteBudget() {
        var cache = new RadarSoundCatalog.Cache(16);
        cache.remember("a",new short[4]);
        cache.remember("b",new short[4]);
        assertNotNull(cache.get("a"));
        cache.remember("c",new short[3]);
        assertFalse(cache.containsKey("b"));
        assertTrue(cache.containsKey("a"));
        cache.remember("large",new short[9]);
        assertFalse(cache.containsKey("large"));
        assertEquals(7,cache.samples);
    }

    @Test public void bundledAssets() throws Exception {
        RadarSoundCatalog catalog = new RadarSoundCatalog(FILES, new Random(1));
        var loop = catalog.load("nuke_siren_loop",false);
        assertEquals(1200,loop.range(),0);
        assertSame(loop.samples(),catalog.load("nuke_siren_loop",false).samples());
        Set<Integer> whistles = new HashSet<>();
        for (String tier : List.of("light","medium","heavy","super_heavy")) {
            for (String source : List.of("ground","carrier")) {
                String path = "whistle_" + source + "_" + tier + "_pcm";
                short[] samples = catalog.load(path,true).samples();
                assertTrue(path,samples.length>RATE/10);
                assertTrue("Repeated PCM asset " + path,whistles.add(Arrays.hashCode(samples)));
                assertSame(samples,catalog.load(path,true).samples());
            }
        }
        assertTrue(catalog.load("helirotor",false).samples().length>0);
        int ogg = 0, wav = 0;
        Set<String> placeholders = new HashSet<>();
        try (var paths = Files.walk(ROOT.resolve("sounds"))) {
            for (Path p : paths.filter(Files::isRegularFile).toList()) {
                boolean wave = p.toString().endsWith(".wav");
                if (!wave && !p.toString().endsWith(".ogg")) continue;
                if (!wave && Files.size(p) == 0) {
                    String id = p.getFileName().toString().replace(".ogg","");
                    placeholders.add(id);
                    assertTrue(catalog.load(id,false).samples().length>0);
                    continue;
                }
                try (var in = Files.newInputStream(p)) {
                    short[] out = OggPcmDecoder.decode(in,wave);
                    assertTrue(p.toString(),out.length>0);
                    if (wave) wav++; else ogg++;
                } catch (Exception e) { throw new AssertionError(p.toString(),e); }
            }
        }
        System.out.println("Decoded " + ogg + " OGG, " + wav + " WAV");
        assertTrue(Set.of("auto_cannon_fire","cannon_fire","emp_pulse","missile_launch",
                "missile_explode","shell_explode").containsAll(placeholders));
        assertTrue(ogg+placeholders.size()>=460 && wav>=7);
    }

    @Test public void sharedMixerLoopsOnlyIncomingWhistles() throws Exception {
        var catalog = new RadarSoundCatalog(FILES,new Random(1));
        byte[] block = new byte[BLOCK*4];
        for (String tier : List.of("light","medium","heavy","super_heavy")) {
            for (boolean incoming : new boolean[]{true,false}) {
                String name = (incoming ? "whistle_ground_" : "whistle_carrier_") + tier + "_pcm";
                short[] samples = catalog.load(name,true).samples();
                int phase = incoming ? 1291 : 809;
                var mixer = new RadarPcmMixer();
                Handle voice = new Handle(Group.LOOP,incoming,false,0,new Pose(0,-1,.5,1));
                voice.route(Bus.EXPLOSION_IMPACT,1,false);
                voice.recording(null,phase);
                mixer.play(voice,samples,1,1,0,0);
                int end = incoming ? 12*RATE : samples.length + BLOCK;
                for (int start=0; start<end; start+=BLOCK) {
                    mixer.render(block,BLOCK);
                    for (int i=0; i<BLOCK; i++) {
                        if (start+i<RAMP) continue;
                        int cursor = phase+start+i;
                        long expected = incoming || cursor<samples.length ? Math.round(.5*samples[cursor%samples.length]) : 0;
                        short actual = (short)((block[4*i]&255) | (block[4*i+1]<<8));
                        if (expected!=actual) fail(name+" shared PCM cursor mismatch at frame "+(start+i));
                    }
                }
                assertTrue(name,voice.began());
                assertEquals(name,incoming,voice.active());
                assertEquals(name,incoming,mixer.active());
            }
        }
    }

    private static void await(BooleanSupplier ok) throws Exception {
        long deadline = System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while (!ok.getAsBoolean() && System.nanoTime()<deadline) Thread.sleep(2);
        assertTrue(ok.getAsBoolean());
    }

    @Test(timeout=15000) public void blockedDecoderPauseReloadAndLogout() throws Exception {
        CountDownLatch reading = new CountDownLatch(1), allow = new CountDownLatch(1);
        AtomicInteger writes = new AtomicInteger(), opens = new AtomicInteger();
        AtomicBoolean held = new AtomicBoolean(), closed = new AtomicBoolean();
        Set<Thread> writers = ConcurrentHashMap.newKeySet();
        Thread caller = Thread.currentThread();
        IndependentAudioOutput bus = new IndependentAudioOutput((ns,path) -> {
            assertNotSame(caller,Thread.currentThread());
            reading.countDown();
            try { allow.await(); } catch (InterruptedException e) { throw new IOException(e); }
            return FILES.open(ns,path);
        }, () -> {
            opens.incrementAndGet();
            return (SourceDataLine)Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{SourceDataLine.class}, (obj,method,args) -> {
                switch (method.getName()) {
                    case "write" -> {
                        writers.add(Thread.currentThread());
                        writes.incrementAndGet();
                        java.util.concurrent.locks.LockSupport.parkNanos(1_000_000);
                        return args[2];
                    }
                    case "stop" -> held.set(true);
                    case "start" -> held.set(false);
                    case "close" -> closed.set(true);
                }
                return null;
            });
        });
        try {
            Pose center = new Pose(0,0,1,1);
            Handle stale = new Handle(Group.LOOP,true,false,0,center);
            bus.play(stale,GROUND,true,0,0);
            assertTrue(reading.await(3,TimeUnit.SECONDS));
            bus.reload(FILES);
            assertEquals(1,bus.generation());
            allow.countDown();
            await(() -> !stale.active() && bus.cachedSamples()==0);
            assertEquals(0,opens.get());
            Handle[] loops = new Handle[32];
            for (int i=0; i<332; i++) {
                boolean loop = i>=300;
                Handle h = new Handle(loop ? Group.LOOP : Group.COMBAT,loop,false,0,center);
                if (loop) loops[i-300] = h;
                bus.play(h,GROUND,true,0,0);
            }
            await(() -> writes.get()>12);
            assertEquals(1,opens.get());
            assertEquals(1,writers.size());
            Thread writer = writers.iterator().next();
            assertTrue(writer.isDaemon() && writer.getPriority()>Thread.NORM_PRIORITY);
            assertNotSame(writer,caller);
            assertEquals(new RadarSoundCatalog(FILES,new Random(1)).load(GROUND,true).samples().length,bus.cachedSamples());
            for (var h : loops) assertTrue(h.active());
            bus.pause(true);
            await(held::get);
            int n = writes.get();
            Thread.sleep(25);
            assertEquals(n,writes.get());
            bus.pause(false);
            await(() -> writes.get()>n);
            bus.clear();
            await(() -> closed.get() && bus.cachedSamples()==0 && Arrays.stream(loops).noneMatch(Handle::active));
            assertEquals(2,bus.generation());
            assertEquals(1,opens.get());
        } finally { allow.countDown(); bus.shutdown(); }
    }
}
