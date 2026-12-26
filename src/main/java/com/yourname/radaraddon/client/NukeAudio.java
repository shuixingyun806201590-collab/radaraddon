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
    private static int lastSample=-1, burstSize, emitted;
    private static float clickGain;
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

    static void update(float level, float doseRate, boolean masked) {
        if (wind!=null || level>0) wind = adjust(wind,ModSounds.FALLOUT_WIND.get(),SoundSource.AMBIENT,.32f*level);
        if (breath!=null || masked) breath = adjust(breath,ModSounds.FALLOUT_BREATH.get(),SoundSource.PLAYERS,
                masked && HitSfxClientConfig.maskBreath() ? .105f : 0);
        // One Poisson draw per simulation tick. No clicks can carry over from a stalled frame.
        burstSize=doseRate>0 ? FalloutAcoustics.clicks(doseRate,RANDOM.nextDouble()) : 0;
        emitted=0;
        if (burstSize==0) return;
        clickGain=(.22f+.075f*doseRate)/(float)Math.sqrt(burstSize);
        // Spread simultaneous arrivals across frames where possible, even with VSync enabled.
        subTick(Minecraft.getInstance().getFps()<40 ? 1 : 0);
    }

    static void subTick(float fraction) {
        while (emitted<burstSize && emitted<=fraction*burstSize) {
            emitted++;
            int index=RANDOM.nextInt(lastSample<0 ? 6 : 5);
            if (lastSample>=0 && index>=lastSample) index++;
            lastSample=index;
            SoundEvent click=switch (index) {
                case 0 -> ModSounds.FALLOUT_GEIGER.get();
                case 1 -> ModSounds.FALLOUT_GEIGER_2.get();
                case 2 -> ModSounds.FALLOUT_GEIGER_3.get();
                case 3 -> ModSounds.FALLOUT_GEIGER_4.get();
                case 4 -> ModSounds.FALLOUT_GEIGER_5.get();
                default -> ModSounds.FALLOUT_GEIGER_6.get();
            };
            play(click,SoundSource.AMBIENT,clickGain*(.9f+.2f*RANDOM.nextFloat()),.92f+.16f*RANDOM.nextFloat());
        }
    }

    static void clear() {
        if (wind!=null) wind.stop();
        if (breath!=null) breath.stop();
        wind=breath=null;
        lastSample=-1;
        burstSize=emitted=0;
    }
}
