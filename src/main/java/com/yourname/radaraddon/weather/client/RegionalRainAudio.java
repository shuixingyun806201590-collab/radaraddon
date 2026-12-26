package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer;
import com.yourname.radaraddon.weather.PrecipitationLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class RegionalRainAudio {
    private static final SoundEvent[] BEDS = {
            RegionalRainSound.clip("rain_light_loop"), RegionalRainSound.clip("rain_moderate_loop"),
            RegionalRainSound.clip("rain_heavy_loop"), RegionalRainSound.clip("rain_muffled_loop"),
            RegionalRainSound.clip("sad_wind_loop")
    };
    private static final SoundEvent DRIP = RegionalRainSound.clip("roof_drip");
    private static final RegionalRainSound[] voices = new RegionalRainSound[BEDS.length];
    private static final long[] started = new long[BEDS.length];
    private static final RainAudioSample SAMPLE = new RainAudioSample();
    private static final RandomSource RANDOM = RandomSource.create();
    private static final int[] DX = {1, 0, -1, 0}, DZ = {0, 1, 0, -1};
    private static Object world;
    private static SoundInstance drip;
    private static int generation, dripIn;
    private static long lastTick = Long.MIN_VALUE;
    private RegionalRainAudio() {}

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(Minecraft.getInstance().getSoundManager());
        world = null;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        var manager = mc.getSoundManager();
        int current = RegionalRainSound.generation();
        if (world != mc.level || generation != current) {
            clear(manager);
            world = mc.level;
            generation = current;
        }
        if (mc.level == null || mc.player == null || !RegionalPrecipitationRenderer.active()
                || !RegionalRainSound.audible(mc) || RegionalPrecipitationRenderer.submerged()) {
            if (lastTick != Long.MIN_VALUE) clear(manager);
            return;
        }
        long tick = mc.level.getGameTime();
        if (tick == lastTick) return;
        if (tick < lastTick) clear(manager);
        lastTick = tick;

        // The listener sample already excludes snow, dry biomes and altitudes above the rain.
        // A high roof may be outside the drip cache: the enclosed bed must still play there.
        float rain = unit(WeatherAtmosphere.rain());
        if (rain <= .01f) {
            for (int slot = 0; slot < voices.length; slot++) if (voices[slot] != null) mix(manager, tick, slot, 0);
            stopDrip(manager);
            return;
        }
        float shelter = unit(WeatherAtmosphere.shelter());
        float storm = unit(WeatherAtmosphere.storm());
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        float wet = fade(.01f, .13f, rain);
        float middle = fade(.30f, .40f, rain);
        float heavy = fade(.65f, .75f, rain);
        float air = wet * power(1 - shelter);
        float altitude = fade(90, 220, (float)eye.y);
        float gust = (float)Math.sin(Math.floorMod(tick, 240) * (Math.PI / 120));
        float wind = unit(.85f * storm + .40f * altitude);
        mix(manager, tick, 0, air * power(1 - middle) * (.21f + .52f * rain));
        mix(manager, tick, 1, air * power(middle - heavy) * (.30f + .46f * rain));
        mix(manager, tick, 2, air * power(heavy) * (.52f + .26f * rain) * (1 + .045f * gust * wind));
        mix(manager, tick, 3, wet * power(shelter) * (.19f + .36f * rain));
        mix(manager, tick, 4, wet * wind * (.25f + .035f * gust) * (1 - .84f * shelter));
        if (rain > .04f && shelter > .5f) eaves(manager, eye, rain);
        else stopDrip(manager);
    }

    private static float unit(float x) { return x > 0 ? Math.min(1, x) : 0; }
    private static float power(float weight) { return (float)Math.sqrt(weight); }
    private static float fade(float lo, float hi, float x) {
        float t = unit((x - lo) / (hi - lo));
        return t * t * (3 - 2 * t);
    }

    private static void mix(SoundManager manager, long tick, int slot, float gain) {
        var voice = voices[slot];
        // Missing devices and rejected starts retry at most once a second per voice.
        if (voice != null && (voice.isStopped() || tick - started[slot] >= 20 && !manager.isActive(voice))) {
            voice.retire();
            manager.stop(voice);
            voices[slot] = voice = null;
        }
        if (voice != null) voice.gain(gain < .001f ? 0 : gain);
        else if (gain >= .004f) {
            started[slot] = tick;
            voices[slot] = new RegionalRainSound(BEDS[slot], gain);
            manager.play(voices[slot]);
        }
    }

    private static void eaves(SoundManager manager, Vec3 eye, float rain) {
        if (--dripIn > 0) return;
        dripIn = 76 + RANDOM.nextInt(95);
        if (drip != null && manager.isActive(drip)) return;
        drip = null;
        int cx = Math.floorDiv((int)Math.floor(eye.x), PrecipitationLayout.CELL);
        int cz = Math.floorDiv((int)Math.floor(eye.z), PrecipitationLayout.CELL);
        int start = RANDOM.nextInt(4);
        for (int i = 0; i < 4; i++) {
            int side = (start + i) & 3;
            int slot = PrecipitationLayout.slot(cx + DX[side], cz + DZ[side]);
            if (!RegionalPrecipitationRenderer.sampleRainSound(slot, eye.x, eye.y, eye.z, SAMPLE)
                    || SAMPLE.above || SAMPLE.y > eye.y + 1 || SAMPLE.amount <= .01f) continue;
            drip = new SimpleSoundInstance(DRIP, SoundSource.WEATHER, .26f + .10f * rain,
                    .94f + RANDOM.nextFloat() * .12f, SoundInstance.createUnseededRandom(),
                    SAMPLE.x, SAMPLE.y, SAMPLE.z);
            manager.play(drip);
            return;
        }
    }

    private static void stopDrip(SoundManager manager) {
        if (drip != null) manager.stop(drip);
        drip = null;
        dripIn = 35;
    }

    private static void clear(SoundManager manager) {
        for (int i = 0; i < voices.length; i++) if (voices[i] != null) {
            voices[i].retire();
            manager.stop(voices[i]);
            voices[i] = null;
        }
        stopDrip(manager);
        lastTick = Long.MIN_VALUE;
        SAMPLE.valid = false;
    }
}
