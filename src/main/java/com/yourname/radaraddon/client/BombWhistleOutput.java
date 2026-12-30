package com.yourname.radaraddon.client;

import com.yourname.radaraddon.audio.IndependentAudioOutput;
import com.yourname.radaraddon.audio.OggPcmDecoder;
import com.yourname.radaraddon.bread.BombWhistleTier;
import java.io.IOException;
import java.util.*;
import java.util.function.BiConsumer;
import static com.yourname.radaraddon.audio.RadarPcmMixer.*;

/** Bomb UUIDs survive short visual handoffs. The shared bus owns the only device and PCM clock. */
public final class BombWhistleOutput {
    private static final String[] BOOMS = {"sonic_boom_near_pcm","sonic_boom_mid_pcm","sonic_boom_far_pcm"};
    private record Key(UUID id, boolean incoming) {}
    private static final Map<Key, Handle> history = new LinkedHashMap<>(32, .75f, true);
    private static final ArrayList<Handle> booms = new ArrayList<>(16);
    private static final boolean PROBE = Boolean.getBoolean("radaraddon.pcmProbe");
    private static final Map<Handle, Key> pending = new java.util.concurrent.ConcurrentHashMap<>();
    private BombWhistleOutput() {}

    public static void publish(UUID id, boolean incoming, double gain, double pan, double pitch, BombWhistleTier tier) {
        if (id == null || tier == null || !Double.isFinite(pitch) || pitch <= 0 || !Double.isFinite(gain) || !Double.isFinite(pan)) return;
        pitch = BombWhistlePcmMixer.limitPitch(incoming, pitch);
        Key key = new Key(id, incoming);
        Handle h = history.get(key);
        pan = Math.max(-1, Math.min(1, pan));
        gain = Math.max(0, Math.min(1, gain));
        if (h != null && !h.stopped() && (h.active() || !incoming)) {
            h.updatePose(0, pan, gain, pitch);
            return;
        }
        if (gain <= 0) return;
        if (h == null && history.size() >= 512) {
            var it = history.values().iterator();
            while (it.hasNext()) if (!it.next().active()) { it.remove(); break; }
            if (history.size() >= 512) return;
        }
        Handle next = new Handle(Group.LOOP, incoming, false, 0, new Pose(0, pan, gain, pitch));
        next.route(Bus.EXPLOSION_IMPACT,1,false);
        next.recording(h, !incoming && pitch == 1 ? 0 : BombWhistlePcmMixer.offset(id, incoming));
        history.put(key, next);
        if (PROBE && !next.began()) pending.put(next, key);
        String path = (incoming ? "whistle_ground_" : "whistle_carrier_") + tier.name().toLowerCase(Locale.ROOT) + "_pcm";
        IndependentAudioOutput.get().play(next, path, true, 0, 0);
    }

    public static void stop(UUID id, boolean incoming) {
        Handle h = history.get(new Key(id, incoming));
        if (h != null) h.stop();
    }

    public static void oneShotBoom(int band, double gain, double pan) {
        if (band < 0 || band > 2 || !Double.isFinite(gain) || gain <= 0 || !Double.isFinite(pan)) return;
        booms.removeIf(h -> !h.active());
        if (booms.size() >= 16) return;
        Handle h = new Handle(Group.COMBAT, false, false, 0, new Pose(0, Math.max(-1, Math.min(1, pan)), gain, 1));
        h.route(Bus.EXPLOSION_IMPACT,band==0 ? 0 : 2,band==0);
        booms.add(h);
        IndependentAudioOutput.get().play(h, BOOMS[band], true, 0, 0);
    }

    public static void pause(boolean value) { IndependentAudioOutput.get().pause(value); }
    public static void clear() {
        history.values().forEach(Handle::stop);
        history.clear();
        booms.forEach(Handle::stop);
        booms.clear();
        pending.clear();
    }

    static short[] readWave(String name) throws IOException {
        try (var in = BombWhistleOutput.class.getResourceAsStream("/assets/radaraddon/sounds/" + name + ".wav")) {
            if (in == null) throw new IOException(name);
            return OggPcmDecoder.wave(in);
        }
    }

    public static boolean installProbe(BiConsumer<byte[],Integer> pcm, BiConsumer<UUID,Integer> starts) {
        if (!PROBE) return false;
        IndependentAudioOutput.get().probe(pcm == null && starts == null ? null : (buffer, bytes) -> {
            if (pcm != null) pcm.accept(buffer, bytes);
            pending.entrySet().removeIf(entry -> {
                Handle h = entry.getKey();
                Key key = entry.getValue();
                if (h.began() && starts != null) starts.accept(key.id, key.incoming ? 1 : 0);
                return h.began() || !h.active();
            });
        });
        return true;
    }
}
