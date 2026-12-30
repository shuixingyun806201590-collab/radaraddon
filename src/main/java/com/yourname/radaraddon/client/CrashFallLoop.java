package com.yourname.radaraddon.client;

import com.yourname.radaraddon.audio.FrameSound;
import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** One moving voice per continuous fall. The audio owner drives the final three fade ticks. */
final class CrashFallLoop extends AbstractTickableSoundInstance implements FrameSound {
    Vec3 source, target;
    long seen;
    private final boolean pcm;
    private Vec3 previous;
    private float tone;
    private boolean updated;
    private int fading = -1;

    CrashFallLoop(Vec3 from, Vec3 to, long clock) {
        super(ModSounds.CRASH_FALL_LOOP.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        looping = true;
        attenuation = Attenuation.NONE;
        source = from;
        previous = target = to;
        seen = clock;
        pitch = tone = pitch(from, to);
        sampleFrame(1);
        pcm = RadarAudioClient.play(this, 0, false);
        if (!pcm) Minecraft.getInstance().getSoundManager().play(this);
    }

    private static float pitch(Vec3 from, Vec3 to) {
        return (float)(.82 + .30 * Math.min(1, Math.max(0, (from.y - to.y) * 20 / 120)));
    }

    void follow(Vec3 from, Vec3 to, long clock) {
        previous = new Vec3(x, y, z);
        updated = true;
        source = from;
        target = to;
        seen = clock;
        tone += (pitch(from, to) - tone) * .25f;
    }

    boolean active() {
        return !isStopped() && (!pcm || RadarAudioClient.active(this));
    }

    void fade() {
        if (fading < 0) fading = 0;
    }

    @Override public void tick() {
        if (pcm != HitSfxClientConfig.independentAudio() || fading >= 0 && ++fading >= 3) {
            stop();
            return;
        }
        if (!updated) previous = target;
        updated = false;
        pitch = tone;
        if (!pcm) sampleFrame(1);
    }

    @Override public void sampleFrame(float partial) {
        double t = Math.max(0, Math.min(1, partial));
        x = previous.x + t * (target.x - previous.x);
        y = previous.y + t * (target.y - previous.y);
        z = previous.z + t * (target.z - previous.z);
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double d = Math.sqrt(eye.distanceToSqr(x, y, z));
        float envelope = fading < 0 ? 1 : (float)Math.max(0, 1 - (fading + t) / 3);
        volume = .76f * envelope * CrashAudio.gain(d, CrashAudio.FALL_RANGE);
    }
}
