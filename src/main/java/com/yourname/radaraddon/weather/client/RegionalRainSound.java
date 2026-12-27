package com.yourname.radaraddon.weather.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.SoundEngineLoadEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** One native looping buffer per audible bed. No clips are queued at loop boundaries. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class RegionalRainSound extends AbstractTickableSoundInstance {
    private static volatile int generation;
    private float target;

    RegionalRainSound(SoundEvent event, float gain, float pitch) {
        super(event, SoundSource.WEATHER, SoundInstance.createUnseededRandom());
        relative = true;
        attenuation = SoundInstance.Attenuation.NONE;
        looping = true;
        delay = 0;
        this.pitch = pitch;
        target = gain;
        volume = gain * .16f;
    }

    static SoundEvent clip(String name) {
        return SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "weather." + name));
    }

    static boolean audible(Minecraft mc) {
        return mc.options.getSoundSourceVolume(SoundSource.MASTER) > 0
                && mc.options.getSoundSourceVolume(SoundSource.WEATHER) > 0;
    }

    // Also fired during engine construction. Retire old voices on the next client tick,
    // never touch partially constructed Minecraft objects or call back into a reloading engine.
    @SubscribeEvent public static void loaded(SoundEngineLoadEvent event) { generation++; }
    static int generation() { return generation; }

    void gain(float gain) { target = gain; }
    void retire() { stop(); }

    @Override public void tick() {
        volume += (target - volume) * .16f;
        if (target == 0 && volume < .001f) stop();
    }
}
