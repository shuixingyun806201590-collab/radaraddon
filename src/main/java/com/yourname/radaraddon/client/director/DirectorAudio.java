package com.yourname.radaraddon.client.director;

import com.mojang.blaze3d.audio.OggAudioStream;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import java.io.IOException;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Rebuild the source-time effects track from the resolved local game sounds. No desktop or mic capture. */
final class DirectorAudio {
    private static final SoundEventListener LISTENER = (sound, event) -> capture(sound);
    private static boolean listening;

    static void listen(boolean enabled) {
        if (enabled == listening) return;
        var manager = Minecraft.getInstance().getSoundManager();
        if (enabled) manager.addListener(LISTENER);
        else manager.removeListener(LISTENER);
        listening = enabled;
    }

    private static void capture(SoundInstance s) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread() || !DirectorRecorder.recording() || mc.player == null
                || s.getSource() == SoundSource.MUSIC || s.getSource() == SoundSource.RECORDS
                || s.getSource() == SoundSource.VOICE || s.getSound() == null) return;
        ResourceLocation path = s.getSound().getPath();
        if (!effect(path)) return;
        float gain = Mth.clamp(s.getVolume() * mc.options.getSoundSourceVolume(s.getSource()), 0, 1);
        if (!s.isRelative() && s.getAttenuation() != SoundInstance.Attenuation.NONE) {
            double range = Math.max(1, s.getVolume()) * s.getSound().getAttenuationDistance();
            double distance = mc.player.getEyePosition().distanceTo(new Vec3(s.getX(), s.getY(), s.getZ()));
            gain *= (float) Math.max(0, 1 - distance / Math.max(1, range));
        }
        if (gain > .001f) DirectorRecorder.sound(path.toString(), gain, Mth.clamp(s.getPitch(), .5f, 2f));
    }

    private static boolean effect(ResourceLocation id) {
        if (id == null) return false;
        String path = id.getPath();
        return path.startsWith("sounds/") && path.endsWith(".ogg") && !path.contains("..")
                && !path.contains("music") && !path.contains("/records/") && !path.contains("/disc/");
    }

    private final ResourceManager resources;
    private final Map<String, DirectorPcm> cache = new HashMap<>();
    private int sampleCount;
    int missing;
    DirectorAudio(ResourceManager resources) { this.resources = resources; }

    private DirectorPcm decode(String path) {
        if (cache.containsKey(path)) return cache.get(path);
        if (cache.size() >= 256 || sampleCount >= 8_000_000) { missing++; return null; }
        ResourceLocation id = ResourceLocation.tryParse(path);
        DirectorPcm clip = null;
        if (effect(id)) {
            try (var stream = resources.open(id); var ogg = new OggAudioStream(stream)) {
                var format = ogg.getFormat();
                int channels = format.getChannels(), rate = (int) format.getSampleRate();
                if (rate < 8000 || rate > 96000 || channels < 1 || channels > 2)
                    throw new IOException("不支持的音效格式 " + format);
                var samples = ogg.read(rate * channels * 2 * 8).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                float[] mono = new float[samples.remaining() / channels];
                for (int i = 0; i < mono.length; i++) {
                    int sum = samples.get();
                    if (channels == 2) sum += samples.get();
                    mono[i] = sum / (32768f * channels);
                }
                sampleCount += mono.length;
                clip = new DirectorPcm(mono, rate);
            } catch (IOException | RuntimeException ex) {
                RadarAddonMod.LOGGER.warn("[Director] unavailable game effect {}", path, ex);
            }
        }
        if (clip == null) missing++;
        cache.put(path, clip);
        return clip;
    }

    boolean render(List<DirectorSound> events, DirectorShot shot, Path file) throws IOException {
        if (events.isEmpty()) return false;
        float[] mix = new float[(shot.endTick() - shot.startTick()) * (DirectorPcm.RATE / 20)];
        boolean used = false;
        for (DirectorSound event : events) {
            if (event.t() >= shot.endTick() || event.t() < shot.startTick() - 320 || event.volume() <= 0) continue;
            DirectorPcm clip = decode(event.path());
            if (clip == null) continue;
            int start = (event.t() - shot.startTick()) * (DirectorPcm.RATE / 20);
            double step = Mth.clamp(event.pitch(), .5f, 2f) * clip.rate() / DirectorPcm.RATE;
            used |= clip.blend(mix, start, step, Math.min(1, event.volume()));
        }
        if (used) Files.write(file, DirectorPcm.wave(mix));
        return used;
    }
}
