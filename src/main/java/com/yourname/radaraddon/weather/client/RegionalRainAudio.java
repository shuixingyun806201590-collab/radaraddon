package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer;
import com.yourname.radaraddon.weather.PrecipitationLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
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
    // Includes fading beds and the directional eave drip. Thunder has its own budget.
    private static final int LIMIT = 4;
    private static final SoundEvent[] BEDS = {
            RegionalRainSound.clip("rain_light_loop"), RegionalRainSound.clip("rain_moderate_loop"),
            RegionalRainSound.clip("rain_heavy_loop"), RegionalRainSound.clip("rain_muffled_loop"),
            RegionalRainSound.clip("sad_wind_loop")
    };
    private static final SoundEvent DRIP = RegionalRainSound.clip("roof_drip");
    private static final RegionalRainSound[] voices = new RegionalRainSound[BEDS.length];
    private static final float[] gains = new float[BEDS.length];
    private static final long[] started = new long[BEDS.length];
    private static final RainAudioSample SAMPLE = new RainAudioSample();
    private static final RandomSource RANDOM = RandomSource.create();
    private static final int[] DX = {1, 0, -1, 0}, DZ = {0, 1, 0, -1};
    private static Object world;
    private static SoundInstance drip;
    private static int generation, dripIn;
    private static long lastGameTime = Long.MIN_VALUE, audioTick, lastStart = Long.MIN_VALUE;
    private static boolean vanillaRain;
    private RegionalRainAudio() {}

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(Minecraft.getInstance().getSoundManager());
        vanillaRain = false;
        world = null;
    }

    /** Latch ownership at tickRain HEAD, before vanilla can enqueue a sound. */
    public static boolean ownsRainTick() {
        boolean regional = RegionalPrecipitationRenderer.active();
        if (!regional && lastGameTime != Long.MIN_VALUE) clear(Minecraft.getInstance().getSoundManager());
        if (regional && vanillaRain) {
            // End only the two vanilla rain tails on handover, never the WEATHER channel.
            var manager = Minecraft.getInstance().getSoundManager();
            manager.stop(SoundEvents.WEATHER_RAIN.getLocation(), SoundSource.WEATHER);
            manager.stop(SoundEvents.WEATHER_RAIN_ABOVE.getLocation(), SoundSource.WEATHER);
        }
        vanillaRain = !regional;
        return regional;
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
        if (mc.level == null || mc.player == null || vanillaRain || !RegionalPrecipitationRenderer.active()
                || !RegionalRainSound.audible(mc) || RegionalPrecipitationRenderer.submerged()) {
            if (lastGameTime != Long.MIN_VALUE) clear(manager);
            return;
        }
        long gameTime = mc.level.getGameTime();
        if (gameTime == lastGameTime) return;
        lastGameTime = gameTime;
        // Server time corrections must not retire live OpenAL buffers or rewind retry deadlines.
        long tick = ++audioTick;

        // The listener sample already excludes snow, dry biomes and altitudes above the rain.
        // A high roof may be outside the drip cache: the enclosed bed must still play there.
        float rain = unit(WeatherAtmosphere.rain());
        float shelter = unit(WeatherAtmosphere.shelter());
        float storm = unit(WeatherAtmosphere.storm());
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        float wet = fade(.01f, .13f, rain);
        float middle = fade(.30f, .40f, rain);
        float heavy = fade(.65f, .75f, rain);
        // A real roof retains some of the detailed outdoor recording, even in deep shelter.
        float air = wet * power(1 - .86f * shelter);
        float altitude = fade(90, 220, (float)eye.y);
        float gust = (float)Math.sin(Math.floorMod(tick, 240) * (Math.PI / 120));
        float wind = unit(.85f * storm + .40f * altitude);
        gains[0] = air * power(1 - middle) * (.21f + .52f * rain);
        gains[1] = air * power(middle - heavy) * (.30f + .46f * rain);
        gains[2] = air * power(heavy) * (.52f + .26f * rain) * (1 + .045f * gust * wind);
        gains[3] = wet * power(shelter) * (.14f + .24f * rain);
        gains[4] = wet * wind * (.16f + .025f * gust) * (1 - .84f * shelter);
        boolean sheltered = rain > .04f && shelter > .5f;
        if (!sheltered) stopDrip(manager);
        if (drip != null && !manager.isActive(drip)) drip = null;
        int active = drip == null ? 0 : 1, next = -1;
        for (int i = 0; i < voices.length; i++) {
            if (update(manager, tick, i)) active++;
            else if (gains[i] >= .004f && (next < 0 || gains[i] > gains[next])) next = i;
        }
        if (active >= LIMIT || lastStart != Long.MIN_VALUE && tick - lastStart < (active < 2 ? 8 : 15)) return;
        if (next >= 0) {
            lastStart = started[next] = tick;
            float pitch = next == 3 ? .82f + .03f * RANDOM.nextFloat() : .98f + .04f * RANDOM.nextFloat();
            voices[next] = new RegionalRainSound(BEDS[next], gains[next], pitch);
            manager.play(voices[next]);
        } else if (sheltered && drip == null && --dripIn <= 0) {
            eaves(manager, eye, rain);
            if (drip != null) lastStart = tick;
        }
    }

    private static float unit(float x) { return x > 0 ? Math.min(1, x) : 0; }
    private static float power(float weight) { return (float)Math.sqrt(weight); }
    private static float fade(float lo, float hi, float x) {
        float t = unit((x - lo) / (hi - lo));
        return t * t * (3 - 2 * t);
    }

    private static boolean update(SoundManager manager, long tick, int slot) {
        var voice = voices[slot];
        if (voice == null) return false;
        // Missing devices and rejected starts retry at most once a second per voice.
        if (voice.isStopped() || tick - started[slot] >= 20 && !manager.isActive(voice)) {
            voice.retire();
            manager.stop(voice);
            voices[slot] = null;
            return false;
        }
        voice.gain(gains[slot] < .001f ? 0 : gains[slot]);
        return true;
    }

    private static void eaves(SoundManager manager, Vec3 eye, float rain) {
        dripIn = 76 + RANDOM.nextInt(95);
        int cx = Math.floorDiv((int)Math.floor(eye.x), PrecipitationLayout.CELL);
        int cz = Math.floorDiv((int)Math.floor(eye.z), PrecipitationLayout.CELL);
        int start = RANDOM.nextInt(4);
        for (int i = 0; i < 4; i++) {
            int side = (start + i) & 3;
            int slot = PrecipitationLayout.slot(cx + DX[side], cz + DZ[side]);
            if (!RegionalPrecipitationRenderer.sampleRainSound(slot, eye.x, eye.y, eye.z, SAMPLE)
                    || SAMPLE.above || SAMPLE.y > eye.y + 1 || SAMPLE.amount <= .01f) continue;
            drip = new SimpleSoundInstance(DRIP, SoundSource.WEATHER, .18f + .06f * rain,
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
        lastGameTime = lastStart = Long.MIN_VALUE;
        audioTick = 0;
        SAMPLE.valid = false;
    }
}
