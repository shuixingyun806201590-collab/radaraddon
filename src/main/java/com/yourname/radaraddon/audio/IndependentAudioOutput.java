package com.yourname.radaraddon.audio;

import javax.sound.sampled.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BiConsumer;
import static com.yourname.radaraddon.audio.RadarPcmMixer.*;

/** Only the writer touches Java Sound. Only the loader touches resources and native Vorbis. */
public final class IndependentAudioOutput {
    private static final boolean TRACE_CANNON = Boolean.getBoolean("radaraddon.cannon.audio.log");
    private static final System.Logger LOG = System.getLogger("radaraddon.audio");
    private static final AudioFormat FORMAT = new AudioFormat(RATE, 16, 2, true, false);
    private static final RadarSoundCatalog.Resources BUILTIN = (ns, path) -> {
        var in = IndependentAudioOutput.class.getResourceAsStream("/assets/" + ns + "/" + path);
        if (in == null) throw new FileNotFoundException(ns + ":" + path);
        return in;
    };
    private static final class Shared {
        static final IndependentAudioOutput INSTANCE = new IndependentAudioOutput(BUILTIN, () -> {
            SourceDataLine line = AudioSystem.getSourceDataLine(FORMAT);
            try {
                line.open(FORMAT, BLOCK * 4 * 16);
                line.start();
                return line;
            } catch (LineUnavailableException | RuntimeException e) { line.close(); throw e; }
        });
    }
    public static IndependentAudioOutput get() { return Shared.INSTANCE; }

    interface Device { SourceDataLine open() throws LineUnavailableException; }
    private record Generation(long id, RadarSoundCatalog.Resources resources) {}
    private record Request(Generation generation, Handle handle, String name, boolean wav,
                           double distanceScale, long delay, long submitted) {}
    private record Ready(Request request, RadarSoundCatalog.Clip clip) {}
    private final ArrayBlockingQueue<Request> requests = new ArrayBlockingQueue<>(1024);
    private final ArrayBlockingQueue<Request> alerts = new ArrayBlockingQueue<>(128);
    private final ArrayBlockingQueue<Ready> ready = new ArrayBlockingQueue<>(512);
    private final Thread loader, writer;
    private final Device device;
    private volatile Generation generation;
    private volatile boolean paused;
    private volatile long clock;
    private volatile int cachedSamples;
    private volatile BiConsumer<byte[],Integer> probe;

    IndependentAudioOutput(RadarSoundCatalog.Resources resources, Device device) {
        this.device = device;
        generation = new Generation(0, resources);
        loader = daemon("RadarAddon PCM decoder", this::load, Thread.NORM_PRIORITY);
        writer = daemon("RadarAddon PCM output", this::write, Thread.NORM_PRIORITY + 2);
        loader.start();
        writer.start();
    }
    private static Thread daemon(String name, Runnable work, int priority) {
        Thread t = new Thread(work, name);
        t.setDaemon(true);
        t.setPriority(priority);
        return t;
    }

    public void play(Handle h, String path, boolean wav, double distanceScale, long delayMillis) {
        playFrames(h,path,wav,distanceScale,Math.max(0, Math.min(3_600_000, delayMillis)) * RATE / 1000);
    }

    public void playFrames(Handle h, String path, boolean wav, double distanceScale, long frames) {
        if (!h.active()) return;
        var queue = h.group == Group.ALERT || h.priority == 0 ? alerts : requests;
        long delay = Math.max(0, Math.min(3600L*RATE, frames));
        if (!queue.offer(new Request(generation, h, path, wav, distanceScale, delay, clock))) h.finish();
        else LockSupport.unpark(loader);
    }
    public void pause(boolean hold) {
        if (paused != hold) { paused = hold; LockSupport.unpark(writer); }
    }
    public void clear() { reload(generation.resources); }
    public synchronized void reload(RadarSoundCatalog.Resources resources) {
        generation = new Generation(generation.id+1, resources);
        paused = false;
        LockSupport.unpark(loader);
        LockSupport.unpark(writer);
    }
    public long generation() { return generation.id; }
    int cachedSamples() { return cachedSamples; }
    void shutdown() { writer.interrupt(); loader.interrupt(); }
    public void probe(BiConsumer<byte[],Integer> callback) { probe = callback; }

    private void load() {
        Generation seen = null;
        RadarSoundCatalog catalog = null;
        int failures = 0;
        while (!Thread.currentThread().isInterrupted()) {
            if (seen != generation) {
                seen = generation;
                catalog = new RadarSoundCatalog(seen.resources, new Random());
                cachedSamples = failures = 0;
            }
            Request r = alerts.poll();
            if (r == null) r = requests.poll();
            if (r == null) { LockSupport.park(); continue; }
            if (r.generation != generation || !r.handle.active()) { r.handle.finish(); continue; }
            if (r.generation != seen) {
                // A new generation arrived between polling and taking the snapshot.
                seen = r.generation;
                catalog = new RadarSoundCatalog(seen.resources, new Random());
                cachedSamples = failures = 0;
            }
            try {
                var clip = catalog.load(r.name, r.wav);
                cachedSamples = catalog.cachedSamples();
                if (seen != generation || !r.handle.active()
                        || (r.handle.group != Group.ALERT && r.handle.priority != 0 && ready.remainingCapacity() <= 32)
                        || !ready.offer(new Ready(r, clip))) r.handle.finish();
                else LockSupport.unpark(writer);
            } catch (IOException | RuntimeException | LinkageError ex) {
                r.handle.finish();
                if (++failures <= 5 || failures % 200 == 0)
                    LOG.log(System.Logger.Level.WARNING, "Cannot decode radaraddon:" + r.name, ex);
            }
        }
    }

    private void write() {
        RadarPcmMixer mixer = new RadarPcmMixer();
        byte[] pcm = new byte[BLOCK * 4];
        SourceDataLine line = null;
        Generation seen = generation;
        boolean held = false;
        long retry = 0, idle = 0;
        int failures = 0;
        try {
            while (!Thread.currentThread().isInterrupted()) {
                if (seen != generation) {
                    seen = generation;
                    mixer.clear();
                    close(line);
                    line = null;
                    held = false;
                    retry = idle = clock = 0;
                    failures = 0;
                }
                for (int i = 0; i < 128; i++) {
                    Ready next = ready.peek();
                    if (next == null || seen != generation) break;
                    ready.poll();
                    Request r = next.request;
                    var clip = next.clip;
                    if (r.generation != seen) { r.handle.finish(); continue; }
                    mixer.play(r.handle, clip.samples(), clip.volume(), clip.pitch(), clip.range() * r.distanceScale,
                            r.delay - Math.max(0, clock - r.submitted));
                    if (TRACE_CANNON && r.name.startsWith("cannon_mix.blast.") && r.handle.active())
                        LOG.log(System.Logger.Level.INFO, "[CANNON_PCM] mixer event=" + r.name
                                + " asset=" + clip.asset().replace(":", ":sounds/") + " reach=" + clip.range());
                }
                if (seen != generation) continue;
                try {
                    if (held != paused) {
                        held = paused;
                        mixer.pause(held);
                        if (line != null) { if (held) line.stop(); else line.start(); }
                    }
                    if (held) { if (ready.isEmpty()) LockSupport.park(); continue; }
                    if (!mixer.active() && !mixer.releasing()) {
                        if (!ready.isEmpty()) continue;
                        if (line != null) {
                            if (idle == 0) idle = System.nanoTime();
                            if (System.nanoTime()-idle < 150_000_000L) { LockSupport.parkNanos(8_000_000); continue; }
                            close(line);
                            line = null;
                        }
                        LockSupport.park();
                        continue;
                    }
                    idle = 0;
                    long remaining = retry == 0 ? 0 : retry - System.nanoTime();
                    if (remaining > 0) { LockSupport.parkNanos(remaining); continue; }
                    if (line == null) line = device.open();
                    if (seen != generation || paused) continue;
                    mixer.render(pcm, BLOCK);
                    clock = mixer.frame();
                    if (seen != generation) continue;
                    for (int offset = 0; offset < pcm.length;) {
                        int written = line.write(pcm, offset, pcm.length-offset);
                        if (written <= 0) throw new IllegalStateException("PCM device refused frames");
                        offset += written;
                    }
                    failures = 0;
                    var tap = probe;
                    if (tap != null) {
                        try { tap.accept(pcm, pcm.length); }
                        catch (RuntimeException e) { probe = null; LOG.log(System.Logger.Level.WARNING,"PCM probe disabled",e); }
                    }
                } catch (LineUnavailableException | RuntimeException ex) {
                    close(line);
                    line = null;
                    if (++failures <= 3 || failures % 60 == 0)
                        LOG.log(System.Logger.Level.WARNING, "PCM device unavailable", ex);
                    retry = System.nanoTime() + Math.min(5, failures) * 500_000_000L;
                    if (failures >= 3) mixer.clear();
                }
            }
        } finally { close(line); mixer.clear(); }
    }
    private static void close(SourceDataLine line) {
        if (line == null) return;
        try (line) { line.stop(); line.flush(); }
        catch (RuntimeException e) { LOG.log(System.Logger.Level.DEBUG, "Device closed", e); }
    }
}
