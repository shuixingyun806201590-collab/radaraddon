package com.yourname.radaraddon.siren.client;

import com.yourname.radaraddon.audio.FrameSound;
import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.client.HitSfxClientConfig;
import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/** The mixer computes stereo pan from the frame camera and applies both volume sliders. */
final class DiveSirenAudioLoop extends AbstractTickableSoundInstance implements FrameSound {
    private final DiveSirenAudioSource source;
    private final int layer;
    private boolean pcm;
    private int startup = 5;

    DiveSirenAudioLoop(DiveSirenAudioSource source, int layer) {
        super(switch (layer) {
            case DiveSirenAudioSource.NEAR -> ModSounds.DIVE_SIREN_NEAR_LOOP.get();
            case DiveSirenAudioSource.FAR -> ModSounds.DIVE_SIREN_FAR_LOOP.get();
            default -> ModSounds.DIVE_SIREN_COCKPIT_LOOP.get();
        }, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.source = source;
        this.layer = layer;
        looping = true;
        delay = 0;
        relative = layer == DiveSirenAudioSource.CABIN;
        attenuation = Attenuation.NONE; // The source already attenuates the two exterior layers.
    }

    void begin() {
        sampleFrame(Minecraft.getInstance().getFrameTime());
        pcm = RadarAudioClient.play(this, 0, false);
        if (!pcm) Minecraft.getInstance().getSoundManager().play(this);
    }

    @Override public boolean canStartSilent() { return true; }

    boolean alive() {
        if (isStopped()) return false;
        if (pcm) return RadarAudioClient.active(this);
        if (startup > 0) { startup--; return true; }
        return Minecraft.getInstance().getSoundManager().isActive(this);
    }

    @Override public void sampleFrame(float partialTick) {
        volume = source.volumeAt(layer, partialTick);
        pitch = source.pitchAt(partialTick);
        if (relative) return;
        var a = source.previous;
        var b = source.pos;
        x = a.x + partialTick * (b.x - a.x);
        y = a.y + partialTick * (b.y - a.y);
        z = a.z + partialTick * (b.z - a.z);
    }

    @Override public void tick() {
        if (pcm != HitSfxClientConfig.independentAudio()) stop();
        else if (!pcm) sampleFrame(1);
    }

    void release() {
        if (pcm) RadarAudioClient.stop(this);
        else stop();
    }
}
