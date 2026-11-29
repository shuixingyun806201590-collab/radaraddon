package com.yourname.radaraddon.client;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import static com.yourname.radaraddon.client.BombWhistlePcmMixer.*;

/** One Java Sound stereo stream for these effects. Game threads only publish level, pan and lifecycle. */
public final class BombWhistleOutput {
    private static final System.Logger LOG = System.getLogger("radaraddon.audio");
    private static final String[] FILES = {"whistle_carrier_pcm", "whistle_ground_attack_pcm", "whistle_ground_loop_pcm",
            "sonic_boom_near_pcm", "sonic_boom_mid_pcm", "sonic_boom_far_pcm"};
    private static final AudioFormat FORMAT = new AudioFormat(RATE,16,2,true,false);
    // Sixteen blocks cover about 93 ms, including the long frames seen on the flight route.
    private static final int DEVICE_BUFFER_BYTES = BLOCK * 4 * 16;
    private static final Object LOCK = new Object();
    private static final Map<Key,Target> REQUESTS = new HashMap<>();
    private record Boom(int band,double gain,double pan) {}
    private static final ArrayDeque<Boom> BOOMS = new ArrayDeque<>();
    private static long epoch, revision;
    private static boolean paused;
    private static Thread worker;
    private static final boolean PROBE = Boolean.getBoolean("radaraddon.pcmProbe");
    private record Capture(BiConsumer<byte[],Integer> pcm,BiConsumer<UUID,Integer> starts) {}
    private static volatile Capture capture;

    private BombWhistleOutput() {}

    public static void publish(UUID id,boolean incoming,double gain,double pan) {
        if (id==null || !Double.isFinite(gain) || !Double.isFinite(pan)) return;
        Key key=new Key(id,incoming);
        double volume=Math.max(0,Math.min(1,gain)), balance=Math.max(-1,Math.min(1,pan));
        synchronized (LOCK) {
            Target old=REQUESTS.get(key);
            if (old==null && (volume==0 || REQUESTS.size()>=MAX_VOICES)) return;
            if (old!=null && old.gain()==volume && old.pan()==balance) return;
            REQUESTS.put(key,new Target(volume,balance));
            revision++;
            signal();
        }
    }

    public static void stop(UUID id,boolean incoming) {
        if (id==null) return;
        synchronized (LOCK) {
            if (REQUESTS.remove(new Key(id,incoming))!=null) { revision++; LOCK.notifyAll(); }
        }
    }

    public static void oneShotBoom(int band,double gain,double pan) {
        if (band<0 || band>2 || !(gain>0) || !Double.isFinite(gain) || !Double.isFinite(pan)) return;
        synchronized (LOCK) {
            if (paused || BOOMS.size()>=MAX_BOOMS) return;
            BOOMS.addLast(new Boom(band,Math.min(1,gain),Math.max(-1,Math.min(1,pan))));
            signal();
        }
    }

    public static void pause(boolean value) {
        synchronized (LOCK) {
            if (paused!=value) { paused=value; LOCK.notifyAll(); }
        }
    }

    public static void clear() {
        synchronized (LOCK) {
            REQUESTS.clear(); BOOMS.clear();
            revision++; epoch++; paused=false;
            LOCK.notifyAll();
        }
    }

    /** Test-only tap for this mod's own accepted PCM. Callbacks run on the writer thread; buffer storage is reused. */
    public static boolean installProbe(BiConsumer<byte[],Integer> pcm,BiConsumer<UUID,Integer> starts) {
        if (!PROBE) return false;
        capture=pcm==null && starts==null ? null : new Capture(pcm,starts);
        return true;
    }

    private static void signal() {
        if (worker==null) {
            worker=new Thread(BombWhistleOutput::runWorker,"RadarAddon PCM output");
            worker.setDaemon(true);
            worker.start();
        }
        LOCK.notifyAll();
    }

    private static final class Samples implements Clips {
        private final short[][] samples=new short[FILES.length][];
        public short[] get(int i) {
            if (samples[i]!=null) return samples[i];
            try {
                samples[i]=readWave(FILES[i]);
            } catch (IOException | UnsupportedAudioFileException | RuntimeException e) {
                samples[i]=EMPTY;
                LOG.log(System.Logger.Level.WARNING,"Unable to read "+FILES[i]+".wav",e);
            }
            return samples[i];
        }
    }

    static short[] readWave(String name) throws IOException,UnsupportedAudioFileException {
        String path="/assets/radaraddon/sounds/"+name+".wav";
        var stream=BombWhistleOutput.class.getResourceAsStream(path);
        if (stream==null) throw new IOException("Missing "+path);
        try (var buffered=new BufferedInputStream(stream); var wav=AudioSystem.getAudioInputStream(buffered)) {
            AudioFormat format=wav.getFormat();
            if (!AudioFormat.Encoding.PCM_SIGNED.equals(format.getEncoding()) || format.isBigEndian()
                    || format.getSampleRate()!=RATE || format.getChannels()!=1 || format.getSampleSizeInBits()!=16
                    || format.getFrameSize()!=2 || wav.getFrameLength()<=0 || wav.getFrameLength()>30L*RATE)
                throw new IOException("Unsupported PCM recording "+path+" ("+format+")");
            int n=(int)wav.getFrameLength();
            byte[] raw=wav.readNBytes(n*2);
            if (raw.length!=n*2) throw new EOFException(path);
            short[] out=new short[n];
            for (int i=0;i<n;i++) out[i]=(short)((raw[2*i]&255)|(raw[2*i+1]<<8));
            return out;
        }
    }

    private static void runWorker() {
        BombWhistlePcmMixer mixer=new BombWhistlePcmMixer(new Samples());
        Map<Key,Target> targets=new HashMap<>();
        ArrayList<Boom> booms=new ArrayList<>(MAX_BOOMS);
        ArrayList<Start> starts=PROBE?new ArrayList<>():null;
        byte[] pcm=new byte[BLOCK*4];
        SourceDataLine line=null;
        long seenEpoch=-1, seenRevision=-1, retryAt=0, idleSince=0;
        int failures=0;
        boolean wasPaused=false;
        try {
            for (;;) {
                boolean reset,changed,hold;
                synchronized (LOCK) {
                    // Never hold this lock while loading WAVs, mixing, opening or writing to a device.
                    while (epoch==seenEpoch && revision==seenRevision && BOOMS.isEmpty() && paused==wasPaused
                            && (paused || (!mixer.active() && line==null) || failures>=3)) LOCK.wait();
                    reset=seenEpoch!=epoch;
                    seenEpoch=epoch;
                    changed=seenRevision!=revision;
                    seenRevision=revision;
                    hold=paused;
                    if (changed) { targets.clear(); targets.putAll(REQUESTS); }
                    booms.clear();
                    while (!BOOMS.isEmpty()) booms.add(BOOMS.removeFirst());
                }
                if (reset) {
                    close(line); line=null;
                    mixer.clear(); failures=0; retryAt=0; wasPaused=false;
                }
                if (changed) mixer.sync(targets);
                if (hold) {
                    if (!wasPaused && line!=null) line.stop(); // Queue and sample cursor resume together.
                    wasPaused=true;
                    continue;
                }
                if (wasPaused && line!=null) line.start();
                wasPaused=false;
                if (failures>=3) continue; // New world/clear permits another bounded series of attempts.
                for (Boom b:booms) mixer.boom(b.band,b.gain,b.pan);
                if (!mixer.active()) {
                    // Let the few queued frames finish; clear, pause or a fresh voice can interrupt this wait.
                    if (line!=null) {
                        if (idleSince==0) idleSince=System.nanoTime();
                        long queuedNanos = (long)line.getBufferSize() * 1_000_000_000L / (RATE * 4);
                        if (System.nanoTime()-idleSince < queuedNanos + 20_000_000L) {
                            synchronized (LOCK) { if (epoch==seenEpoch && !paused) LOCK.wait(8); }
                            continue;
                        }
                        close(line); line=null;
                    }
                    continue;
                }
                idleSince=0;
                long remaining=retryAt-System.nanoTime();
                if (remaining>0) {
                    synchronized (LOCK) { if (epoch==seenEpoch && !paused) LOCK.wait(Math.max(1,remaining/1_000_000)); }
                    continue;
                }
                try {
                    if (line==null) {
                        line=AudioSystem.getSourceDataLine(FORMAT);
                        line.open(FORMAT,DEVICE_BUFFER_BYTES);
                        line.start();
                    }
                    Capture tap=PROBE?capture:null;
                    if (starts!=null) starts.clear();
                    synchronized (LOCK) { if (epoch!=seenEpoch || paused) continue; }
                    mixer.render(pcm,BLOCK,tap==null?null:starts);
                    synchronized (LOCK) { if (epoch!=seenEpoch) continue; }
                    int written=0;
                    while (written<pcm.length) {
                        int n=line.write(pcm,written,pcm.length-written);
                        if (n<=0) throw new IllegalStateException("PCM output stopped accepting frames");
                        written+=n;
                    }
                    if (tap!=null) notifyProbe(tap,pcm,written,starts);
                    failures=0;
                } catch (javax.sound.sampled.LineUnavailableException | RuntimeException ex) {
                    close(line); line=null;
                    mixer.discardBooms();
                    failures++;
                    retryAt=System.nanoTime()+failures*500_000_000L;
                    LOG.log(System.Logger.Level.WARNING,"PCM device unavailable (attempt "+failures+"/3)",ex);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            close(line);
            synchronized (LOCK) { worker=null; }
        }
    }

    private static void notifyProbe(Capture tap,byte[] pcm,int bytes,ArrayList<Start> starts) {
        try {
            if (tap.pcm!=null) tap.pcm.accept(pcm,bytes);
            if (tap.starts!=null) for (Start s:starts) tap.starts.accept(s.id(),s.role());
        } catch (RuntimeException e) {
            capture=null;
            LOG.log(System.Logger.Level.WARNING,"Disabled failing PCM test probe",e);
        }
    }

    private static void close(SourceDataLine line) {
        if (line==null) return;
        try {
            line.stop(); line.flush();
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.DEBUG,"PCM device stopped during cleanup",e);
        } finally {
            try { line.close(); }
            catch (RuntimeException e) { LOG.log(System.Logger.Level.DEBUG,"PCM device already closed",e); }
        }
    }
}
