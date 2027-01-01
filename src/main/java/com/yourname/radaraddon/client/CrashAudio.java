package com.yourname.radaraddon.client;

import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.testflight.craft.FlightEffect;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** Flight effects arrive as consecutive world-space segments, without a tracked entity. */
final class CrashAudio {
    private static final ArrayList<CrashFallLoop> FALLS = new ArrayList<>();
    private static final RandomSource RANDOM = RandomSource.create();
    private static final double MATCH_SQ = 40 * 40;
    static final double FALL_RANGE = FlightEffect.FALL_RANGE;

    private CrashAudio() {}

    static void clear() {
        for (var loop : FALLS) loop.fade();
        FALLS.clear();
    }

    static void tick(long clock) {
        for (int i = FALLS.size()-1; i >= 0; i--) {
            var loop = FALLS.get(i);
            if (clock - loop.seen > 10 || !loop.active()) {
                loop.fade();
                FALLS.remove(i);
            }
        }
    }

    static void fall(Vec3 from, Vec3 to, long clock) {
        if (!(distance(to) < FALL_RANGE)) return;
        CrashFallLoop match = null;
        double best = Double.POSITIVE_INFINITY;
        for (var loop : FALLS) {
            double gap = loop.target.distanceToSqr(from);
            if (gap > MATCH_SQ) continue;
            // A second nearby hull in the same tick needs its own voice. Only chain another
            // segment within a tick when the endpoints actually meet (batched packets).
            if (clock == loop.seen) {
                if (loop.source.equals(from) && loop.target.equals(to)) return;
                if (gap > 1e-6) continue;
                gap += 1e-5;
            }
            if (gap < best) {
                match = loop;
                best = gap;
            }
        }
        if (match != null) {
            match.follow(from, to, clock);
        } else if (FALLS.size() < 32) {
            FALLS.add(new CrashFallLoop(from, to, clock));
        }
    }

    static int delay(double distance) {
        return (int)Math.min(70, Math.max(0, Math.round(distance / 340 * 20)));
    }

    static void impact(Vec3 at) {
        int index = -1;
        double best = MATCH_SQ;
        for (int i = 0; i < FALLS.size(); i++) {
            double gap = at.distanceToSqr(FALLS.get(i).target);
            if (gap <= best) {
                index = i;
                best = gap;
            }
        }
        if (index >= 0) FALLS.remove(index).fade();
        double d = distance(at);
        if (!(d < FlightEffect.IMPACT_RANGE)) return;
        var event = d < 95 ? ModSounds.CRASH_IMPACT_NEAR
                : d < 280 ? ModSounds.CRASH_IMPACT_MID : ModSounds.CRASH_IMPACT_FAR;
        int ticks = delay(d);
        play(event.get(), at, SoundSource.BLOCKS, gain(d, FlightEffect.IMPACT_RANGE), ticks);
        if (d < 220) play(ModSounds.CRASH_DEBRIS.get(), at, SoundSource.BLOCKS,
                .62f * gain(d, 220), ticks + 5 + RANDOM.nextInt(6));
    }

    static void launch(Vec3 at, boolean pilot) {
        double d = pilot ? 0 : distance(at);
        if (d < FlightEffect.LAUNCH_RANGE) play(ModSounds.EJECT_LAUNCH.get(), pilot ? null : at,
                SoundSource.PLAYERS, .9f * gain(d, FlightEffect.LAUNCH_RANGE), 0);
    }

    static void critical() {
        play(ModSounds.AIRFRAME_CRITICAL.get(), null, SoundSource.MASTER, .95f, 0);
    }

    private static double distance(Vec3 at) {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(at);
    }

    static float gain(double distance, double range) {
        double t = Math.min(1, distance / range);
        return (float)((1-t*t) / (1+.8*t));
    }

    private static void play(SoundEvent event, Vec3 at, SoundSource category, float volume, int ticks) {
        // Keep the world bearing through propagation delay. The mixer projects it against the
        // current camera, so a moving listener does not hear the report from the old camera.
        Vec3 p = at == null ? Vec3.ZERO : at;
        var sound = new SimpleSoundInstance(event.getLocation(), category, volume, 1, RANDOM,
                false, 0, SoundInstance.Attenuation.NONE, p.x, p.y, p.z, at == null);
        if (RadarAudioClient.play(sound, ticks, false)) return;
        var manager = Minecraft.getInstance().getSoundManager();
        if (ticks == 0) manager.play(sound);
        else manager.playDelayed(sound, ticks);
    }
}
