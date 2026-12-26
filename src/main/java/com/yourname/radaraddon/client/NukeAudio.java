package com.yourname.radaraddon.client;

import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** Relative audio. Distance and the shock arrival time have already been evaluated by the caller. */
public final class NukeAudio extends AbstractTickableSoundInstance {
    private static final RandomSource RANDOM = RandomSource.create();
    private static NukeAudio wind, breath;
    private static int nextClick;
    private float gain;
    private int checks;

    private NukeAudio(SoundEvent sound, SoundSource category, float strength) {
        super(sound, category, SoundInstance.createUnseededRandom());
        relative = true;
        attenuation = Attenuation.NONE;
        looping = true;
        volume = .002f;
        gain = strength;
    }

    @Override public void tick() {
        volume += .14f * (gain-volume);
        if (gain<=0 && volume<.001f) stop();
    }

    private static void play(SoundEvent event, SoundSource source, float volume, float pitch) {
        if (volume>0) Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(
                event.getLocation(),source,volume,pitch,RANDOM,false,0,Attenuation.NONE,0,0,0,true));
    }

    public static void boom(float volume) {
        play(ModSounds.FALLOUT_BOOM.get(), SoundSource.BLOCKS, volume, .98f);
    }

    private static NukeAudio adjust(NukeAudio loop, SoundEvent event, SoundSource source, float target) {
        var manager = Minecraft.getInstance().getSoundManager();
        if (loop != null && (loop.isStopped() || ++loop.checks>=20 && !manager.isActive(loop))) loop=null;
        if (loop==null && target>.001f && Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER)>0
                && Minecraft.getInstance().options.getSoundSourceVolume(source)>0) {
            loop = new NukeAudio(event,source,target);
            manager.play(loop);
        }
        if (loop!=null) loop.gain=target;
        return loop;
    }

    static void update(float level, boolean masked) {
        if (wind!=null || level>0) wind = adjust(wind,ModSounds.FALLOUT_WIND.get(),SoundSource.AMBIENT,.32f*level);
        if (breath!=null || masked) breath = adjust(breath,ModSounds.FALLOUT_BREATH.get(),SoundSource.PLAYERS,
                masked && HitSfxClientConfig.maskBreath() ? .105f : 0);
        if (level<.005f) { nextClick=0; return; }
        if (--nextClick<=0) {
            play(ModSounds.FALLOUT_GEIGER.get(),SoundSource.AMBIENT,.27f*level,.86f+RANDOM.nextFloat()*.29f);
            nextClick = 1 + RANDOM.nextInt(2 + (int)(36*(1-level)*(1-level)));
        }
    }

    static void clear() {
        if (wind!=null) wind.stop();
        if (breath!=null) breath.stop();
        wind=breath=null;
        nextClick=0;
    }
}
